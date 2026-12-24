package io.github.zombiesaa.weapon;

import io.github.zombiesaa.core.content.ElderGunRules;
import io.github.zombiesaa.core.content.ShotBehavior;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import io.github.zombiesaa.runtime.weapon.HitscanBehavior;
import io.github.zombiesaa.runtime.weapon.WeaponContext;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-JDK checks for the map-only Elder Gun: catalogue rows, stun/immunity
 * rules and the shared HitscanBehavior integration (unlimited piercing + stun
 * only on surviving targets).
 */
public final class ElderGunSelfTest {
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
        System.out.println("ELDER_GUN_SELFTEST_PASS=" + passed);
    }

    private static void testRules() {
        check(ElderGunRules.isElderGun(WeaponType.ELDER_GUN), "base Elder Gun recognized");
        check(ElderGunRules.isElderGun(WeaponType.ELDER_GUN_ULTIMATE), "ultimate Elder Gun recognized");
        check(!ElderGunRules.isElderGun(WeaponType.ROCKET_LAUNCHER), "rocket is not Elder Gun");
        check(!ElderGunRules.isElderGun(null), "null is not Elder Gun");
        eq(ShotBehavior.HITSCAN, WeaponType.ELDER_GUN.getShotBehavior(), "Elder Gun uses HITSCAN behavior");

        eq(1500L, ElderGunRules.STUN_DURATION_MILLIS, "[remake] stun duration 1.5 s");
        eq(30, ElderGunRules.STUN_DURATION_TICKS, "1.5 s = 30 server ticks");
        eq(250, ElderGunRules.STUN_SLOWNESS_AMPLIFIER, "[remake] stun Slowness amplifier");
        eq(Integer.MAX_VALUE, ElderGunRules.UNLIMITED_PIERCE_TARGETS, "unlimited piercing sentinel");
        check(ElderGunRules.isStunImmuneProfile("de_ender_zombie"), "DE Ender Zombie is stun-immune");
        check(ElderGunRules.isStunImmuneProfile("DE_ENDER_ZOMBIE"), "profile matching is case-insensitive");
        check(!ElderGunRules.isStunImmuneProfile("de_zombie"), "ordinary DE zombie is stunnable");
        check(!ElderGunRules.isStunImmuneProfile(null), "null profile is stunnable");
        check(!ElderGunRules.canStunProfile("de_ender_zombie"), "canStunProfile rejects Ender Zombie");
        check(ElderGunRules.canStunProfile("de_zombie"), "canStunProfile accepts ordinary zombie");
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

        Target(final World world, final String name, final double x, final double y, final double z,
               final double health) {
            this.name = name;
            this.health = health;
            this.entity = (LivingEntity) Proxy.newProxyInstance(LivingEntity.class.getClassLoader(),
                    new Class<?>[]{LivingEntity.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getUniqueId": return id;
                            case "getName": return this.name;
                            case "getLocation": return new Location(world, x, y, z);
                            case "getHeight": return 2.0;
                            case "getWidth": return 0.6;
                            case "getBoundingBox": return null; // forces boundsOf fallback on proxies
                            case "getType": return EntityType.ZOMBIE;
                            case "isValid": return this.health > 0.0;
                            case "isDead": return this.health <= 0.0;
                            case "getHealth": return Math.max(0.0, this.health);
                            case "getScoreboardTags": return java.util.Set.of();
                            case "equals": return proxy == args[0];
                            case "hashCode": return System.identityHashCode(proxy);
                            case "toString": return "ElderTarget(" + this.name + ")";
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
                    if ("toString".equals(method.getName())) return "ElderFakeWorld";
                    return defaultValue(method.getReturnType());
                });
        final Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (proxy, method, args) -> {
                    if ("equals".equals(method.getName())) return proxy == args[0];
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    if ("toString".equals(method.getName())) return "ElderFakePlayer";
                    return defaultValue(method.getReturnType());
                });

        final Target survivesA = new Target(world, "A", 2.0, 0.0, 0.0, 500.0);
        final Target survivesB = new Target(world, "B", 4.0, 0.0, 0.0, 500.0);
        final Target diesC = new Target(world, "C", 6.0, 0.0, 0.0, 5.0);
        final List<PelletTrace> traces = new ArrayList<>();
        final Location hitPoint = new Location(world, 3.0, 1.0, 0.0);
        for (final Target target : List.of(survivesA, survivesB, diesC)) {
            traces.add(new PelletTrace(new RayTraceResult(new Vector(0.0, 1.0, 0.0), target.entity),
                    null, -1.0, hitPoint));
        }
        final List<LivingEntity> damaged = new ArrayList<>();
        final List<Double> damageAmounts = new ArrayList<>();
        final List<Long> baseGolds = new ArrayList<>();
        final List<String> bulletEffects = new ArrayList<>();
        final List<LivingEntity> stunned = new ArrayList<>();
        final List<Double> feedbackGold = new ArrayList<>();
        final List<Boolean> feedbackCritical = new ArrayList<>();
        final int[] requestedLimit = new int[]{-1};

        final WeaponContext ctx = (WeaponContext) Proxy.newProxyInstance(WeaponContext.class.getClassLoader(),
                new Class<?>[]{WeaponContext.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "equals": return proxy == args[0];
                        case "hashCode": return System.identityHashCode(proxy);
                        case "toString": return "ElderFakeContext";
                        case "gameplayOptions": return GameplayOptions.OFFICIAL;
                        case "zombies": return Map.of();
                        case "tracePelletPiercing": {
                            requestedLimit[0] = (Integer) args[2];
                            return traces;
                        }
                        case "tracePellet": return traces.get(0);
                        case "instaKillActiveFor": return false;
                        case "awardHitGold": {
                            baseGolds.add((Long) args[2]);
                            return args[2];
                        }
                        case "damageZombieFromSession": {
                            final LivingEntity target = (LivingEntity) args[0];
                            final double amount = (Double) args[2];
                            damaged.add(target);
                            damageAmounts.add(amount);
                            for (final Target candidate : List.of(survivesA, survivesB, diesC)) {
                                if (candidate.entity == target) candidate.health -= amount;
                            }
                            return null;
                        }
                        case "applyBulletEffects": {
                            bulletEffects.add(((LivingEntity) args[0]).getName());
                            return null;
                        }
                        case "applyStun": {
                            stunned.add((LivingEntity) args[0]);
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

        final Location eye = new Location(world, 0.0, 1.0, 0.0);
        new HitscanBehavior().fire(ctx, player, null, WeaponType.ELDER_GUN, eye,
                new Vector(1.0, 0.0, 0.0), new Location(world, 0.75, 1.0, 0.0), 1000L, 1);

        eq(Integer.MAX_VALUE, requestedLimit[0], "Elder Gun requests the unlimited piercing limit");
        eq(3, damaged.size(), "all three targets on the beam take damage");
        close(15.0, damageAmounts.get(0), "first target takes the published 15 non-crit damage");
        close(15.0, damageAmounts.get(1), "second pierced target takes 15 damage");
        close(15.0, damageAmounts.get(2), "third pierced target takes 15 damage");
        close(485.0, survivesA.health, "first target survives");
        close(485.0, survivesB.health, "second target survives");
        check(diesC.health <= 0.0, "third target dies (stun/effects must be skipped)");
        eq(2, bulletEffects.size(), "bullet effects only run on the two survivors");
        eq(List.of("A", "B"), bulletEffects, "bullet effects reach every survivor, not the corpse");
        eq(2, stunned.size(), "stun only runs on the two survivors");
        check(stunned.get(0) == survivesA.entity && stunned.get(1) == survivesB.entity,
                "both pierced survivors are stunned");
        eq(List.of(20L, 20L, 20L), baseGolds, "each landed beam target awards its 20 base hit gold");
        eq(1, feedbackGold.size(), "one gold summary for the beam");
        close(60.0, feedbackGold.get(0), "summary sums all three landed hits");
        eq(Boolean.FALSE, feedbackCritical.get(0), "unangled body hits are not critical");
    }
}
