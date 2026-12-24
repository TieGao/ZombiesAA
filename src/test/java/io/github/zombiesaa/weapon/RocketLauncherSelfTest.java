package io.github.zombiesaa.weapon;

import io.github.zombiesaa.core.content.RocketLauncherRules;
import io.github.zombiesaa.core.content.ShotBehavior;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import io.github.zombiesaa.runtime.weapon.ExplosiveBehavior;
import io.github.zombiesaa.runtime.weapon.WeaponContext;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Pure-JDK checks for the map-only Rocket Launcher: published catalogue rows,
 * the [remake] blast rules, and the ExplosiveBehavior settlement path using a
 * dynamic-proxy WeaponContext (no Bukkit server needed).
 */
public final class RocketLauncherSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void close(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 1.0e-6) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    public static void main(final String[] args) {
        testRules();
        testSettlement();
        System.out.println("ROCKET_LAUNCHER_SELFTEST_PASS=" + passed);
    }

    private static void testRules() {
        check(RocketLauncherRules.isRocket(WeaponType.ROCKET_LAUNCHER), "base form is a rocket");
        check(RocketLauncherRules.isRocket(WeaponType.ROCKET_LAUNCHER_ULTIMATE), "ultimate form is a rocket");
        check(!RocketLauncherRules.isRocket(WeaponType.SNIPER), "sniper is not a rocket");
        check(!RocketLauncherRules.isRocket(null), "null is not a rocket");
        eq(ShotBehavior.EXPLOSIVE, WeaponType.ROCKET_LAUNCHER.getShotBehavior(), "rocket shot behavior");

        close(4.0, RocketLauncherRules.BLAST_RADIUS, "blast radius [remake]");
        close(30.0, RocketLauncherRules.directDamage(WeaponType.ROCKET_LAUNCHER),
                "base direct hit is published 15 x 2");
        close(40.0, RocketLauncherRules.directDamage(WeaponType.ROCKET_LAUNCHER_ULTIMATE),
                "ultimate direct hit is published 20 x 2");
        close(0.0, RocketLauncherRules.directDamage(WeaponType.SNIPER), "non-rocket direct damage is 0");

        close(1.0, RocketLauncherRules.splashFraction(0.0), "center splash is full damage");
        close(0.625, RocketLauncherRules.splashFraction(2.0), "half-radius linear falloff (1 - 0.75 * 0.5)");
        close(0.25, RocketLauncherRules.splashFraction(4.0), "edge splash is 25 percent [remake]");
        close(0.0, RocketLauncherRules.splashFraction(4.001), "outside radius is zero");
        close(0.0, RocketLauncherRules.splashFraction(-1.0), "negative distance is zero");
        close(15.0, RocketLauncherRules.splashDamage(WeaponType.ROCKET_LAUNCHER, 0.0),
                "base center splash damage");
        close(9.375, RocketLauncherRules.splashDamage(WeaponType.ROCKET_LAUNCHER, 2.0),
                "base half-radius splash damage");
        close(12.5, RocketLauncherRules.splashDamage(WeaponType.ROCKET_LAUNCHER_ULTIMATE, 2.0),
                "ultimate half-radius splash damage");
        close(0.0, RocketLauncherRules.splashDamage(WeaponType.SNIPER, 0.0), "non-rocket splash is 0");
    }

    /** Minimal live target with a dynamic-proxy LivingEntity surface. */
    private static final class Target {
        final UUID id = UUID.randomUUID();
        final World world;
        final double x;
        final double y;
        final double z;
        double health = 500.0;
        final LivingEntity entity;

        Target(final World world, final double x, final double y, final double z) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.entity = (LivingEntity) Proxy.newProxyInstance(LivingEntity.class.getClassLoader(),
                    new Class<?>[]{LivingEntity.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getUniqueId": return id;
                            case "getLocation": return new Location(world, x, y, z);
                            case "getHeight": return 2.0;
                            case "isValid": return health > 0.0;
                            case "isDead": return health <= 0.0;
                            case "getHealth": return Math.max(0.0, health);
                            case "equals": return proxy == args[0];
                            case "hashCode": return System.identityHashCode(proxy);
                            case "toString": return "RocketTarget";
                            default: return defaultValue(method.getReturnType());
                        }
                    });
        }
    }

    private static Object defaultValue(final Class<?> type) {
        if (type == boolean.class) return Boolean.FALSE;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0.0f;
        if (type == double.class) return 0.0d;
        if (type == char.class) return '\0';
        return null;
    }

    private static void testSettlement() {
        final World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(),
                new Class<?>[]{World.class}, (proxy, method, args) -> {
                    if ("equals".equals(method.getName())) return proxy == args[0];
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    if ("toString".equals(method.getName())) return "RocketFakeWorld";
                    return defaultValue(method.getReturnType());
                });
        final Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (proxy, method, args) -> {
                    if ("equals".equals(method.getName())) return proxy == args[0];
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    if ("toString".equals(method.getName())) return "RocketFakePlayer";
                    return defaultValue(method.getReturnType());
                });

        final Location center = new Location(world, 0.0, 1.0, 0.0);
        final Target atCenter = new Target(world, 0.0, 0.0, 0.0);
        final Target atTwo = new Target(world, 2.0, 0.0, 0.0);
        final Target outside = new Target(world, 5.0, 0.0, 0.0);
        final List<LivingEntity> areaTargets = List.of(atCenter.entity, atTwo.entity, outside.entity);
        final List<Double> damage = new ArrayList<>();
        final List<Long> baseGolds = new ArrayList<>();
        final List<Boolean> feedbackCritical = new ArrayList<>();
        final List<Double> feedbackGold = new ArrayList<>();
        final List<Boolean> hitSoundCritical = new ArrayList<>();
        final List<String> bulletEffects = new ArrayList<>();
        final AtomicLong tracerCalls = new AtomicLong();

        final WeaponContext ctx = (WeaponContext) Proxy.newProxyInstance(WeaponContext.class.getClassLoader(),
                new Class<?>[]{WeaponContext.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "equals": return proxy == args[0];
                        case "hashCode": return System.identityHashCode(proxy);
                        case "toString": return "RocketFakeContext";
                        case "activeWorld": return world;
                        case "tracePellet": return new PelletTrace(null, null, -1.0, center);
                        case "findBlastTargets": return areaTargets;
                        case "instaKillActiveFor": return false;
                        case "awardHitGold": {
                            baseGolds.add((Long) args[2]);
                            return args[2];
                        }
                        case "damageZombieFromSession": {
                            final LivingEntity target = (LivingEntity) args[0];
                            final double amount = (Double) args[2];
                            damage.add(amount);
                            if (target == atCenter.entity) atCenter.health -= amount;
                            if (target == atTwo.entity) atTwo.health -= amount;
                            if (target == outside.entity) outside.health -= amount;
                            return null;
                        }
                        case "applyBulletEffects":
                            bulletEffects.add(String.valueOf(args[2]));
                            return null;
                        case "drawWeaponTracer":
                            tracerCalls.incrementAndGet();
                            return null;
                        case "spawnImpactParticles":
                        case "playHitSound": {
                            if ("playHitSound".equals(method.getName())) {
                                hitSoundCritical.add((Boolean) args[2]);
                            }
                            return null;
                        }
                        case "goldFeedback": {
                            feedbackGold.add(((Number) args[1]).doubleValue());
                            feedbackCritical.add((Boolean) args[2]);
                            return null;
                        }
                        default: return defaultValue(method.getReturnType());
                    }
                });

        final Location eye = new Location(world, 0.0, 2.0, 0.0);
        final Vector aim = new Vector(0.0, -1.0, 0.0);
        new ExplosiveBehavior().fire(ctx, player, (GamePlayer) null, WeaponType.ROCKET_LAUNCHER,
                eye, aim, new Location(world, 0.0, 2.0, 0.75), 1000L, 1);

        eq(2, damage.size(), "only in-radius targets take damage");
        close(15.0, damage.get(0), "center splash uses base 15 damage (no crit)");
        close(9.375, damage.get(1), "two-block splash uses linear falloff");
        eq(List.of(20L, 20L), baseGolds, "each damaged target checks in its 20 base hit gold");
        close(485.0, atCenter.health, "center target health after damage");
        close(490.625, atTwo.health, "two-block target health after damage");
        close(500.0, outside.health, "outside target is untouched");
        check(bulletEffects.isEmpty(), "explosion never applies Flame/Frozen bullet effects");
        eq(List.of(Boolean.FALSE), hitSoundCritical, "rocket hit sound is never critical");
        eq(1, feedbackGold.size(), "one gold feedback line per trigger pull");
        close(40.0, feedbackGold.get(0), "gold feedback sums both landed rocket hits");
        eq(Boolean.FALSE, feedbackCritical.get(0), "gold feedback is never marked critical");
        eq(1L, tracerCalls.get(), "one rocket trail is drawn from muzzle to impact");
    }
}
