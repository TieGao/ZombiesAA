package io.github.zombiesaa.weapon;

import io.github.zombiesaa.core.content.ShotBehavior;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.content.ZombieSoakerRules;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-JDK checks for the map-only Zombie Soaker: catalogue rows, fire-target
 * classification and the HitscanBehavior damage multiplier (3x base / 4x
 * Ultimate, gold unchanged).
 */
public final class ZombieSoakerSelfTest {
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
        System.out.println("ZOMBIE_SOAKER_SELFTEST_PASS=" + passed);
    }

    private static void testRules() {
        check(ZombieSoakerRules.isSoaker(WeaponType.ZOMBIE_SOAKER), "base Soaker recognized");
        check(ZombieSoakerRules.isSoaker(WeaponType.ZOMBIE_SOAKER_ULTIMATE), "ultimate Soaker recognized");
        check(!ZombieSoakerRules.isSoaker(WeaponType.ELDER_GUN), "Elder Gun is not Soaker");
        check(!ZombieSoakerRules.isSoaker(null), "null is not Soaker");
        eq(ShotBehavior.HITSCAN, WeaponType.ZOMBIE_SOAKER.getShotBehavior(), "Soaker uses single-target HITSCAN");
        eq(3.0, ZombieSoakerRules.BASE_FIRE_MULTIPLIER, "published base fire multiplier is 3x");
        eq(4.0, ZombieSoakerRules.ULTIMATE_FIRE_MULTIPLIER, "published ultimate fire multiplier is 4x");
        close(3.0, ZombieSoakerRules.fireMultiplier(WeaponType.ZOMBIE_SOAKER), "base form multiplier");
        close(4.0, ZombieSoakerRules.fireMultiplier(WeaponType.ZOMBIE_SOAKER_ULTIMATE), "ultimate multiplier");
        close(1.0, ZombieSoakerRules.fireMultiplier(WeaponType.RIFLE), "non-Soaker multiplier is 1");

        close(15.0, ZombieSoakerRules.damageAgainst(WeaponType.ZOMBIE_SOAKER, true), "base 5 x 3 = 15 vs fire");
        close(5.0, ZombieSoakerRules.damageAgainst(WeaponType.ZOMBIE_SOAKER, false), "base 5 vs non-fire");
        close(32.0, ZombieSoakerRules.damageAgainst(WeaponType.ZOMBIE_SOAKER_ULTIMATE, true),
                "ultimate 8 x 4 = 32 vs fire");
        close(8.0, ZombieSoakerRules.damageAgainst(WeaponType.ZOMBIE_SOAKER_ULTIMATE, false),
                "ultimate 8 vs non-fire");
        close(6.0, ZombieSoakerRules.damageAgainst(WeaponType.RIFLE, true), "non-Soaker keeps catalogue damage");
        close(0.0, ZombieSoakerRules.damageAgainst(null, true), "null type is safe");

        check(ZombieSoakerRules.isFireTarget(ZombieKind.PIG_ZOMBIE, null), "Pig Zombie is fire type");
        check(ZombieSoakerRules.isFireTarget(ZombieKind.MAGMA_BLOB, null), "Magma Blob is fire type");
        check(ZombieSoakerRules.isFireTarget(ZombieKind.MEGA_MAGMA, null), "Mega Magma is fire type");
        check(ZombieSoakerRules.isFireTarget(ZombieKind.BLAZE, null), "Blaze is fire type");
        check(ZombieSoakerRules.isFireTarget(ZombieKind.FIRE_LORD, null), "Fire Lord is fire type");
        check(ZombieSoakerRules.isFireTarget(ZombieKind.MOLTEN_ZOMBIE, null), "Molten Zombie is fire type");
        check(!ZombieSoakerRules.isFireTarget(ZombieKind.ALIEN, null), "Alien is not fire type");
        check(!ZombieSoakerRules.isFireTarget(null, null), "unknown target is not fire type");

        check(ZombieSoakerRules.isFireTarget(ZombieKind.SPACE_GRUNT, "de_fire_zombie"), "DE Fire Zombie profile wins");
        check(ZombieSoakerRules.isFireTarget(ZombieKind.EARTHWORM, "de_magma_zombie"), "DE Magma Zombie profile wins");
        check(ZombieSoakerRules.isFireTarget(ZombieKind.SPACE_GRUNT, "DE_FIRE_ZOMBIE"), "profile match is case-insensitive");
        check(!ZombieSoakerRules.isFireTarget(ZombieKind.MOLTEN_ZOMBIE, "de_bombie"),
                "DE Bombie reuses MOLTEN_ZOMBIE slot but profile wins => not fire");
        check(ZombieSoakerRules.isFireTarget(ZombieKind.PIG_ZOMBIE, "de_pig_zombie"), "DE Pig Zombie is fire type");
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
        String profileId = "de_fire_zombie";
        double health = 1000.0;

        Target(final World world) {
            this.entity = (LivingEntity) Proxy.newProxyInstance(LivingEntity.class.getClassLoader(),
                    new Class<?>[]{LivingEntity.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getUniqueId": return id;
                            case "getName": return "SoakerTarget";
                            case "getLocation": return new Location(world, 2.0, 0.0, 0.0);
                            case "getHeight": return 2.0;
                            case "getWidth": return 0.6;
                            case "getBoundingBox": return null;
                            case "getType": return EntityType.ZOMBIE;
                            case "isValid": return health > 0.0;
                            case "isDead": return health <= 0.0;
                            case "getHealth": return Math.max(0.0, health);
                            case "getScoreboardTags":
                                return profileId == null ? Set.<String>of()
                                        : Set.of("zombiesaa_profile_" + profileId);
                            case "equals": return proxy == args[0];
                            case "hashCode": return System.identityHashCode(proxy);
                            case "toString": return "SoakerTarget";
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
                    if ("toString".equals(method.getName())) return "SoakerFakeWorld";
                    return defaultValue(method.getReturnType());
                });
        final Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[]{Player.class}, (proxy, method, args) -> {
                    if ("equals".equals(method.getName())) return proxy == args[0];
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    if ("toString".equals(method.getName())) return "SoakerFakePlayer";
                    return defaultValue(method.getReturnType());
                });
        final Target target = new Target(world);
        final Location hitPoint = new Location(world, 2.0, 1.0, 0.0);
        final List<PelletTrace> traces = List.of(new PelletTrace(
                new RayTraceResult(new Vector(1.0, 0.0, 0.0), target.entity), null, -1.0, hitPoint));
        final Map<UUID, TrackedZombie> tracked = Map.of(target.id, new TrackedZombie(target.entity, ZombieKind.SPACE_GRUNT));
        final List<Double> damageAmounts = new ArrayList<>();
        final List<Double> feedbackGold = new ArrayList<>();

        final WeaponContext ctx = (WeaponContext) Proxy.newProxyInstance(WeaponContext.class.getClassLoader(),
                new Class<?>[]{WeaponContext.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "equals": return proxy == args[0];
                        case "hashCode": return System.identityHashCode(proxy);
                        case "toString": return "SoakerFakeContext";
                        case "gameplayOptions": return GameplayOptions.OFFICIAL;
                        case "zombies": return tracked;
                        case "tracePellet": return traces.get(0);
                        case "instaKillActiveFor": return false;
                        case "awardHitGold": return args[2];
                        case "damageZombieFromSession": {
                            final double amount = (Double) args[2];
                            damageAmounts.add(amount);
                            target.health -= amount;
                            return null;
                        }
                        case "goldFeedback": {
                            feedbackGold.add(((Number) args[1]).doubleValue());
                            return null;
                        }
                        default: return defaultValue(method.getReturnType());
                    }
                });
        final Location eye = new Location(world, 0.0, 1.0, 0.0);
        final Vector aim = new Vector(1.0, 0.0, 0.0);
        new HitscanBehavior().fire(ctx, player, null, WeaponType.ZOMBIE_SOAKER,
                eye, aim, new Location(world, 0.75, 1.0, 0.0), 1000L, 1);
        target.profileId = null;
        new HitscanBehavior().fire(ctx, player, null, WeaponType.ZOMBIE_SOAKER,
                eye, aim, new Location(world, 0.75, 1.0, 0.0), 2000L, 1);
        target.profileId = "de_fire_zombie";
        new HitscanBehavior().fire(ctx, player, null, WeaponType.ZOMBIE_SOAKER_ULTIMATE,
                eye, aim, new Location(world, 0.75, 1.0, 0.0), 3000L, 1);

        eq(3, damageAmounts.size(), "three shot settlements");
        close(15.0, damageAmounts.get(0), "base Soaker vs DE Fire Zombie = 5 x 3");
        close(5.0, damageAmounts.get(1), "same slot without a fire profile = base 5 only");
        close(32.0, damageAmounts.get(2), "Ultimate Soaker vs fire = 8 x 4");
        eq(3, feedbackGold.size(), "one gold line per shot");
        close(5.0, feedbackGold.get(0), "fire bonus does not multiply hit gold (5)");
        close(5.0, feedbackGold.get(1), "non-fire hit gold stays 5");
        close(5.0, feedbackGold.get(2), "ultimate hit gold stays 5");
    }
}
