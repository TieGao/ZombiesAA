package io.github.zombiesaa.weapon;
import io.github.zombiesaa.runtime.weapon.CriticalHitResolver;
import io.github.zombiesaa.runtime.weapon.FlameStreamBehavior;
import io.github.zombiesaa.runtime.weapon.HitscanBehavior;
import io.github.zombiesaa.runtime.RuntimeSupport;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.core.session.GameplayOption;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.CombatRules;

import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.weapon.BurstSoundRules;
import io.github.zombiesaa.runtime.weapon.ChainLightningBehavior;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.runtime.weapon.ShotgunBehavior;
import io.github.zombiesaa.runtime.weapon.WeaponContext;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.zombie.DamageReductionRules;
import io.github.zombiesaa.zombie.InstaKillRules;
import io.github.zombiesaa.core.content.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import io.github.zombiesaa.core.session.*;

/**
 * Split from {@code M3FeatureSelfTest} during the 2026-12-21 src cleanup;
 * same assertions, same PASS accounting.
 */
public final class WeaponBehaviorSelfTest {

    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final long expected, final long actual, final String name) {
        if (expected != actual) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void close(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 0.000001) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static UUID id(final int n) {
        return new UUID(0L, n);
    }

    private static Object defaultReturn(final Class<?> type) {
        if (type == boolean.class) {
            return Boolean.FALSE;
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0.0f;
        }
        if (type == double.class) {
            return 0.0d;
        }
        if (type == char.class) {
            return '\0';
        }
        return null;
    }

    private static World fakeWorld() {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                (proxy, method, args) -> {
                    if ("equals".equals(method.getName())) {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    if ("toString".equals(method.getName())) {
                        return "FakeWorld";
                    }
                    return defaultReturn(method.getReturnType());
                });
    }

    private static Player fakePlayer() {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    if ("equals".equals(method.getName())) {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    if ("toString".equals(method.getName())) {
                        return "FakePlayer";
                    }
                    return defaultReturn(method.getReturnType());
                });
    }

    private static GameSession runningSession() {
        return runningSession(GameplayOptions.ENHANCED);
    }

    private static GameSession runningSession(final GameplayOptions options) {
        final GameSession session = new GameSession("aa",
                List.of(new GamePlayer(UUID.randomUUID(), "Tester")), options);
        check(session.markRunning(), "fake session enters RUNNING for behaviour tests");
        return session;
    }

    private static void eqLocation(final Location expected, final Location actual, final String name) {
        check(actual != null, name + " (location is null)");
        close(expected.getX(), actual.getX(), name + " x");
        close(expected.getY(), actual.getY(), name + " y");
        close(expected.getZ(), actual.getZ(), name + " z");
    }

    /** Inert tracked zombie: plain state + a dynamic-proxy LivingEntity (no server). */
    private static final class FakeZombie {
        final UUID id = UUID.randomUUID();
        final String name;
        final World world;
        final double x;
        final double y;
        final double z;
        final double width;
        final double height;
        org.bukkit.entity.EntityType type = org.bukkit.entity.EntityType.ZOMBIE;
        double health;
        /**
         * Vanilla hurt-invulnerability model (2026-12-21 19:4x Zapper fix):
         * {@code noDamageTicks > 10} with {@code amount <= lastHurt} drops the
         * hit; {@code setNoDamageTicks(0)} clears it so the next same-tick
         * bounce lands in full.
         */
        int noDamageTicks;
        double lastHurt;
        final LivingEntity proxy;

        FakeZombie(final World world, final String name, final double x, final double y, final double z,
                   final double width, final double height, final double health) {
            this.world = world;
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.width = width;
            this.height = height;
            this.health = health;
            this.proxy = (LivingEntity) Proxy.newProxyInstance(LivingEntity.class.getClassLoader(),
                    new Class<?>[]{LivingEntity.class}, this::handle);
        }

        private Object handle(final Object proxy, final Method method, final Object[] args) {
            switch (method.getName()) {
                case "getUniqueId":
                    return id;
                case "getLocation":
                    return new Location(world, x, y, z);
                case "getHeight":
                    return height;
                case "getWidth":
                    return width;
                case "getBoundingBox":
                    return new org.bukkit.util.BoundingBox(
                            x - width * 0.5, y, z - width * 0.5,
                            x + width * 0.5, y + height, z + width * 0.5);
                case "getType":
                    return type;
                case "getName":
                    return name;
                case "isValid":
                    return Boolean.TRUE;
                case "isDead":
                    return health <= 0.0;
                case "getHealth":
                    return Math.max(0.0, health);
                case "getNoDamageTicks":
                    return noDamageTicks;
                case "setNoDamageTicks":
                    noDamageTicks = (Integer) args[0];
                    return null;
                case "equals":
                    return proxy == args[0];
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "toString":
                    return "FakeZombie(" + name + ")";
                default:
                    return defaultReturn(method.getReturnType());
            }
        }
    }

    /**
     * Recording WeaponContext fake. Only the calls used by ShotgunBehavior /
     * ChainLightningBehavior are implemented with real bookkeeping; the rest
     * are inert. Damage subtracts from {@link FakeZombie#health} so death
     * removal is exercised for real.
     */
    private static final class FakeWeaponContext implements WeaponContext {
        final World world;
        final GameSession session;
        final Map<UUID, RuntimeSupport.TrackedZombie> zombies = new LinkedHashMap<>();
        final Map<UUID, FakeZombie> fakeZombies = new LinkedHashMap<>();
        final List<LivingEntity> damageTargets = new ArrayList<>();
        final List<Double> damageAmounts = new ArrayList<>();
        final List<Double> damageBypasses = new ArrayList<>();
        final List<UUID> killEvents = new ArrayList<>();
        final List<UUID> goldTargets = new ArrayList<>();
        final List<Long> goldBaseAmounts = new ArrayList<>();
        final List<Long> feedbackGold = new ArrayList<>();
        final List<Boolean> feedbackCritical = new ArrayList<>();
        final List<Boolean> hitSoundCritical = new ArrayList<>();
        final List<LivingEntity> bulletEffectTargets = new ArrayList<>();
        final List<Location> impacts = new ArrayList<>();
        final List<Location> chainSounds = new ArrayList<>();
        final List<Location> tracerFrom = new ArrayList<>();
        final List<Location> tracerTo = new ArrayList<>();
        List<RuntimeSupport.ShotgunTarget> coneTargets = new ArrayList<>();
        LivingEntity pelletEntity;
        Location pelletEndpoint;
        int particleLines;
        /** Same-tick hits dropped by the modelled vanilla hurt-invulnerability. */
        int hurtDroppedHits;

        FakeWeaponContext(final World world, final GameSession session) {
            this.world = world;
            this.session = session;
        }

        FakeZombie spawn(final String name, final double x, final double y, final double z,
                         final double width, final double height, final double health) {
            final FakeZombie zombie = new FakeZombie(world, name, x, y, z, width, height, health);
            fakeZombies.put(zombie.id, zombie);
            zombies.put(zombie.id, new RuntimeSupport.TrackedZombie(zombie.proxy, ZombieKind.ALIEN));
            return zombie;
        }

        @Override
        public GameSession session() {
            return session;
        }

        @Override
        public boolean isCleaningUp() {
            return false;
        }

        @Override
        public World activeWorld() {
            return world;
        }

        @Override
        public Map<UUID, RuntimeSupport.TrackedZombie> zombies() {
            return zombies;
        }

        @Override
        public WeaponItemFactory weaponItems() {
            return null;
        }

        @Override
        public boolean beginBurst(final UUID playerId) {
            return false;
        }

        @Override
        public void endBurst(final UUID playerId) {
        }

        @Override
        public BukkitTask scheduleBurst(final Runnable task) {
            throw new UnsupportedOperationException("scheduleBurst is not used by these behaviours");
        }

        @Override
        public void cancelBurstTask(final BukkitTask task) {
            throw new UnsupportedOperationException("cancelBurstTask is not used by these behaviours");
        }

        @Override
        public void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount) {
            damageZombieFromSession(target, attacker, amount, 0.0);
        }

        @Override
        public void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount,
                                            final double armorBypassAmount) {
            damageTargets.add(target);
            damageAmounts.add(amount);
            damageBypasses.add(armorBypassAmount);
            final FakeZombie zombie = fakeZombies.get(target.getUniqueId());
            if (zombie != null) {
                // 2026-12-24: mirrors RuntimeSupport.damageZombieFromSession,
                // which clears invulnerableTime before every session hit so
                // vanilla LivingEntity.hurt-invulnerability never drops a
                // same-tick Zapper bounce / burst hit. The >10 + lastHurt
                // branch below is the vanilla control that would drop hits
                // when the cooldown is NOT cleared.
                target.setNoDamageTicks(0);
                if (zombie.noDamageTicks > 10) {
                    if (amount <= zombie.lastHurt) {
                        hurtDroppedHits++;
                        return;
                    }
                    final boolean wasAlive = zombie.health > 0.0;
                    zombie.health -= amount - zombie.lastHurt;
                    zombie.lastHurt = amount;
                    if (wasAlive && zombie.health <= 0.0) {
                        killEvents.add(zombie.id);
                    }
                    return;
                }
                final boolean wasAlive = zombie.health > 0.0;
                zombie.health -= amount;
                zombie.lastHurt = amount;
                zombie.noDamageTicks = 20;
                if (wasAlive && zombie.health <= 0.0) {
                    killEvents.add(zombie.id);
                }
            }
        }

        @Override
        public boolean instaKillActiveFor(final LivingEntity target, final long now) {
            return false;
        }

        @Override
        public long awardHitGold(final Player player, final LivingEntity target, final long baseGold,
                                 final long now) {
            goldTargets.add(target.getUniqueId());
            goldBaseAmounts.add(baseGold);
            return baseGold;
        }

        @Override
        public void applyBulletEffects(final LivingEntity target, final GamePlayer gp, final WeaponType type,
                                       final long now) {
            bulletEffectTargets.add(target);
        }

        @Override
        public void autoReloadAfterEmpty(final Player player, final GamePlayer gp, final WeaponType type) {
        }

        @Override
        public void applyBurn(final LivingEntity target, final long now) {
        }

        @Override
        public void goldFeedback(final Player player, final long gold, final boolean critical) {
            feedbackGold.add(gold);
            feedbackCritical.add(critical);
        }

        @Override
        public void playHitSound(final Player player, final WeaponType type, final boolean critical) {
            hitSoundCritical.add(critical);
        }

        @Override
        public void spawnImpactParticles(final WeaponType type, final Location hit, final boolean entity) {
            impacts.add(hit.clone());
        }

        @Override
        public void drawWeaponTracer(final WeaponType type, final Location from, final Location to,
                                     final double spacing) {
            tracerFrom.add(from.clone());
            tracerTo.add(to.clone());
        }

        @Override
        public void playGunSound(final Player player, final Location eye, final WeaponType type,
                                 final float volumeScale) {
        }

        @Override
        public void playGunSound(final Player player, final Location eye, final WeaponType type,
                                 final float volumeScale, final float pitchScale) {
        }

        @Override
        public void spawnMuzzleEffect(final Location muzzle, final Vector direction, final WeaponType type) {
        }

        @Override
        public void drawParticleLine(final Location from, final Location to, final double spacing,
                                     final Particle particle) {
            particleLines++;
        }

        @Override
        public void playChainLightningSound(final Location location) {
            chainSounds.add(location.clone());
        }

        @Override
        public RuntimeSupport.PelletTrace tracePellet(final Location eye, final Vector direction) {
            final RayTraceResult entityHit = pelletEntity == null ? null
                    : new RayTraceResult(new Vector(0.0, 1.0, 0.0), pelletEntity);
            final Location endpoint = pelletEndpoint == null
                    ? eye.clone().add(direction.clone().multiply(10.0)) : pelletEndpoint.clone();
            return new RuntimeSupport.PelletTrace(entityHit, null, -1.0, endpoint);
        }

        @Override
        public RuntimeSupport.PelletTrace tracePellet(final Location eye, final Vector direction,
                                                       final double maxRange) {
            return tracePellet(eye, direction);
        }

        @Override
        public RuntimeSupport.PelletTrace tracePellet(final Location eye, final Vector direction,
                                                       final double maxRange, final double hitbox) {
            return tracePellet(eye, direction);
        }

        @Override
        public List<RuntimeSupport.ShotgunTarget> findConeTargets(final Location eye, final Vector aim,
                                                                   final double halfAngleDegrees, final double range,
                                                                   final boolean pointBlankRelaxed) {
            return coneTargets;
        }

        @Override
        public Location jitter(final Location center, final double radius) {
            return center.clone();
        }

        @Override
        public Vector coneDirection(final Vector aim, final double coneAngleRadians) {
            return aim.clone().normalize();
        }
    }

    /**
     * task-44 behaviour: ShotgunBehavior draws every tracer and the impact
     * burst at the resolved bbox hit point (ShotgunTarget.center()), not at
     * the old 55%-height torso point; per-pellet damage / gold / settlement
     * are unchanged.
     */
    private static void testShotgunBehaviorHitPoints() {
        final World world = fakeWorld();
        final FakeWeaponContext ctx = new FakeWeaponContext(world, runningSession());
        final FakeZombie giant = ctx.spawn("Giant", 0.0, 0.0, 0.0, 3.6, 12.0, 1000.0);
        final Location feetHit = new Location(world, 0.0, 0.6, -1.8);
        ctx.coneTargets = List.of(new RuntimeSupport.ShotgunTarget(giant.proxy, "Giant", 4.5, 0.0, feetHit));
        final Location eye = new Location(world, 0.0, 1.62, -6.0);
        final Vector aim = new Vector(0.0, 0.0, 1.0);
        final Location muzzle = eye.clone().add(aim.clone().multiply(0.75));
        new ShotgunBehavior().fire(ctx, fakePlayer(), null, WeaponType.SHOTGUN, eye, aim, muzzle, 1_000L, 0);

        eq(10, ctx.tracerTo.size(), "Shotgun lands 10 pellets on the Giant -> 10 tracers");
        for (int i = 0; i < ctx.tracerTo.size(); i++) {
            eqLocation(feetHit, ctx.tracerTo.get(i),
                    "tracer " + i + " ends at the actual bbox hit point (feet), not 55% up the Giant");
        }
        eq(1, ctx.impacts.size(), "one impact burst for the hit Giant");
        eqLocation(feetHit, ctx.impacts.get(0), "impact particles spawn at the actual bbox hit point");
        check(Math.abs(ctx.impacts.get(0).getY() - 6.6) > 1.0,
                "impact is NOT at the legacy 0.55*height torso point (y=6.6)");
        eq(10, ctx.feedbackGold.size(), "10 landed pellets post 10 +gold lines");
        for (final long gold : ctx.feedbackGold) {
            eq(8L, gold, "non-critical Shotgun pellet gold stays 8");
        }
        for (final boolean crit : ctx.feedbackCritical) {
            check(!crit, "level aim keeps every pellet non-critical");
        }
        eq(1, ctx.damageTargets.size(), "one settlement per target (never per pellet)");
        check(ctx.damageTargets.get(0) == giant.proxy, "settlement targets the Giant");
        close(45.0, ctx.damageAmounts.get(0), "10 pellets x 4.5 damage settle as 45 damage");
        close(0.0, ctx.damageBypasses.get(0), "non-critical pellets bypass no armor");
        close(955.0, giant.health, "Giant 1000 HP - 45 = 955 HP");
        eq(1, ctx.bulletEffectTargets.size(), "surviving Giant receives bullet effects once");
        eq(1, ctx.hitSoundCritical.size(), "hit sound played once for the surviving target");
        eq(Boolean.FALSE, ctx.hitSoundCritical.get(0), "hit sound is non-critical for level aim");
        eq(10, ctx.goldBaseAmounts.size(), "10 per-pellet gold awards");
        for (final long base : ctx.goldBaseAmounts) {
            eq(8L, base, "per-pellet award base gold stays 8");
        }

        // Target killed mid-pull: void pellets stay void, settlement and the
        // impact still use the actual resolved hit point.
        final FakeWeaponContext ctx2 = new FakeWeaponContext(world, runningSession());
        final FakeZombie alien = ctx2.spawn("Alien", 0.0, 0.0, 0.0, 0.6, 1.95, 9.0);
        final Location torsoHit = new Location(world, 0.1, 1.05, -0.3);
        ctx2.coneTargets = List.of(new RuntimeSupport.ShotgunTarget(alien.proxy, "Alien", 3.7, 0.0, torsoHit));
        new ShotgunBehavior().fire(ctx2, fakePlayer(), null, WeaponType.SHOTGUN, eye, aim, muzzle, 1_000L, 0);
        eq(2, ctx2.tracerTo.size(), "9 HP Alien: only 2 pellets land before the kill");
        eq(2, ctx2.feedbackGold.size(), "pellets voided after the kill pay no gold");
        eq(1, ctx2.damageTargets.size(), "killed target still gets exactly one settlement");
        close(9.0, ctx2.damageAmounts.get(0), "ledger settles the projected 9.0 lethal damage (not 45)");
        check(alien.health <= 0.0, "Alien dies from the settled damage");
        eq(1, ctx2.impacts.size(), "impact still bursts once on the killed target");
        eqLocation(torsoHit, ctx2.impacts.get(0), "killed target's impact stays at its actual hit point");
        eq(0, ctx2.hitSoundCritical.size(), "no hit sound when the target died");
    }

    private static int hitsOn(final FakeWeaponContext ctx, final FakeZombie target) {
        int count = 0;
        for (final LivingEntity hit : ctx.damageTargets) {
            if (hit == target.proxy) {
                count++;
            }
        }
        return count;
    }

    private static int distinctHitTargets(final FakeWeaponContext ctx) {
        final Set<UUID> ids = new HashSet<>();
        for (final LivingEntity hit : ctx.damageTargets) {
            ids.add(hit.getUniqueId());
        }
        return ids.size();
    }

    private static void fireZapper(final FakeWeaponContext ctx, final WeaponType type, final FakeZombie primary,
                                   final Vector aim) {
        final Location eye = new Location(ctx.world, 0.0, 1.62, -2.0);
        final Location muzzle = new Location(ctx.world, 0.0, 1.62, -1.25);
        ctx.pelletEntity = primary == null ? null : primary.proxy;
        ctx.pelletEndpoint = new Location(ctx.world, 0.0, 1.62, 20.0);
        new ChainLightningBehavior().fire(ctx, fakePlayer(), null, type, eye, aim, muzzle, 1_000L, 0);
    }

    private static void fireHitscan(final FakeWeaponContext ctx, final WeaponType type, final Vector aim) {
        final Location eye = new Location(ctx.world, 0.0, 1.62, -2.0);
        final Location muzzle = new Location(ctx.world, 0.0, 1.62, -1.25);
        new HitscanBehavior().fire(ctx, fakePlayer(), null, type, eye, aim, muzzle, 1_000L, 0);
    }

    /**
     * Official rule checks at the behavior boundary: one Zapper hit per target,
     * independent shotgun pellet rays (no implicit cone target), and the
     * default-1.5x / Enhanced-2.0x critical multipliers with the separate
     * armor-bypass switch.
     */
    private static void testGameplayRuleVariants() {
        final Vector levelAim = new Vector(0.0, 0.0, 1.0);
        final Vector upAim = new Vector(0.0, 0.1, 1.0).normalize();
        final GameplayOptions official = GameplayOptions.OFFICIAL;
        final GameplayOptions enhanced = GameplayOptions.ENHANCED;

        // Official Zapper: one hit on every available target, no repeated bounces.
        final FakeWeaponContext zapOfficial = new FakeWeaponContext(fakeWorld(), runningSession(official));
        final FakeZombie za = zapOfficial.spawn("A", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie zb = zapOfficial.spawn("B", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie zc = zapOfficial.spawn("C", 2.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(zapOfficial, WeaponType.ZAPPER, za, levelAim);
        eq(3, zapOfficial.damageTargets.size(),
                "Official Zapper spends one hit on each of the 3 available targets");
        eq(1, hitsOn(zapOfficial, za), "Official Zapper hits primary once");
        eq(1, hitsOn(zapOfficial, zb), "Official Zapper hits neighbour B once");
        eq(1, hitsOn(zapOfficial, zc), "Official Zapper hits neighbour C once");
        eq(List.of(45L), zapOfficial.feedbackGold, "Official 3-target volley pays 3 x 15 gold");
        close(88.0, za.health, "Official primary takes only 12 damage");

        // Optional Zapper auto-aim (custom only): miss ray -> nearest target
        // in the 25-degree cone; findConeTargets is angle-sorted so the
        // behavior must choose by distance itself.
        final GameplayOptions zapperAuto = official.with(GameplayOption.ZAPPER_AUTO_AIM, true);
        final FakeWeaponContext autoCtx = new FakeWeaponContext(fakeWorld(), runningSession(zapperAuto));
        final FakeZombie near = autoCtx.spawn("Near", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie farther = autoCtx.spawn("Farther", 2.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        autoCtx.coneTargets = List.of(
                new RuntimeSupport.ShotgunTarget(farther.proxy, "Farther", 4.0, 2.0,
                        new Location(autoCtx.world, 0.0, 1.0, 0.0)),
                new RuntimeSupport.ShotgunTarget(near.proxy, "Near", 1.0, 8.0,
                        new Location(autoCtx.world, 0.0, 1.0, 0.0)));
        fireZapper(autoCtx, WeaponType.ZAPPER, null, levelAim);
        eq(2, autoCtx.damageTargets.size(),
                "custom auto-aim locks primary and then one-hit chain reaches the second target");
        check(autoCtx.damageTargets.get(0) == near.proxy,
                "custom Zapper auto-aim selects the nearest cone candidate, not the first angle-sorted one");
        check(autoCtx.damageTargets.get(1) == farther.proxy,
                "custom auto-aim chain continues from the locked primary");

        // Official Shotgun: coneTargets being empty must NOT cause a miss when
        // real independent pellet rays hit a zombie (the reverse proves we
        // are not using the old Enhanced cone-only branch).
        final FakeWeaponContext shotgunOfficial = new FakeWeaponContext(fakeWorld(), runningSession(official));
        final FakeZombie target = shotgunOfficial.spawn("Target", 0.0, 0.0, 5.0, 0.6, 1.95, 1000.0);
        shotgunOfficial.coneTargets = List.of();
        shotgunOfficial.pelletEntity = target.proxy;
        shotgunOfficial.pelletEndpoint = new Location(shotgunOfficial.world, 0.0, 1.62, 5.0);
        new ShotgunBehavior().fire(shotgunOfficial, fakePlayer(), null, WeaponType.SHOTGUN,
                new Location(shotgunOfficial.world, 0.0, 1.62, -2.0), levelAim,
                new Location(shotgunOfficial.world, 0.0, 1.62, -1.25), 1_000L, 0);
        eq(1, shotgunOfficial.damageTargets.size(), "Official Shotgun settles the hit target once");
        close(45.0, shotgunOfficial.damageAmounts.get(0),
                "Official Shotgun 10 landing pellets x 4.5 = 45 damage");
        close(0.0, shotgunOfficial.damageBypasses.get(0),
                "Official Shotgun non-crit pellets bypass no armor");
        eq(10, shotgunOfficial.goldBaseAmounts.size(),
                "Official Shotgun pays each of the 10 landing pellets separately");
        eq(10, shotgunOfficial.tracerTo.size(), "Official Shotgun draws one tracer per independent pellet");

        // Hitscan critical boundary: official 1.5x, Enhanced 2.0x; bypass is
        // separately switchable, and gold remains 1.5x in both presets.
        final FakeWeaponContext hOfficial = new FakeWeaponContext(fakeWorld(), runningSession(official));
        final FakeZombie ho = hOfficial.spawn("HO", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        hOfficial.pelletEntity = ho.proxy;
        fireHitscan(hOfficial, WeaponType.PISTOL, upAim);
        close(9.0, hOfficial.damageAmounts.get(0), "Official critical Pistol 6 x 1.5 = 9");
        close(9.0, hOfficial.damageBypasses.get(0), "Official critical Pistol bypasses its full 9");
        eq(List.of(15L), hOfficial.feedbackGold, "Official critical hit pays 15 gold (10 x 1.5)");

        final FakeWeaponContext hEnhanced = new FakeWeaponContext(fakeWorld(), runningSession(enhanced));
        final FakeZombie he = hEnhanced.spawn("HE", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        hEnhanced.pelletEntity = he.proxy;
        fireHitscan(hEnhanced, WeaponType.PISTOL, upAim);
        close(12.0, hEnhanced.damageAmounts.get(0), "Enhanced critical Pistol 6 x 2.0 = 12");
        close(12.0, hEnhanced.damageBypasses.get(0), "Enhanced critical Pistol bypasses its full 12");
        eq(List.of(15L), hEnhanced.feedbackGold, "Enhanced crit gold still uses the 1.5x gold multiplier");

        final GameplayOptions enhancedNoBypass = enhanced.with(GameplayOption.CRIT_ARMOR_BYPASS, false);
        final FakeWeaponContext hNoBypass = new FakeWeaponContext(fakeWorld(), runningSession(enhancedNoBypass));
        final FakeZombie hn = hNoBypass.spawn("HN", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        hNoBypass.pelletEntity = hn.proxy;
        fireHitscan(hNoBypass, WeaponType.PISTOL, upAim);
        close(12.0, hNoBypass.damageAmounts.get(0),
                "Enhanced crit with bypass off still deals 2.0x base damage");
        close(0.0, hNoBypass.damageBypasses.get(0),
                "Enhanced crit with bypass off supplies zero armor-bypass share");
    }

    /**
     * task-47 behaviour plus the 2026-12-22 per-target cap: the Zapper tries
     * to spend its specialTargets hit budget (4 / 5) bouncing round-robin over
     * the living candidates, but one unit may receive at most 2 (base) / 3
     * (Ultimate) hits per trigger pull; dead targets are dropped and full
     * damage + hit gold are paid per delivered bounce.
     *
     * <p><b>2026-12-21 19:4x regression (user):</b> with fewer than 4 targets
     * the repeated bounces onto the same zombie lost their damage on the real
     * server (vanilla hurt-invulnerability: after the first target.damage the
     * mob has noDamageTicks ~20 and lastHurt == our amount, so later same-tick
     * equal hits are dropped). The fake context now models that rule
     * faithfully, and the behavior clears {@code noDamageTicks} before every
     * bounce — so these full-damage health assertions fail if that reset is
     * ever removed (e.g. lone zombie is capped at 2 x 12 = 24 damage, two
     * targets A/B take 2 hits each).</p>
     */
    private static void testZapperBounceBehavior() {
        final Vector aim = new Vector(0.0, 0.0, 1.0);

        // 1) Lone surviving zombie: the base per-target cap is 2 hits.
        final FakeWeaponContext soloCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie solo = soloCtx.spawn("Solo", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(soloCtx, WeaponType.ZAPPER, solo, aim);
        eq(2, soloCtx.damageTargets.size(), "lone surviving zombie is capped at 2 base Zapper hits");
        for (int i = 0; i < 2; i++) {
            check(soloCtx.damageTargets.get(i) == solo.proxy, "single-target bounce " + i + " hits the lone zombie");
            close(12.0, soloCtx.damageAmounts.get(i), "single-target bounce " + i + " deals full 12 damage");
            close(0.0, soloCtx.damageBypasses.get(i), "non-critical bounce " + i + " bypasses no armor");
        }
        eq(2, soloCtx.goldBaseAmounts.size(), "each of the 2 bounces pays hit gold");
        for (final long base : soloCtx.goldBaseAmounts) {
            eq(15L, base, "each bounce asks for 15 base hit gold");
        }
        eq(List.of(30L), soloCtx.feedbackGold, "one aggregated +30 Gold line for 2 x 15");
        eq(List.of(Boolean.FALSE), soloCtx.feedbackCritical, "level aim reports non-critical gold");
        eq(2, soloCtx.bulletEffectTargets.size(), "surviving zombie receives bullet effects on every bounce");
        eq(2, soloCtx.impacts.size(), "every bounce spawns its impact particles");
        eq(2, soloCtx.particleLines, "every bounce draws its lightning arc");
        eq(1, soloCtx.chainSounds.size(), "one Zapper discharge sound per volley");
        eqLocation(new Location(soloCtx.world, 0.0, 0.0, 0.0), soloCtx.chainSounds.get(0),
                "discharge sound plays at the primary zombie's location");
        close(76.0, solo.health, "2 x 12 = 24 damage leaves 76 of 100 HP");
        eq(0, soloCtx.killEvents.size(), "surviving zombie records no kill");
        eq(0, soloCtx.hurtDroppedHits,
                "lone zombie: no same-tick bounce is dropped by hurt-invulnerability (both 12s land)");

        // 1b) Lone surviving zombie, Ultimate: cap is 3 hits, 18 damage each.
        final FakeWeaponContext soloUltCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie soloUlt = soloUltCtx.spawn("SoloUlt", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(soloUltCtx, WeaponType.ZAPPER_ULTIMATE, soloUlt, aim);
        eq(3, soloUltCtx.damageTargets.size(), "lone Ultimate Zapper target is capped at 3 hits");
        for (final double amount : soloUltCtx.damageAmounts) {
            close(18.0, amount, "Ultimate bounce deals full 18 damage");
        }
        eq(List.of(45L), soloUltCtx.feedbackGold, "Ultimate lone-target volley pays 3 x 15 = 45 gold");
        close(46.0, soloUlt.health, "Ultimate: 100 - 3 x 18 = 46 HP");

        // 2) Single zombie dies on the second hit: dead target removed, chain stops.
        final FakeWeaponContext soloDeadCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie fragile = soloDeadCtx.spawn("Fragile", 0.0, 0.0, 0.0, 0.6, 1.95, 20.0);
        fireZapper(soloDeadCtx, WeaponType.ZAPPER, fragile, aim);
        eq(2, soloDeadCtx.damageTargets.size(), "20 HP zombie dies on hit 2 -> only 2 hits delivered, no corpse hits");
        close(12.0, soloDeadCtx.damageAmounts.get(0), "first hit deals 12");
        close(12.0, soloDeadCtx.damageAmounts.get(1), "second (lethal) hit deals the full 12 too");
        eq(List.of(30L), soloDeadCtx.feedbackGold, "2 landed hits pay 2 x 15 = 30 gold");
        eq(1, soloDeadCtx.bulletEffectTargets.size(), "bullet effects only on the surviving first hit");
        eq(List.of(fragile.id), soloDeadCtx.killEvents, "the fragile zombie is killed exactly once");
        eq(2, soloDeadCtx.impacts.size(), "two delivered hits spawn two impacts");
        check(fragile.health <= 0.0, "20 HP - 24 damage is dead");

        // 3) Two zombies: base 4 hits alternate A B A B; Ultimate 5 hits A B A B A.
        final FakeWeaponContext pairCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie a = pairCtx.spawn("A", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie b = pairCtx.spawn("B", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(pairCtx, WeaponType.ZAPPER, a, aim);
        eq(4, pairCtx.damageTargets.size(), "two zombies, base Zapper: still 4 hits");
        check(pairCtx.damageTargets.get(0) == a.proxy && pairCtx.damageTargets.get(1) == b.proxy
                        && pairCtx.damageTargets.get(2) == a.proxy && pairCtx.damageTargets.get(3) == b.proxy,
                "two zombies bounce A B A B for 4 hits");
        eq(2, hitsOn(pairCtx, a), "A takes 2 of the 4 hits");
        eq(2, hitsOn(pairCtx, b), "B takes 2 of the 4 hits");
        eq(List.of(60L), pairCtx.feedbackGold, "two-target volley pays 4 x 15 = 60 gold in total");
        close(76.0, a.health, "A: 100 - 2 x 12 = 76 HP");
        close(76.0, b.health, "B: 100 - 2 x 12 = 76 HP");
        eq(0, pairCtx.hurtDroppedHits,
                "two-target A B A B: the repeated A/B bounces all land (no hurt-invulnerability loss)");
        for (final double amount : pairCtx.damageAmounts) {
            close(12.0, amount, "each two-target base bounce deals full 12 damage");
        }

        final FakeWeaponContext pairUltCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie ua = pairUltCtx.spawn("A", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie ub = pairUltCtx.spawn("B", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(pairUltCtx, WeaponType.ZAPPER_ULTIMATE, ua, aim);
        eq(5, pairUltCtx.damageTargets.size(), "two zombies, Ultimate Zapper: 5 hits");
        eq(3, hitsOn(pairUltCtx, ua), "Ultimate A B A B A: A takes 3 hits");
        eq(2, hitsOn(pairUltCtx, ub), "Ultimate A B A B A: B takes 2 hits");
        check(pairUltCtx.damageTargets.get(4) == ua.proxy, "5th Ultimate bounce wraps back to the primary");
        eq(List.of(75L), pairUltCtx.feedbackGold, "Ultimate pays 5 x 15 = 75 gold");
        close(46.0, ua.health, "Ultimate A: 100 - 3 x 18 = 46 HP");
        close(64.0, ub.health, "Ultimate B: 100 - 2 x 18 = 64 HP");
        for (final double amount : pairUltCtx.damageAmounts) {
            close(18.0, amount, "each two-target Ultimate bounce deals full 18 damage");
        }
        eq(0, pairUltCtx.hurtDroppedHits,
                "two-target Ultimate A B A B A: no repeated same-tick bounce loses damage");

        // 4) Enough living targets: 4 distinct for base; 4th target beyond the
        // base pool stays untouched; Ultimate reaches 5 distinct targets.
        final FakeWeaponContext fiveCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie p5 = fiveCtx.spawn("P", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie m1 = fiveCtx.spawn("M1", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie m2 = fiveCtx.spawn("M2", 2.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie m3 = fiveCtx.spawn("M3", 3.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie m4 = fiveCtx.spawn("M4", 4.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(fiveCtx, WeaponType.ZAPPER, p5, aim);
        eq(4, fiveCtx.damageTargets.size(), "5 living targets, base Zapper: pool capped at 4 hits");
        eq(4, distinctHitTargets(fiveCtx), "base Zapper hits 4 different targets when enough are in range");
        eq(1, hitsOn(fiveCtx, p5), "base pool: primary hit once");
        eq(1, hitsOn(fiveCtx, m1), "base pool: nearest neighbour M1 hit once");
        eq(1, hitsOn(fiveCtx, m2), "base pool: M2 hit once");
        eq(1, hitsOn(fiveCtx, m3), "base pool: M3 hit once");
        eq(0, hitsOn(fiveCtx, m4), "base pool: farthest M4 is outside the 4-target cap");
        close(100.0, m4.health, "M4 keeps 100 HP");

        final FakeWeaponContext fiveUltCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie p5u = fiveUltCtx.spawn("P", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie u1 = fiveUltCtx.spawn("M1", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie u2 = fiveUltCtx.spawn("M2", 2.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie u3 = fiveUltCtx.spawn("M3", 3.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie u4 = fiveUltCtx.spawn("M4", 4.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(fiveUltCtx, WeaponType.ZAPPER_ULTIMATE, p5u, aim);
        eq(5, fiveUltCtx.damageTargets.size(), "5 living targets, Ultimate Zapper: 5 hits");
        eq(5, distinctHitTargets(fiveUltCtx), "Ultimate Zapper hits 5 different targets when enough are in range");
        eq(5, hitsOn(fiveUltCtx, p5u) + hitsOn(fiveUltCtx, u1) + hitsOn(fiveUltCtx, u2)
                + hitsOn(fiveUltCtx, u3) + hitsOn(fiveUltCtx, u4), "Ultimate 5-target volley delivers 5 hits in total");
        eq(1, hitsOn(fiveUltCtx, p5u), "Ultimate pool: primary hit once");
        eq(1, hitsOn(fiveUltCtx, u1), "Ultimate pool: M1 hit once");
        eq(1, hitsOn(fiveUltCtx, u2), "Ultimate pool: M2 hit once");
        eq(1, hitsOn(fiveUltCtx, u3), "Ultimate pool: M3 hit once");
        eq(1, hitsOn(fiveUltCtx, u4), "Ultimate pool reaches the 5th (farthest) target once");
        eq(List.of(75L), fiveUltCtx.feedbackGold, "5-target Ultimate volley pays 75 gold");

        // 5) Death removal mid-chain: A (12 HP) dies on hit 1; B absorbs the
        // remaining base hits up to its own 2-hit cap.
        final FakeWeaponContext deathCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie da = deathCtx.spawn("A", 0.0, 0.0, 0.0, 0.6, 1.95, 12.0);
        final FakeZombie db = deathCtx.spawn("B", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(deathCtx, WeaponType.ZAPPER, da, aim);
        eq(3, deathCtx.damageTargets.size(), "A dies on hit 1, B absorbs 2 more and caps: 3 hits total");
        check(deathCtx.damageTargets.get(0) == da.proxy, "hit 1 goes to primary A");
        check(deathCtx.damageTargets.get(1) == db.proxy && deathCtx.damageTargets.get(2) == db.proxy,
                "hits 2-3 bounce to the only survivor B");
        eq(1, hitsOn(deathCtx, da), "dead A is never hit again");
        eq(2, hitsOn(deathCtx, db), "B takes 2 full hits before its cap");
        eq(List.of(da.id), deathCtx.killEvents, "A dies once");
        eq(List.of(45L), deathCtx.feedbackGold, "all 3 hits pay gold (3 x 15 = 45)");
        eq(2, deathCtx.bulletEffectTargets.size(), "bullet effects only on B's 2 surviving hits");
        close(76.0, db.health, "B: 100 - 2 x 12 = 76 HP");
        eq(3, deathCtx.impacts.size(), "all 3 delivered hits spawn impact particles");

        // 6) Death after surviving one bounce (A 20 HP): A B A(dead) B.
        final FakeWeaponContext death2Ctx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie ea = death2Ctx.spawn("A", 0.0, 0.0, 0.0, 0.6, 1.95, 20.0);
        final FakeZombie eb = death2Ctx.spawn("B", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(death2Ctx, WeaponType.ZAPPER, ea, aim);
        eq(4, death2Ctx.damageTargets.size(), "A B A(lethal) B: 4 hits");
        check(death2Ctx.damageTargets.get(0) == ea.proxy && death2Ctx.damageTargets.get(1) == eb.proxy
                        && death2Ctx.damageTargets.get(2) == ea.proxy && death2Ctx.damageTargets.get(3) == eb.proxy,
                "A B A B order when A dies on its second hit");
        eq(List.of(ea.id), death2Ctx.killEvents, "A killed exactly once");
        eq(List.of(60L), death2Ctx.feedbackGold, "4 landed hits pay 60 gold");
        close(76.0, eb.health, "B: 100 - 24 = 76 HP");

        // 6b) Both zombies die on their first hits: the chain stops early.
        final FakeWeaponContext allDeadCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie fa = allDeadCtx.spawn("A", 0.0, 0.0, 0.0, 0.6, 1.95, 12.0);
        final FakeZombie fb = allDeadCtx.spawn("B", 1.0, 0.0, 0.0, 0.6, 1.95, 12.0);
        fireZapper(allDeadCtx, WeaponType.ZAPPER, fa, aim);
        eq(2, allDeadCtx.damageTargets.size(), "both 12 HP zombies die: only 2 hits can land, chain stops early");
        eq(2, allDeadCtx.killEvents.size(), "two distinct kills recorded");
        eq(List.of(30L), allDeadCtx.feedbackGold, "two landed hits pay 30 gold");
        eq(0, distinctHitTargets(allDeadCtx) - 2, "the two hits land on the two distinct zombies");

        // 7) Chain radius: an out-of-range zombie is never chained.
        final FakeWeaponContext farCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie fp = farCtx.spawn("Primary", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie far = farCtx.spawn("Far", 7.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(farCtx, WeaponType.ZAPPER, fp, aim);
        eq(2, farCtx.damageTargets.size(), "zombie beyond the 6-block chain radius is not chained: base cap is 2 hits");
        eq(2, hitsOn(farCtx, fp), "primary takes the 2 base hits when no other zombie is in chain radius");
        eq(0, hitsOn(farCtx, far), "out-of-radius zombie is untouched");
        close(100.0, far.health, "out-of-radius zombie keeps its 100 HP");

        // 8) Enhanced critical aim: each capped bounce deals 2.0x (24) bypassing armor and pays 1.5x gold (22).
        final FakeWeaponContext critCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie crit = critCtx.spawn("Crit", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final Vector upAim = new Vector(0.0, 0.1, 1.0).normalize();
        check(CombatRules.isCriticalShot(upAim.getY()), "upward Zapper aim rolls a critical");
        fireZapper(critCtx, WeaponType.ZAPPER, crit, upAim);
        eq(2, critCtx.damageTargets.size(), "critical Zapper is still capped at 2 hits on a lone survivor");
        for (int i = 0; i < 2; i++) {
            close(24.0, critCtx.damageAmounts.get(i), "critical bounce " + i + " deals 2.0 x 12 = 24");
            close(24.0, critCtx.damageBypasses.get(i), "critical bounce " + i + " bypasses armor with its full 24");
        }
        for (final long base : critCtx.goldBaseAmounts) {
            eq(22L, base, "critical per-hit gold is 15 x 1.5 = 22");
        }
        eq(List.of(44L), critCtx.feedbackGold, "2 x 22 = 44 critical gold");
        eq(List.of(Boolean.TRUE), critCtx.feedbackCritical, "gold feedback carries the critical flag");
        close(52.0, crit.health, "Crit: 100 - 2 x 24 = 52 HP");

        // 9) No primary under the crosshair: unchanged -- only the aim tracer.
        final FakeWeaponContext missCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        missCtx.spawn("Bystander", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(missCtx, WeaponType.ZAPPER, null, aim);
        eq(1, missCtx.tracerTo.size(), "missed Zapper shot draws one aim tracer");
        eq(0, missCtx.damageTargets.size(), "missed Zapper shot deals no damage");
        eq(0, missCtx.goldBaseAmounts.size(), "missed Zapper shot pays no gold");
        eq(0, missCtx.feedbackGold.size(), "missed Zapper shot posts no gold feedback");
        eq(0, missCtx.chainSounds.size(), "missed Zapper shot plays no discharge sound");
    }

    /**
     * 2026-12-24 stacked critical model ("在原先...的基础上叠加新的爆头判定" +
     * "为史莱姆新增规则: 大于中心0.5必定暴击"):
     * (1) original directionY >= 0.03 upward rule unchanged;
     * (2) head-region hit crits on ANY height (top 30% for <= 1.40 m, top 15% crown
     *     for taller zombies, enabling high-ground downward headshots on normal
     *     zombies while keeping downward body shots and level eye shots non-crit);
     * (3) slimes / magma cubes crit guaranteed above centerY + 0.5.
     */
    private static void testLowTargetHeadshots() {
        final World world = fakeWorld();
        final GameplayOptions official = GameplayOptions.OFFICIAL;
        final Location eye = new Location(world, 0.0, 1.62, -4.0);
        // Baby zombie 0.975 m tall: head zone is top 30% -> [0.6825, 0.975].
        final Vector babyHeadAim = new Vector(0.0, 0.85 - 1.62, 4.0).normalize();
        final Vector babyBodyAim = new Vector(0.0, 0.25 - 1.62, 4.0).normalize();
        check(babyHeadAim.getY() < 0.0 && babyBodyAim.getY() < 0.0,
                "both baby head and body aims from eye 1.62 are downward");
        check(!CombatRules.isCriticalShot(babyHeadAim.getY()),
                "baby head aim fails the pure directionY >= 0.03 rule alone");

        // 1) Hitscan Pistol headshot on baby zombie -> critical + bypass + crit gold + crit sound.
        final FakeWeaponContext pistolHead = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie baby1 = pistolHead.spawn("Baby", 0.0, 0.0, 0.0, 0.3, 0.975, 100.0);
        pistolHead.pelletEntity = baby1.proxy;
        pistolHead.pelletEndpoint = new Location(world, 0.0, 0.88, -0.15);
        new HitscanBehavior().fire(pistolHead, fakePlayer(), null, WeaponType.PISTOL,
                eye, babyHeadAim, eye, 1_000L, 0);
        eq(1, pistolHead.damageTargets.size(), "Pistol headshot hits baby once");
        close(9.0, pistolHead.damageAmounts.get(0), "Official Pistol headshot on baby deals 6 x 1.5 = 9");
        close(9.0, pistolHead.damageBypasses.get(0), "Baby headshot bypasses its full 9 armor damage");
        eq(List.of(15L), pistolHead.feedbackGold, "Baby headshot pays 15 crit gold");
        eq(List.of(Boolean.TRUE), pistolHead.feedbackCritical, "Baby headshot gold line tagged Critical Hit");
        eq(List.of(Boolean.TRUE), pistolHead.hitSoundCritical, "Baby headshot plays high-pitch crit sound");
        close(91.0, baby1.health, "Baby 100 HP - 9 headshot = 91 HP");

        // 2) Hitscan Pistol body shot on the same baby -> still non-critical.
        final FakeWeaponContext pistolBody = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie baby2 = pistolBody.spawn("Baby", 0.0, 0.0, 0.0, 0.3, 0.975, 100.0);
        pistolBody.pelletEntity = baby2.proxy;
        pistolBody.pelletEndpoint = new Location(world, 0.0, 0.30, -0.15);
        new HitscanBehavior().fire(pistolBody, fakePlayer(), null, WeaponType.PISTOL,
                eye, babyBodyAim, eye, 1_000L, 0);
        close(6.0, pistolBody.damageAmounts.get(0), "Downward body shot on baby deals base 6, not crit");
        close(0.0, pistolBody.damageBypasses.get(0), "Downward body shot on baby bypasses 0 armor");
        eq(List.of(10L), pistolBody.feedbackGold, "Baby body shot pays base 10 gold");
        eq(List.of(Boolean.FALSE), pistolBody.feedbackCritical, "Baby body shot has no Critical Hit tag");

        // 3a) High-ground downward headshot on standing zombie (1.95 m) NOW CRITS (user's stacked rule).
        // Aim passes exactly through front-face point (0, 1.85, -0.3) -> entryY = 1.85 in [1.6575, 1.95].
        final FakeWeaponContext adultDownHead = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie adult = adultDownHead.spawn("Adult", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        adultDownHead.pelletEntity = adult.proxy;
        final Location highEye = new Location(world, 0.0, 5.0, -6.0);
        final Vector downAtAdultHead = new Vector(0.0, 1.85 - 5.0, -0.3 - (-6.0)).normalize();
        adultDownHead.pelletEndpoint = new Location(world, 0.0, 1.85, -0.3);
        check(downAtAdultHead.getY() < 0.0, "high-ground aim at adult head is downward");
        new HitscanBehavior().fire(adultDownHead, fakePlayer(), null, WeaponType.PISTOL,
                highEye, downAtAdultHead, highEye, 1_000L, 0);
        close(9.0, adultDownHead.damageAmounts.get(0),
                "High-ground downward headshot on standing zombie crits (6 x 1.5 = 9)");
        close(9.0, adultDownHead.damageBypasses.get(0), "High-ground adult headshot bypasses armor");
        eq(List.of(15L), adultDownHead.feedbackGold, "High-ground adult headshot pays 15 crit gold");
        eq(List.of(Boolean.TRUE), adultDownHead.feedbackCritical, "High-ground adult headshot tagged crit");

        // 3b) High-ground downward shot at standing zombie BODY -> still non-crit.
        final FakeWeaponContext adultDownBody = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie adultB = adultDownBody.spawn("Adult", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        adultDownBody.pelletEntity = adultB.proxy;
        final Vector downAtAdultBody = new Vector(0.0, 0.60 - 5.0, -0.3 - (-6.0)).normalize();
        adultDownBody.pelletEndpoint = new Location(world, 0.0, 0.60, -0.3);
        new HitscanBehavior().fire(adultDownBody, fakePlayer(), null, WeaponType.PISTOL,
                highEye, downAtAdultBody, highEye, 1_000L, 0);
        close(6.0, adultDownBody.damageAmounts.get(0),
                "High-ground downward BODY shot on standing zombie stays base 6");
        close(0.0, adultDownBody.damageBypasses.get(0), "High-ground body shot bypasses 0");

        // 3c) Level ground eye-height shot on standing zombie -> still non-crit (original rule preserved).
        final FakeWeaponContext adultLevel = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie adultL = adultLevel.spawn("Adult", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        adultLevel.pelletEntity = adultL.proxy;
        final Location levelEye = new Location(world, 0.0, 1.62, -6.0);
        final Vector levelAim = new Vector(0.0, 0.0, 1.0);
        adultLevel.pelletEndpoint = new Location(world, 0.0, 1.62, -0.3);
        new HitscanBehavior().fire(adultLevel, fakePlayer(), null, WeaponType.PISTOL,
                levelEye, levelAim, levelEye, 1_000L, 0);
        close(6.0, adultLevel.damageAmounts.get(0), "Level eye-height shot on standing zombie stays non-crit");
        eq(List.of(10L), adultLevel.feedbackGold, "Level eye-height shot pays base 10 gold");

        // 4) Zapper direct headshot on baby -> primary crit flag shared with chain as before.
        final FakeWeaponContext zapHead = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie zapBaby = zapHead.spawn("ZapBaby", 0.0, 0.0, 0.0, 0.3, 0.975, 100.0);
        final Vector zapAim = new Vector(0.0, 0.85 - 1.62, 2.0).normalize(); // fireZapper eye z = -2
        fireZapper(zapHead, WeaponType.ZAPPER, zapBaby, zapAim);
        check(zapHead.damageTargets.size() >= 1, "Zapper lands at least the primary hit on baby");
        final double zapCrit = CombatRules.criticalDamage(WeaponType.ZAPPER.getDamage(), official);
        for (int i = 0; i < zapHead.damageAmounts.size(); i++) {
            close(zapCrit, zapHead.damageAmounts.get(i), "Zapper bounce " + i + " uses critical damage");
            close(zapCrit, zapHead.damageBypasses.get(i), "Zapper bounce " + i + " bypasses armor");
        }
        eq(List.of(Boolean.TRUE), zapHead.feedbackCritical, "Zapper volley reports critical gold feedback");

        // 5) Shotgun official per-pellet rays: head-aimed blast on baby crits its landed pellets.
        final FakeWeaponContext sgHead = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie sgBaby = sgHead.spawn("SgBaby", 0.0, 0.0, 0.0, 0.3, 0.975, 1_000.0);
        sgHead.pelletEntity = sgBaby.proxy;
        sgHead.pelletEndpoint = new Location(world, 0.0, 0.88, -0.15);
        new ShotgunBehavior().fire(sgHead, fakePlayer(), null, WeaponType.SHOTGUN,
                eye, babyHeadAim, eye, 1_000L, 0);
        eq(1, sgHead.damageTargets.size(), "Shotgun head blast settles baby once");
        close(67.5, sgHead.damageAmounts.get(0),
                "10 headshot Shotgun pellets x 6.75 = 67.5 (baby 1000 HP keeps all 10 landed)");
        close(67.5, sgHead.damageBypasses.get(0), "All 10 critical pellets bypass armor");
        eq(10, sgHead.feedbackGold.size(), "10 landed pellets pay gold");
        for (int i = 0; i < sgHead.feedbackGold.size(); i++) {
            eq(12L, sgHead.feedbackGold.get(i).longValue(), "Headshot pellet pays 12 crit gold");
            check(sgHead.feedbackCritical.get(i), "Pellet " + i + " tagged critical");
        }
        eq(List.of(Boolean.TRUE), sgHead.hitSoundCritical, "Surviving baby plays crit hit sound");

        // 6) Flamethrower pointed at baby head: crosshair head zone crits even though jet sample aims down.
        final FakeWeaponContext flameHead = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie flBaby = flameHead.spawn("FlBaby", 0.0, 0.0, 0.0, 0.3, 0.975, 100.0);
        flameHead.pelletEntity = flBaby.proxy;
        flameHead.pelletEndpoint = new Location(world, 0.0, 0.88, -0.15);
        new FlameStreamBehavior().fire(flameHead, fakePlayer(), null, WeaponType.FLAMETHROWER,
                eye, babyHeadAim, eye, 1_000L, 0);
        eq(1, flameHead.damageTargets.size(), "Flamethrower jet hits baby once");
        final double flameCrit = CombatRules.criticalDamage(WeaponType.FLAMETHROWER.getDamage(), official);
        close(flameCrit, flameHead.damageAmounts.get(0), "Flamethrower headshot deals critical damage");
        close(flameCrit, flameHead.damageBypasses.get(0), "Flamethrower headshot bypasses armor");
        eq(List.of(Boolean.TRUE), flameHead.feedbackCritical, "Flamethrower headshot tagged critical");

        // 7) Forgiveness-shell fallback vs strict along-ray check for pellets that miss the real box.
        final FakeZombie baby3 = pistolHead.spawn("GrazeBaby", 0.0, 0.0, 0.0, 0.3, 0.975, 100.0);
        final Vector overHeadAim = new Vector(0.0, 1.05 - 1.62, 4.0).normalize(); // enters z plane above 0.975
        check(Double.isNaN(CombatRules.rayBoxEntryY(eye.getX(), eye.getY(), eye.getZ(),
                        overHeadAim.getX(), overHeadAim.getY(), overHeadAim.getZ(),
                        CriticalHitResolver.boundsOf(baby3.proxy), 32.0)),
                "over-head graze ray misses unexpanded baby box");
        check(CriticalHitResolver.isAreaCrit(baby3.proxy, eye, overHeadAim,
                        new Location(world, 0.0, 0.96, -0.3), 32.0),
                "trace endpoint at head height via 0.35 shell counts as headshot for direct hits");
        check(!CriticalHitResolver.isCriticalAlongRay(baby3.proxy, eye, overHeadAim, 32.0),
                "strict cone-pellet check ignores rays that miss the real head box (keeps pellet mix)");

        // 8) boundsOf fallback when getBoundingBox() is unavailable.
        final LivingEntity noBoxProxy = (LivingEntity) Proxy.newProxyInstance(
                LivingEntity.class.getClassLoader(), new Class<?>[]{LivingEntity.class},
                (p, m, a) -> switch (m.getName()) {
                    case "getLocation" -> new Location(world, 0.0, 0.0, 0.0);
                    case "getHeight" -> 0.975;
                    case "getWidth" -> 0.30;
                    default -> defaultReturn(m.getReturnType());
                });
        close(0.975, CriticalHitResolver.boundsOf(noBoxProxy).height(),
                "boundsOf falls back to location/height/width when getBoundingBox is null");
        check(CriticalHitResolver.isAreaCrit(noBoxProxy, eye, babyHeadAim, null, 32.0),
                "boundsOf fallback box still supports headshot geometry");

        // 9) Slime rule ("大于中心0.5必定暴击") — big Slime 4.59 m tall:
        // centerY = 2.295 -> threshold = 2.795; 15% head zone starts at 3.9015.
        // Hit at 3.2 is BELOW head zone and on a downward ray, so ONLY the slime rule can crit it.
        final Location slimeEye = new Location(world, 0.0, 6.0, -8.0);
        final Vector slimeAboveAim = new Vector(0.0, 3.2 - 6.0, -2.295 - (-8.0)).normalize();
        check(slimeAboveAim.getY() < 0.0, "downward ray used for slime above-center test");

        final FakeWeaponContext slimeCritCtx = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie blob = slimeCritCtx.spawn("Blob", 0.0, 0.0, 0.0, 4.59, 4.59, 1_000.0);
        blob.type = org.bukkit.entity.EntityType.SLIME;
        slimeCritCtx.pelletEntity = blob.proxy;
        slimeCritCtx.pelletEndpoint = new Location(world, 0.0, 3.2, -2.295);
        check(CriticalHitResolver.isSlimeEntity(blob.proxy), "EntityType.SLIME recognized as slime");
        new HitscanBehavior().fire(slimeCritCtx, fakePlayer(), null, WeaponType.PISTOL,
                slimeEye, slimeAboveAim, slimeEye, 1_000L, 0);
        close(9.0, slimeCritCtx.damageAmounts.get(0), "Slime above center+0.5 (at 3.2 < head zone) guaranteed crit");
        close(9.0, slimeCritCtx.damageBypasses.get(0), "Slime above-center crit bypasses armor");
        eq(List.of(15L), slimeCritCtx.feedbackGold, "Slime above-center crit pays 15 gold");

        // Control A: identical box and downward ray on a non-slime -> NOT crit (head zone 3.9015 not met).
        final FakeWeaponContext nonSlimeCtrl = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie nonSlimeBig = nonSlimeCtrl.spawn("TallCube", 0.0, 0.0, 0.0, 4.59, 4.59, 1_000.0);
        nonSlimeBig.type = org.bukkit.entity.EntityType.IRON_GOLEM;
        nonSlimeCtrl.pelletEntity = nonSlimeBig.proxy;
        nonSlimeCtrl.pelletEndpoint = new Location(world, 0.0, 3.2, -2.295);
        check(!CriticalHitResolver.isSlimeEntity(nonSlimeBig.proxy), "Iron Golem is not a slime");
        new HitscanBehavior().fire(nonSlimeCtrl, fakePlayer(), null, WeaponType.PISTOL,
                slimeEye, slimeAboveAim, slimeEye, 1_000L, 0);
        close(6.0, nonSlimeCtrl.damageAmounts.get(0), "Same point on non-slime below head zone is non-crit");

        // Control B: Slime below center+0.5 (hit at 2.4 <= 2.795, outside head zone) on downward ray -> non-crit.
        final FakeWeaponContext slimeBelowCtx = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie blobLow = slimeBelowCtx.spawn("Blob", 0.0, 0.0, 0.0, 4.59, 4.59, 1_000.0);
        blobLow.type = org.bukkit.entity.EntityType.SLIME;
        slimeBelowCtx.pelletEntity = blobLow.proxy;
        slimeBelowCtx.pelletEndpoint = new Location(world, 0.0, 2.4, -2.295);
        final Vector slimeBelowAim = new Vector(0.0, 2.4 - 6.0, -2.295 - (-8.0)).normalize();
        new HitscanBehavior().fire(slimeBelowCtx, fakePlayer(), null, WeaponType.PISTOL,
                slimeEye, slimeBelowAim, slimeEye, 1_000L, 0);
        close(6.0, slimeBelowCtx.damageAmounts.get(0), "Slime below center+0.5 on downward ray is non-crit");

        // Magma Cube also counts: height 2.04 -> center 1.02, threshold 1.52, head zone starts 1.734.
        // Hit at 1.62 is above 1.52 but below 1.734 -> crits only via magma-cube slime rule.
        final FakeWeaponContext magmaCtx = new FakeWeaponContext(world, runningSession(official));
        final FakeZombie magma = magmaCtx.spawn("MagmaBlob", 0.0, 0.0, 0.0, 2.04, 2.04, 1_000.0);
        magma.type = org.bukkit.entity.EntityType.MAGMA_CUBE;
        magmaCtx.pelletEntity = magma.proxy;
        final Location magmaEye = new Location(world, 0.0, 4.0, -8.0);
        final Vector magmaAim = new Vector(0.0, 1.62 - 4.0, -1.02 - (-8.0)).normalize();
        magmaCtx.pelletEndpoint = new Location(world, 0.0, 1.62, -1.02);
        new HitscanBehavior().fire(magmaCtx, fakePlayer(), null, WeaponType.PISTOL,
                magmaEye, magmaAim, magmaEye, 1_000L, 0);
        close(9.0, magmaCtx.damageAmounts.get(0), "Magma Cube above center+0.5 (1.62 in (1.52, 1.734)) crits");

        // Zapper also honors the slime rule via the shared resolver.
        final FakeWeaponContext zapSlimeCtx = new FakeWeaponContext(world, runningSession(official));
        // Slime at z = 6 -> front face minZ = 6 - 2.295 = 3.705 in front of eye z = -2.
        // Entry height 3.0 > centerY+0.5 = 2.795 and < head zone 3.9015 -> only slime rule triggers.
        final FakeZombie farSlime = zapSlimeCtx.spawn("FarBlob", 0.0, 0.0, 6.0, 4.59, 4.59, 1_000.0);
        farSlime.type = org.bukkit.entity.EntityType.SLIME;
        final Location zapEye = new Location(world, 0.0, 4.0, -2.0);
        final Vector zapSlimeAim = new Vector(0.0, 3.0 - 4.0, 3.705 - (-2.0)).normalize();
        zapSlimeCtx.pelletEntity = farSlime.proxy;
        zapSlimeCtx.pelletEndpoint = new Location(world, 0.0, 3.0, 3.705);
        new ChainLightningBehavior().fire(zapSlimeCtx, fakePlayer(), null, WeaponType.ZAPPER,
                zapEye, zapSlimeAim, zapEye, 1_000L, 0);
        final double zapSlimeCritDmg = CombatRules.criticalDamage(WeaponType.ZAPPER.getDamage(), official);
        check(zapSlimeCtx.damageAmounts.size() >= 1, "Zapper hits slime primary");
        for (final double d : zapSlimeCtx.damageAmounts) {
            close(zapSlimeCritDmg, d, "Zapper slime above-center primary applies crit damage to bounces");
        }
        eq(List.of(Boolean.TRUE), zapSlimeCtx.feedbackCritical, "Zapper slime above-center volley tagged crit");
    }

    public static void main(final String[] args) throws Exception {
        testShotgunBehaviorHitPoints();
        testZapperBounceBehavior();
        testGameplayRuleVariants();
        testLowTargetHeadshots();
        System.out.println("WEAPON_BEHAVIOR_SELFTEST_PASS=" + passed);
    }
}
