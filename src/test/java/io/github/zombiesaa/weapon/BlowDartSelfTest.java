package io.github.zombiesaa.weapon;

import io.github.zombiesaa.core.content.BlowDartRules;
import io.github.zombiesaa.core.content.ShotBehavior;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.runtime.weapon.HitscanBehavior;
import io.github.zombiesaa.runtime.weapon.WeaponContext;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-JDK checks for the map-only Blow Dart: published stats, Pig Zombie
 * poison immunity, and the HitscanBehavior rider hook on surviving targets.
 */
public final class BlowDartSelfTest {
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
        testBehavior();
        System.out.println("BLOW_DART_SELFTEST_PASS=" + passed);
    }

    private static void testRules() {
        check(BlowDartRules.isBlowDart(WeaponType.BLOW_DART), "base Blow Dart recognized");
        check(BlowDartRules.isBlowDart(WeaponType.BLOW_DART_ULTIMATE), "ultimate Blow Dart recognized");
        check(!BlowDartRules.isBlowDart(WeaponType.ZOMBIE_SOAKER), "Soaker is not Blow Dart");
        check(!BlowDartRules.isBlowDart(null), "null is not Blow Dart");
        eq(ShotBehavior.HITSCAN, WeaponType.BLOW_DART.getShotBehavior(), "Blow Dart uses HITSCAN");
        eq(4000L, BlowDartRules.POISON_DURATION_MILLIS, "[remake] poison duration 4 s");
        eq(500L, BlowDartRules.POISON_TICK_INTERVAL_MILLIS, "published 0.5 s poison cadence");
        close(1.0, BlowDartRules.POISON_TICK_DAMAGE, "published 1 HP per poison tick");
        eq(8, BlowDartRules.poisonTickCount(), "4 s / 0.5 s = 8 poison pulses");
        eq(4000L, BlowDartRules.SLOW_DURATION_MILLIS, "[remake] slow duration 4 s");
        eq(0, BlowDartRules.SLOW_AMPLIFIER, "[remake] Slowness I");

        check(BlowDartRules.isPoisonImmune(ZombieKind.PIG_ZOMBIE, null), "base Pig Zombie is poison-immune");
        check(BlowDartRules.isPoisonImmune(ZombieKind.ALIEN, "de_pig_zombie"), "DE Pig Zombie profile is poison-immune");
        check(BlowDartRules.isPoisonImmune(ZombieKind.ALIEN, "DE_PIG_ZOMBIE"), "profile match is case-insensitive");
        check(!BlowDartRules.isPoisonImmune(ZombieKind.PIG_ZOMBIE, "de_zombie"),
                "profile wins over reused slot");
        check(!BlowDartRules.isPoisonImmune(ZombieKind.ALIEN, null), "Alien is poisonable");
        check(!BlowDartRules.isPoisonImmune(ZombieKind.BLAZE, null), "Blaze is poisonable");
        check(!BlowDartRules.isPoisonImmune(null, null), "null target is not immune");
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

    private static final class Target {
        final UUID id = UUID.randomUUID();
        final LivingEntity entity;
        final String name;
        double health;

        Target(final World world, final String name, final double x, final double health) {
            this.name = name;
            this.health = health;
            this.entity = (LivingEntity) Proxy.newProxyInstance(LivingEntity.class.getClassLoader(),
                    new Class<?>[]{LivingEntity.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getUniqueId": return id;
                            case "getName": return this.name;
                            case "getLocation": return new Location(world, x, 0.0, 0.0);
                            case "getHeight": return 2.0;
                            case "getWidth": return 0.6;
                            case "getBoundingBox": return null;
                            case "getType": return EntityType.ZOMBIE;
                            case "isValid": return health > 0.0;
                            case "isDead": return health <= 0.0;
                            case "getHealth": return Math.max(0.0, health);
                            case "getScoreboardTags": return Set.<String>of();
                            case "equals": return proxy == args[0];
                            case "hashCode": return System.identityHashCode(proxy);
                            case "toString": return "BlowDartTarget(" + this.name + ")";
                            default: return defaultValue(method.getReturnType());
                        }
                    });
        }
    }

    private static void testBehavior() {
        final World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(),
                new Class<?>[]{World.class}, (proxy, method, args) -> {
                    if ("equals".equals(method.getName())) return proxy == args[0];
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    if ("toString".equals(method.getName())) return "BlowDartFakeWorld";
                    return defaultValue(method.getReturnType());
                });
        final Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (proxy, method, args) -> {
                    if ("equals".equals(method.getName())) return proxy == args[0];
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    if ("toString".equals(method.getName())) return "BlowDartFakePlayer";
                    return defaultValue(method.getReturnType());
        });
        final Target survivor = new Target(world, "Survivor", 2.0, 500.0);
        final Location hitPoint = new Location(world, 2.0, 1.0, 0.0);
        final List<PelletTrace> traces = List.of(
                new PelletTrace(new RayTraceResult(new Vector(0.0, 1.0, 0.0), survivor.entity),
                        null, -1.0, hitPoint));
        final Map<UUID, TrackedZombie> tracked = new LinkedHashMap<>();
        tracked.put(survivor.id, new TrackedZombie(survivor.entity, ZombieKind.ALIEN));
        final List<Double> damageAmounts = new ArrayList<>();
        final List<String> dartRiders = new ArrayList<>();
        final List<String> bulletEffects = new ArrayList<>();

        final WeaponContext ctx = (WeaponContext) Proxy.newProxyInstance(WeaponContext.class.getClassLoader(),
                new Class<?>[]{WeaponContext.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "equals": return proxy == args[0];
                        case "hashCode": return System.identityHashCode(proxy);
                        case "toString": return "BlowDartFakeContext";
                        case "gameplayOptions": return GameplayOptions.OFFICIAL;
                        case "zombies": return tracked;
                        case "tracePellet": return traces.get(0);
                        case "instaKillActiveFor": return false;
                        case "awardHitGold": return args[2];
                        case "damageZombieFromSession": {
                            final LivingEntity target = (LivingEntity) args[0];
                            final double amount = (Double) args[2];
                            damageAmounts.add(amount);
                            if (target == survivor.entity) survivor.health -= amount;
                            return null;
                        }
                        case "applyBulletEffects": {
                            bulletEffects.add(((LivingEntity) args[0]).getName());
                            return null;
                        }
                        case "applyBlowDartEffects": {
                            dartRiders.add(((LivingEntity) args[1]).getName());
                            return null;
                        }
                        default: return defaultValue(method.getReturnType());
                    }
                });
        final Location eye = new Location(world, 0.0, 1.0, 0.0);
        new HitscanBehavior().fire(ctx, player, null, WeaponType.BLOW_DART, eye,
                new Vector(1.0, 0.0, 0.0), new Location(world, 0.75, 1.0, 0.0), 1000L, 1);

        eq(1, damageAmounts.size(), "one dart hit settled");
        close(10.0, damageAmounts.get(0), "base dart damage is the published 10");
        eq(1, dartRiders.size(), "poison/slow rider runs for the survivor");
        eq(List.of("Survivor"), dartRiders, "rider target is the surviving zombie");
        eq(1, bulletEffects.size(), "bullet perks/effects also run for the survivor");
    }
}
