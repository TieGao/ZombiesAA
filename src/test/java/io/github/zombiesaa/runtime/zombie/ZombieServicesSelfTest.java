package io.github.zombiesaa.runtime.zombie;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.map.MapKind;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.core.map.ZombieStatOverride;
import io.github.zombiesaa.core.map.rules.AlienArcadiumRules;
import io.github.zombiesaa.core.map.rules.Standard30MapRules;
import io.github.zombiesaa.zombie.ZombieManager;
import io.github.zombiesaa.zombie.ZombieAppearance;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Pure-JDK tests for the R4-03e final chain cut: {@code GameManager} now
 * derives from {@code RuntimeSupport} directly (depth 1, no inherited >
 * 1 violation), and {@code ZombieManager} left the inheritance chain as a
 * static-only shim. The remaining instance glue of the old monster-layer
 * superclass (ten operations references, shared round/spawn state and tasks,
 * nested operations interfaces, one-time installers and old-name delegators)
 * is merged into {@code GameManager}; the ten focused services in
 * {@code runtime.zombie} keep the only subsystem state and take the live
 * {@code GameManager} as host. No server is started.
 */
public final class ZombieServicesSelfTest {

    private static int passed = 0;

    private static final String GM = "io.github.zombiesaa.runtime.GameManager";
    private static final String ZM = "io.github.zombiesaa.zombie.ZombieManager";
    private static final String GRB = "io.github.zombiesaa.runtime.RuntimeSupport";
    private static final String ZP = "io.github.zombiesaa.runtime.zombie.";

    /** All ten focused services and the GameManager-nested operations interface each one implements. */
    private static final String[][] SERVICES = {
            {"ZombieUfoService", "UfoOperations"},
            {"ZombieBossService", "BossOperations"},
            {"ZombieRangedService", "RangedOperations"},
            {"ZombieCubeService", "CubeOperations"},
            {"ZombieSpawnService", "SpawnOperations"},
            {"ZombieLifecycleService", "LifecycleOperations"},
            {"ZombieAiService", "AiOperations"},
            {"ZombieCarrierService", "CarrierOperations"},
            {"ZombieCleanupService", "CleanupOperations"},
            {"ZombieFxService", "FxOperations"},
    };

    private ZombieServicesSelfTest() {
    }

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static Class<?> load(final String fqn) {
        try {
            return Class.forName(fqn, false, ZombieServicesSelfTest.class.getClassLoader());
        } catch (final ClassNotFoundException ex) {
            throw new AssertionError("FAIL: missing class " + fqn);
        }
    }

    private static String readSource(final Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot read source " + path.toAbsolutePath() + " (" + ex.getMessage() + ")");
        }
    }

    private static int countOccurrences(final String haystack, final String needle) {
        int count = 0;
        int from = 0;
        while (true) {
            final int at = haystack.indexOf(needle, from);
            if (at < 0) {
                return count;
            }
            count++;
            from = at + needle.length();
        }
    }

    private static Path sourceRoot() {
        final Path root = Path.of("plugin", "src", "main", "java", "io", "github", "zombiesaa");
        check(Files.isDirectory(root), "production source root resolves from the project root: " + root.toAbsolutePath());
        return root;
    }

    private static Set<String> instanceFieldNames(final Class<?> type) {
        final Set<String> names = new LinkedHashSet<>();
        for (final Field field : type.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                names.add(field.getName());
            }
        }
        return names;
    }

    private static Set<String> staticFieldNames(final Class<?> type) {
        final Set<String> names = new LinkedHashSet<>();
        for (final Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                names.add(field.getName());
            }
        }
        return names;
    }

    private static Field declaredField(final Class<?> type, final String name) {
        try {
            return type.getDeclaredField(name);
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: missing field " + type.getName() + "." + name);
        }
    }

    private static Class<?> fieldType(final Class<?> type, final String name) {
        return declaredField(type, name).getType();
    }

    private static boolean hasDeclaredField(final Class<?> type, final String name) {
        try {
            type.getDeclaredField(name);
            return true;
        } catch (final NoSuchFieldException ex) {
            return false;
        }
    }

    private static boolean hasDeclaredMethodNamed(final Class<?> type, final String name) {
        for (final Method m : type.getDeclaredMethods()) {
            if (m.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static Method declared(final Class<?> type, final String name, final Class<?>... params) {
        try {
            return type.getDeclaredMethod(name, params);
        } catch (final NoSuchMethodException ex) {
            throw new AssertionError("FAIL: missing method " + type.getName() + "." + name + " (" + ex + ")");
        }
    }

    private static Class<?> typeFor(final String name) {
        return switch (name) {
            case "int" -> int.class;
            case "long" -> long.class;
            case "double" -> double.class;
            case "float" -> float.class;
            case "boolean" -> boolean.class;
            case "void" -> void.class;
            default -> load(name);
        };
    }

    private static Set<String> methodNames(final Class<?> type) {
        final Set<String> names = new LinkedHashSet<>();
        for (final Method m : type.getDeclaredMethods()) {
            names.add(m.getName());
        }
        return names;
    }

    private static Set<String> publicMethodNames(final Class<?> type) {
        final Set<String> names = new LinkedHashSet<>();
        for (final Method m : type.getDeclaredMethods()) {
            if (Modifier.isPublic(m.getModifiers()) && !m.isSynthetic()) {
                names.add(m.getName());
            }
        }
        return names;
    }

    private static Class<?> opsOf(final String opsName) {
        return load(ZP + "ZombieOperations$" + opsName);
    }

    // ------------------------------------------------- 1. chain / static shim / nested ports

    private static void testChainAndShim() {
        final Class<?> gm = load(GM);
        final Class<?> zm = load(ZM);
        final Class<?> base = load(GRB);

        // R4-07: GameManager -> Object; RuntimeSupport is composed, not inherited. Depth 0.
        check(Modifier.isFinal(gm.getModifiers()), "GameManager is final");
        eq(Object.class, gm.getSuperclass(), "GameManager extends Object (R4-07: inheritance chain removed)");
        check(!zm.isAssignableFrom(gm), "GameManager is no longer a ZombieManager");
        check(!base.isAssignableFrom(zm), "ZombieManager is no longer a RuntimeSupport subclass");
        check(Modifier.isFinal(base.getModifiers()), "RuntimeSupport is a final plain composition class");
        eq(Object.class, base.getSuperclass(), "RuntimeSupport remains the chain root above Object");
        final List<String> chain = new ArrayList<>();
        for (Class<?> c = gm; c != null; c = c.getSuperclass()) {
            chain.add(c.getName());
        }
        eq(Arrays.asList(GM, "java.lang.Object"), chain,
                "GameManager -> Object (RuntimeSupport is composed; ZombieManager is out of the chain)");
        eq(0, chain.size() - 2, "GameManager inheritance depth is 0 (was 2; arch inheritance_depth -> 0)");
        check(!chain.contains(ZM), "ZombieManager is not in the GameManager inheritance chain");

        // ZombieManager is a static-only utility shim: no base class, no state, no instance API.
        check(Modifier.isFinal(zm.getModifiers()), "ZombieManager shim is final");
        eq(Object.class, zm.getSuperclass(), "ZombieManager extends Object (out of the runtime chain)");
        check(!Modifier.isAbstract(zm.getModifiers()), "ZombieManager is a concrete static-only shim (not abstract)");
        eq(1, zm.getDeclaredConstructors().length, "ZombieManager has exactly one constructor");
        final Constructor<?> zmCtor = zm.getDeclaredConstructors()[0];
        check(Modifier.isPrivate(zmCtor.getModifiers()), "ZombieManager constructor is private (utility shim)");
        eq(0, instanceFieldNames(zm).size(), "ZombieManager declares no instance fields (all state merged into GameManager/services)");
        eq(new LinkedHashSet<>(Arrays.asList("HEAVY_CHASE_RANGE", "IRON_GOLEM_FOLLOW_RANGE",
                        "BLAZE_WINDOW_EXIT_SEARCH_RADIUS", "UFO_FROM_ROUND", "UFO_DROP_TAG")),
                staticFieldNames(zm), "ZombieManager keeps exactly the 5 static constants used by callers/tests");
        for (final Field f : zm.getDeclaredFields()) {
            check(Modifier.isStatic(f.getModifiers()) && Modifier.isFinal(f.getModifiers()),
                    "ZombieManager static field is final: " + f.getName());
        }
        eq(0, zm.getDeclaredClasses().length, "ZombieManager declares no nested interfaces/records any more");
        int zmStaticMethods = 0;
        int zmInstanceMethods = 0;
        for (final Method m : zm.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) {
                zmStaticMethods++;
            } else {
                zmInstanceMethods++;
            }
        }
        eq(6, zmStaticMethods, "ZombieManager declares exactly 6 static helper methods");
        eq(0, zmInstanceMethods, "ZombieManager has no instance API (delegators/accessors moved to GameManager)");
        eq(new LinkedHashSet<>(Arrays.asList("megaSpawnMessage", "megaSpawnColor", "isGiantKind",
                        "isStreetSpawnKind", "isCubeKind", "isLargeCube")),
                methodNames(zm), "ZombieManager static helper set");

        // Public static API used by RuntimeSelfTest keeps exact visibility + signatures.
        final Method megaMsg = declared(zm, "megaSpawnMessage", ZombieKind.class, String.class);
        final Method megaColor = declared(zm, "megaSpawnColor", ZombieKind.class);
        check(Modifier.isPublic(megaMsg.getModifiers()) && Modifier.isStatic(megaMsg.getModifiers()),
                "RuntimeSelfTest API ZombieManager.megaSpawnMessage stays public static");
        check(Modifier.isPublic(megaColor.getModifiers()) && Modifier.isStatic(megaColor.getModifiers()),
                "RuntimeSelfTest API ZombieManager.megaSpawnColor stays public static");
        try {
            eq("The Mega Blob has spawned!", megaMsg.invoke(null, ZombieKind.MEGA_BLOB, "en"), "megaSpawnMessage EN Mega Blob");
            eq("The Mega Magma has spawned!", megaMsg.invoke(null, ZombieKind.MEGA_MAGMA, "en"), "megaSpawnMessage EN Mega Magma");
            eq("超级史莱姆已生成！", megaMsg.invoke(null, ZombieKind.MEGA_BLOB, "zh"), "megaSpawnMessage ZH Mega Blob");
            eq(null, megaMsg.invoke(null, ZombieKind.BLOB, "en"), "megaSpawnMessage null for ordinary blobs");
            eq(net.kyori.adventure.text.format.NamedTextColor.GOLD, megaColor.invoke(null, ZombieKind.MEGA_BLOB),
                    "megaSpawnColor GOLD for Mega Blob");
            eq(net.kyori.adventure.text.format.NamedTextColor.RED, megaColor.invoke(null, ZombieKind.MEGA_MAGMA),
                    "megaSpawnColor RED for Mega Magma");
            eq(null, megaColor.invoke(null, ZombieKind.BLOB), "megaSpawnColor null for ordinary blobs");
            eq(null, megaMsg.invoke(null, (Object) null, "en"), "megaSpawnMessage null-safe on null kind");
            eq(null, megaColor.invoke(null, (Object) null), "megaSpawnColor null-safe on null kind");
        } catch (final ReflectiveOperationException ex) {
            throw new AssertionError("FAIL: static mega-spawn API threw " + ex);
        }
        final Field dropTag = declaredField(zm, "UFO_DROP_TAG");
        check(Modifier.isPublic(dropTag.getModifiers()) && Modifier.isStatic(dropTag.getModifiers())
                && Modifier.isFinal(dropTag.getModifiers()) && dropTag.getType() == String.class,
                "ZombieManager.UFO_DROP_TAG stays public static final String");
        final Field fromRound = declaredField(zm, "UFO_FROM_ROUND");
        fromRound.setAccessible(true);
        check(Modifier.isProtected(fromRound.getModifiers()) && Modifier.isStatic(fromRound.getModifiers())
                && Modifier.isFinal(fromRound.getModifiers()) && fromRound.getType() == int.class,
                "ZombieManager.UFO_FROM_ROUND stays protected static final int");
        try {
            eq("ufo_drop", dropTag.get(null), "UFO_DROP_TAG value unchanged");
            eq(10, fromRound.get(null), "UFO_FROM_ROUND value unchanged (UfoDropRules.FROM_ROUND = 10)");
        } catch (final IllegalAccessException ex) {
            throw new AssertionError("FAIL: cannot read ZombieManager constants (" + ex + ")");
        }
        // Static helper delegation still resolves against the same pure rules.
        check(ZombieManager.isGiantKind(ZombieKind.GIANT) && ZombieManager.isGiantKind(ZombieKind.RAINBOW_GIANT)
                        && !ZombieManager.isGiantKind(ZombieKind.IRON_GOLEM),
                "ZombieManager.isGiantKind behaviour unchanged");
        check(ZombieManager.isStreetSpawnKind(ZombieKind.IRON_GOLEM) && ZombieManager.isStreetSpawnKind(ZombieKind.MEGA_BLOB)
                        && !ZombieManager.isStreetSpawnKind(ZombieKind.ALIEN),
                "ZombieManager.isStreetSpawnKind behaviour unchanged");
        check(ZombieManager.isCubeKind(ZombieKind.BLOB) && !ZombieManager.isCubeKind(ZombieKind.GIANT)
                        && ZombieManager.isLargeCube(ZombieKind.MEGA_MAGMA) && !ZombieManager.isLargeCube(ZombieKind.BLOB),
                "ZombieManager cube kind helpers behaviour unchanged");

        // P5: the operation ports + WaveContext record now live in runtime.zombie.ZombieOperations.
        final Class<?> opsHolder = load(ZP + "ZombieOperations");
        check(Modifier.isFinal(opsHolder.getModifiers()), "ZombieOperations is a final utility holder");
        eq(0, gm.getDeclaredClasses().length, "GameManager declares no nested operation ports after P5");
        final int interfaces = opsHolder.getDeclaredClasses().length;
        final Set<String> ifaceNames = new LinkedHashSet<>();
        for (final Class<?> nested : opsHolder.getDeclaredClasses()) {
            if (nested.isInterface()) {
                check(Modifier.isPublic(nested.getModifiers()),
                        "ZombieOperations nested operations interface is public: " + nested.getSimpleName());
                ifaceNames.add(nested.getSimpleName());
            }
        }
        eq(new LinkedHashSet<>(Arrays.asList("UfoOperations", "BossOperations", "RangedOperations",
                        "CubeOperations", "SpawnOperations", "LifecycleOperations", "AiOperations",
                        "CarrierOperations", "CleanupOperations", "FxOperations")),
                ifaceNames, "ZombieOperations declares exactly the 10 former ZombieManager operations interfaces");
        eq(11, interfaces, "ZombieOperations declares 10 nested ops interfaces + WaveContext");
        final Class<?> waveContext = load(ZP + "ZombieOperations$WaveContext");
        check(waveContext.isRecord(), "ZombieOperations.WaveContext is a nested record");
        eq(new LinkedHashSet<>(Arrays.asList("waveIndex", "waveAtSeconds")),
                new LinkedHashSet<>(Arrays.stream(waveContext.getRecordComponents()).map(RecordComponent::getName).toList()),
                "ZombieOperations.WaveContext components unchanged");
        eq(Arrays.asList(int.class, int.class),
                Arrays.stream(waveContext.getRecordComponents()).map(RecordComponent::getType).toList(),
                "ZombieOperations.WaveContext component types unchanged");
    }

    // ------------------------------------------------- 2. service shapes / exact ports / public API

    private static void testServiceShapesAndInterfaces() {
        final Class<?> gm = load(GM);
        final Class<?> zm = load(ZM);
        final Class<?> base = load(GRB);

        for (int i = 0; i < SERVICES.length; i++) {
            final Class<?> svc = load(ZP + SERVICES[i][0]);
            final Class<?> ops = opsOf(SERVICES[i][1]);
            final String sname = svc.getSimpleName();

            check(Modifier.isFinal(svc.getModifiers()), sname + " is final");
            eq(Object.class, svc.getSuperclass(), sname + " extends Object (focused service, not a base class)");
            check(!base.isAssignableFrom(svc), sname + " is not a RuntimeSupport subclass");
            check(!zm.isAssignableFrom(svc), sname + " is not a ZombieManager subclass");
            check(!org.bukkit.event.Listener.class.isAssignableFrom(svc), sname + " is not a Bukkit listener");
            eq(1, svc.getDeclaredConstructors().length, sname + " has exactly one constructor");
            final Constructor<?> ctor = svc.getDeclaredConstructors()[0];
            check(Modifier.isPublic(ctor.getModifiers()), sname + " constructor is public");
            eq(gm, ctor.getParameterTypes()[0], sname + " constructor takes the live GameManager host");
            eq(gm, fieldType(svc, "host"), sname + ".host type is GameManager (the one live host)");
            final Field hostField = declaredField(svc, "host");
            check(Modifier.isPrivate(hostField.getModifiers()) && Modifier.isFinal(hostField.getModifiers()),
                    sname + ".host is private final");

            check(ops.isInterface() && Modifier.isPublic(ops.getModifiers()),
                    "ZombieOperations." + SERVICES[i][1] + " is a public nested interface");
            eq(load(ZP + "ZombieOperations"), ops.getDeclaringClass(),
                    "ZombieOperations." + SERVICES[i][1] + " is declared on ZombieOperations");
            check(ops.isAssignableFrom(svc), sname + " implements ZombieOperations." + SERVICES[i][1]);
            check(!load("io.github.zombiesaa.runtime.weapon.WeaponHost").isAssignableFrom(svc)
                            && !load("io.github.zombiesaa.runtime.map.MapHost").isAssignableFrom(svc)
                            && !load("io.github.zombiesaa.runtime.hud.HudHost").isAssignableFrom(svc)
                            && !load("io.github.zombiesaa.runtime.admin.AdminDebugHost").isAssignableFrom(svc),
                    sname + " implements none of the weapon/map/hud/admin host ports");

            // Every port method is implemented with the exact signature + is also forwarded
            // by a public instance method on GameManager (old call sites keep old names).
            for (final Method port : ops.getDeclaredMethods()) {
                final Method impl = declared(svc, port.getName(), port.getParameterTypes());
                eq(port.getReturnType(), impl.getReturnType(), sname + "." + port.getName() + " return type");
                check(Modifier.isPublic(impl.getModifiers()), sname + "." + port.getName() + " is public");
                final Method gmDelegate = declared(gm, port.getName(), port.getParameterTypes());
                eq(port.getReturnType(), gmDelegate.getReturnType(),
                        "GameManager." + port.getName() + " delegator return type matches " + SERVICES[i][1]);
                check(Modifier.isPublic(gmDelegate.getModifiers()) && !Modifier.isStatic(gmDelegate.getModifiers()),
                        "GameManager." + port.getName() + " is a public instance delegator (old call sites unchanged)");
            }
        }

        // Exact operations counts + names (unchanged from the pre-cut interfaces).
        final Class<?> ufoOps = opsOf("UfoOperations");
        final Class<?> bossOps = opsOf("BossOperations");
        final Class<?> rangedOps = opsOf("RangedOperations");
        final Class<?> cubeOps = opsOf("CubeOperations");
        final Class<?> spawnOps = opsOf("SpawnOperations");
        final Class<?> lifeOps = opsOf("LifecycleOperations");
        final Class<?> aiOps = opsOf("AiOperations");
        final Class<?> carrierOps = opsOf("CarrierOperations");
        final Class<?> cleanupOps = opsOf("CleanupOperations");
        final Class<?> fxOps = opsOf("FxOperations");

        eq(8, ufoOps.getDeclaredMethods().length, "UfoOperations declares exactly 8 operations");
        eq(new LinkedHashSet<>(Arrays.asList("spawnUfoDropZombie", "clearUfoRoundState", "setupUfoVisualsForRound",
                        "startUfoOpeningAnimation", "tickUfoDropStates", "isUfoDropEntity", "clearUfoDropState",
                        "tickUfoVisuals")), methodNames(ufoOps), "UfoOperations operation names");
        eq(5, bossOps.getDeclaredMethods().length, "BossOperations declares exactly 5 operations");
        eq(new LinkedHashSet<>(Arrays.asList("resetWorldEnderState", "worldEnderSpawnLocation",
                        "onWorldEnderSpawned", "tickWorldEnderWarning", "onWorldEnderSlain")),
                methodNames(bossOps), "BossOperations operation names");
        eq(20, rangedOps.getDeclaredMethods().length, "RangedOperations declares exactly 20 operations");
        eq(new LinkedHashSet<>(Arrays.asList("blazeGroundFireKillerNear", "cancelMobRangedAttacks",
                        "clearMobRangedState", "clearRainbowVolleyState", "damagePlayersAround",
                        "detonateBlazeFireball", "handleMobProjectileAttack", "handleMobProjectileHit",
                        "isCustomBowMob", "isInBlazeGroundFire", "isInsideBlazeGroundFire",
                        "isManagedMobProjectile", "isOutsideWindow", "maintainRangedVolley",
                        "nearestVolleyTarget", "shouldCancelVanillaBlazeProjectile", "tickSpecialMobs",
                        "scheduleFirstVolley", "clearSpecialMobNextAt")),
                methodNames(rangedOps), "RangedOperations operation names");
        eq(15, cubeOps.getDeclaredMethods().length, "CubeOperations declares exactly 15 operations");
        eq(new LinkedHashSet<>(Arrays.asList("growCube", "handleSlimeSplit", "pickCubeSpawnLocation",
                        "pickMegaCubeSpawnLocation", "spawnMoltenSplit", "spawnWormVariant", "splitCubeOnDeath",
                        "tickSlimeWalking", "cubeNextGrowAt", "cubeGrowAttempts", "megaChainCubes",
                        "fixedMagmaCubes", "slimeNextAttackAt", "chainLineageRoot", "chainLineageSpawned")),
                methodNames(cubeOps), "CubeOperations operation names");
        eq(12, spawnOps.getDeclaredMethods().length, "SpawnOperations declares exactly 12 operations");
        eq(new LinkedHashSet<>(Arrays.asList("cancelGiantWarnings", "pickStreetSpawnLocation", "scheduleGiantWarnings",
                        "spawnRound", "spawnWave", "spawnWaveZombieAt", "spawnZombie", "spawnZombieAt",
                        "nextRoundSpawnIndex", "spawningWaveIndex", "spawningWaveAtSeconds")),
                methodNames(spawnOps), "SpawnOperations operation names");
        eq(23, lifeOps.getDeclaredMethods().length, "LifecycleOperations declares exactly 23 operations");
        eq(new LinkedHashSet<>(Arrays.asList("clearZombies", "damageZombieFromSession", "detonateChargedCreeperOnPlayerHit",
                        "downPlayer", "fireLordAuraPulse", "guardianLaserPulse", "handleEntityDeath", "handleEntityExplode",
                        "handleExplosionPrime", "handleGameOverAfterState", "igniteChargedCreeper", "isBlazeFireball",
                        "isGhastFireball", "jumpToRound", "killerDisplayName", "lookGhastAtPlayer", "onRoundCleared",
                        "showRoundBanner", "startNextRound", "tickGhastVolleys")),
                methodNames(lifeOps), "LifecycleOperations operation names");
        eq(8, aiOps.getDeclaredMethods().length, "AiOperations declares exactly 8 operations");
        eq(new LinkedHashSet<>(Arrays.asList("handleCreatureSpawn", "handleEntityJump", "handleEntityMount",
                        "handleEntityTarget", "handleEntityTransform", "maintainZombies", "retargetToPlayer",
                        "tickHeavyChasers")), methodNames(aiOps), "AiOperations operation names");
        eq(8, carrierOps.getDeclaredMethods().length, "CarrierOperations declares exactly 8 operations");
        eq(new LinkedHashSet<>(Arrays.asList("attachChaglugluCarrier", "chaglugluCarrierEntity",
                        "chaglugluCarrierKey", "handleChaglugluCarrierDeath", "hasValidChaglugluCarrier",
                        "isChaglugluCarrier", "removeAllChaglugluCarriers", "removeChaglugluCarrier")),
                methodNames(carrierOps), "CarrierOperations operation names");
        eq(2, cleanupOps.getDeclaredMethods().length, "CleanupOperations declares exactly 2 operations");
        eq(new LinkedHashSet<>(Arrays.asList("abortSetup", "cleanupSession")), methodNames(cleanupOps),
                "CleanupOperations operation names");
        eq(2, fxOps.getDeclaredMethods().length, "FxOperations declares exactly 2 operations");
        eq(new LinkedHashSet<>(Arrays.asList("tickRainbowArmor", "rainbowArmorFrame")), methodNames(fxOps),
                "FxOperations operation names");

        // Public API of each service is still exactly its port (plus the FX static helper API).
        eq(new LinkedHashSet<>(Arrays.asList("spawnUfoDropZombie", "isUfoDropEntity", "clearUfoDropState",
                        "setupUfoVisualsForRound", "clearUfoRoundState", "tickUfoVisuals", "tickUfoDropStates",
                        "startUfoOpeningAnimation")), publicMethodNames(load(ZP + "ZombieUfoService")),
                "ZombieUfoService public API");
        eq(new LinkedHashSet<>(Arrays.asList("resetWorldEnderState", "worldEnderSpawnLocation",
                        "onWorldEnderSpawned", "tickWorldEnderWarning", "onWorldEnderSlain")),
                publicMethodNames(load(ZP + "ZombieBossService")), "ZombieBossService public API");
        eq(new LinkedHashSet<>(Arrays.asList("scheduleFirstVolley", "clearSpecialMobNextAt",
                        "handleMobProjectileAttack", "maintainRangedVolley", "nearestVolleyTarget",
                        "isOutsideWindow", "cancelMobRangedAttacks", "tickSpecialMobs", "isManagedMobProjectile",
                        "detonateBlazeFireball", "isInBlazeGroundFire", "handleMobProjectileHit", "isCustomBowMob",
                        "clearMobRangedState", "blazeGroundFireKillerNear", "shouldCancelVanillaBlazeProjectile",
                        "isInsideBlazeGroundFire", "damagePlayersAround", "clearRainbowVolleyState")),
                publicMethodNames(load(ZP + "ZombieRangedService")), "ZombieRangedService public API");
        eq(new LinkedHashSet<>(Arrays.asList("cubeNextGrowAt", "cubeGrowAttempts", "megaChainCubes",
                        "fixedMagmaCubes", "slimeNextAttackAt", "chainLineageRoot", "chainLineageSpawned",
                        "growCube", "handleSlimeSplit", "pickCubeSpawnLocation", "pickMegaCubeSpawnLocation",
                        "spawnMoltenSplit", "spawnWormVariant", "splitCubeOnDeath", "tickSlimeWalking")),
                publicMethodNames(load(ZP + "ZombieCubeService")), "ZombieCubeService public API");
        eq(new LinkedHashSet<>(Arrays.asList("nextRoundSpawnIndex", "spawningWaveIndex", "spawningWaveAtSeconds",
                        "spawnWaveZombieAt", "pickStreetSpawnLocation", "cancelGiantWarnings", "spawnWave",
                        "spawnZombieAt", "spawnZombie", "spawnRound", "scheduleGiantWarnings")),
                publicMethodNames(load(ZP + "ZombieSpawnService")), "ZombieSpawnService public API");
        eq(new LinkedHashSet<>(Arrays.asList("clearZombies", "damageZombieFromSession", "detonateChargedCreeperOnPlayerHit",
                        "downPlayer", "fireLordAuraPulse", "guardianLaserPulse", "handleEntityDeath", "handleEntityExplode",
                        "handleExplosionPrime", "handleGameOverAfterState", "igniteChargedCreeper", "isBlazeFireball",
                        "isGhastFireball", "jumpToRound", "killerDisplayName", "lookGhastAtPlayer", "handleDeadEndPlayerHit", "onRoundCleared",
                        "showRoundBanner", "startNextRound", "tickGhastVolleys")),
                publicMethodNames(load(ZP + "ZombieLifecycleService")), "ZombieLifecycleService public API");
        eq(new LinkedHashSet<>(Arrays.asList("handleCreatureSpawn", "handleEntityJump", "handleEntityMount",
                        "handleEntityTarget", "handleEntityTransform", "maintainZombies", "retargetToPlayer",
                        "tickHeavyChasers")), publicMethodNames(load(ZP + "ZombieAiService")), "ZombieAiService public API");
        eq(new LinkedHashSet<>(Arrays.asList("attachChaglugluCarrier", "chaglugluCarrierEntity", "chaglugluCarrierKey",
                        "handleChaglugluCarrierDeath", "hasValidChaglugluCarrier", "isChaglugluCarrier",
                        "removeAllChaglugluCarriers", "removeChaglugluCarrier")),
                publicMethodNames(load(ZP + "ZombieCarrierService")), "ZombieCarrierService public API");
        eq(new LinkedHashSet<>(Arrays.asList("abortSetup", "cleanupSession")),
                publicMethodNames(load(ZP + "ZombieCleanupService")), "ZombieCleanupService public API");
        eq(new LinkedHashSet<>(Arrays.asList("hideFloatingNameTag", "muteEquipSound", "muteRainbowArmorEquipSounds",
                        "rainbowArmorFrame", "releaseFloatingNameTag", "spreadDirection", "tickRainbowArmor")),
                publicMethodNames(load(ZP + "ZombieFxService")), "ZombieFxService public API");
    }

    // ------------------------------------------------- 3. state ownership

    private static void testStateOwnership() {
        final Class<?> gm = load(GM);
        final Class<?> zm = load(ZM);
        final Class<?> lifecycle = load("io.github.zombiesaa.runtime.lifecycle.GameLifecycleService");
        final Class<?> lifecycleRound = load("io.github.zombiesaa.runtime.lifecycle.GameRoundService");
        final Class<?> lifecycleJoin = load("io.github.zombiesaa.runtime.lifecycle.GameJoinService");
        final Class<?> ufo = load(ZP + "ZombieUfoService");
        final Class<?> boss = load(ZP + "ZombieBossService");
        final Class<?> ranged = load(ZP + "ZombieRangedService");
        final Class<?> cube = load(ZP + "ZombieCubeService");
        final Class<?> spawn = load(ZP + "ZombieSpawnService");
        final Class<?> life = load(ZP + "ZombieLifecycleService");
        final Class<?> ai = load(ZP + "ZombieAiService");
        final Class<?> carrier = load(ZP + "ZombieCarrierService");
        final Class<?> cleanup = load(ZP + "ZombieCleanupService");
        final Class<?> fx = load(ZP + "ZombieFxService");
        final Class<?>[] services = {ufo, boss, ranged, cube, spawn, life, ai, carrier, cleanup, fx};

        // The focused services keep the only subsystem state (names/types unchanged from R4-03a..d).
        eq(new LinkedHashSet<>(Arrays.asList("host", "ufoFallMultiplierOriginal", "ufoVisualBlocks",
                        "ufoActivePanes", "ufoOpeningBlocks", "ufoOpeningTask", "ufoOpeningElapsedTicks",
                        "ufoOpeningFrame", "ufoOpeningRound", "ufoOpeningSequence", "ufoDropKey")),
                instanceFieldNames(ufo), "ZombieUfoService owns host + exactly the 10 moved UFO state fields");
        eq(new LinkedHashSet<>(Arrays.asList("UFO_DROP_Y", "UFO_LAND_X_MIN", "UFO_LAND_X_MAX", "UFO_LAND_Z_MIN",
                        "UFO_LAND_Z_MAX", "UFO_LAND_FLOOR_Y", "UFO_SLOW_FALL_TICKS")),
                staticFieldNames(ufo), "ZombieUfoService keeps exactly the 7 private UFO layout constants");
        eq(new LinkedHashSet<>(Arrays.asList("host", "worldEnderId", "worldEnderDeadlineAt", "worldEnderWipeTask")),
                instanceFieldNames(boss), "ZombieBossService owns host + worldEnderId/worldEnderDeadlineAt/worldEnderWipeTask");
        eq(0, staticFieldNames(boss).size(), "ZombieBossService has no static fields");
        eq(new LinkedHashSet<>(Arrays.asList("host", "specialMobNextAt", "eyeHunterSeeTicks", "eyeHunterNextShotAt",
                        "clownBallHolograms", "clownBallExplodeAt", "clownWindupEnds", "clownNextThrowAt",
                        "blazeGroundFires", "blazeVolleys", "mobArrowKey", "eyeHunterSpeedLockKey", "clownBallKey",
                        "rainbowVolleyNextAt", "rainbowVolleyInFlight", "rainbowVolleyTokens", "rainbowVolleyTasks",
                        "rainbowVolleySequence")),
                instanceFieldNames(ranged), "ZombieRangedService owns host + exactly the moved ranged state");
        eq(new LinkedHashSet<>(Arrays.asList("CHARGED_CREEPER_TRIGGER_DISTANCE", "RAINBOW_VOLLEY_SPEC")),
                staticFieldNames(ranged), "ZombieRangedService static fields unchanged");
        eq(new LinkedHashSet<>(Arrays.asList("host", "cubeNextGrowAt", "cubeGrowAttempts", "megaChainCubes",
                        "fixedMagmaCubes", "slimeNextAttackAt", "chainLineageRoot", "chainLineageSpawned")),
                instanceFieldNames(cube), "ZombieCubeService owns host + exactly the 7 moved cube collections");
        eq(new LinkedHashSet<>(Arrays.asList("MEGA_CUBE_SPAWN_X", "MEGA_CUBE_SPAWN_Y", "MEGA_CUBE_SPAWN_Z",
                        "SLIME_ATTACK_RANGE", "SLIME_ATTACK_COOLDOWN_MILLIS", "SPLIT_CHILD_SEARCH_RADII")),
                staticFieldNames(cube), "ZombieCubeService static fields unchanged");
        eq(new LinkedHashSet<>(Arrays.asList("host", "roundSpawnIndex", "spawningWaveIndex",
                        "spawningWaveAtSeconds", "giantWarningTasks")),
                instanceFieldNames(spawn), "ZombieSpawnService owns host + spawn counters + giant warning tasks");
        eq(0, staticFieldNames(spawn).size(), "ZombieSpawnService has no static fields");
        eq(new LinkedHashSet<>(Arrays.asList("host", "deadEndMobs", "deathKillerNames", "ghastVolleys", "ghastFireballKey")),
                instanceFieldNames(life), "ZombieLifecycleService owns host + deadEndMobs + death killer names + Ghast volley state/key");
        eq(new LinkedHashSet<>(Arrays.asList("GHAST_LOOK_MAX_YAW_STEP_DEGREES", "CHARGED_CREEPER_FUSE_TICKS",
                        "CHARGED_CREEPER_REPEL_STRENGTH")), staticFieldNames(life),
                "ZombieLifecycleService static fields unchanged");
        eq(new LinkedHashSet<>(Arrays.asList("host", "pigZombieSpeedCompensationKey")),
                instanceFieldNames(ai), "ZombieAiService owns host + the pig-zombie speed PDC key");
        eq(new LinkedHashSet<>(Arrays.asList("GIANT_ATTACK_RANGE", "GIANT_ATTACK_COOLDOWN_MILLIS",
                        "GIANT_STOP_DISTANCE", "GIANT_LOS_ORIGIN_HEIGHT", "IRON_GOLEM_ATTACK_RANGE",
                        "IRON_GOLEM_ATTACK_COOLDOWN_MILLIS", "IRON_GOLEM_TARGET_MAX_Y_DELTA")),
                staticFieldNames(ai), "ZombieAiService static fields unchanged");
        eq(new LinkedHashSet<>(Arrays.asList("host", "chaglugluCarriers", "chaglugluCarrierKey")),
                instanceFieldNames(carrier), "ZombieCarrierService owns host + carrier map + PDC key");
        eq(0, staticFieldNames(carrier).size(), "ZombieCarrierService has no static fields");
        eq(new LinkedHashSet<>(Arrays.asList("host")), instanceFieldNames(cleanup),
                "ZombieCleanupService holds only the live host (stateless)");
        eq(0, staticFieldNames(cleanup).size(), "ZombieCleanupService has no static fields");
        eq(new LinkedHashSet<>(Arrays.asList("host", "rainbowArmorFrame")), instanceFieldNames(fx),
                "ZombieFxService owns host + the rainbow armour frame counter");
        eq(0, staticFieldNames(fx).size(), "ZombieFxService has no static fields");

        // All subsystem fields are private; all static fields final; host = GameManager on every service.
        for (final Class<?> type : services) {
            for (final Field field : type.getDeclaredFields()) {
                check(Modifier.isPrivate(field.getModifiers()), type.getSimpleName() + " field is private: " + field.getName());
                if (Modifier.isStatic(field.getModifiers())) {
                    check(Modifier.isFinal(field.getModifiers()), type.getSimpleName() + " static field is final: " + field.getName());
                }
            }
            eq(gm, fieldType(type, "host"), type.getSimpleName() + ".host is GameManager");
        }
        eq(java.util.UUID.class, fieldType(boss, "worldEnderId"), "worldEnderId type is UUID");
        eq(long.class, fieldType(boss, "worldEnderDeadlineAt"), "worldEnderDeadlineAt type is long");
        eq(org.bukkit.scheduler.BukkitTask.class, fieldType(boss, "worldEnderWipeTask"), "worldEnderWipeTask type is BukkitTask");
        eq(org.bukkit.NamespacedKey.class, fieldType(ufo, "ufoDropKey"), "ufoDropKey type is NamespacedKey");
        eq(int.class, fieldType(fx, "rainbowArmorFrame"), "rainbowArmorFrame type is int");
        eq(org.bukkit.NamespacedKey.class, fieldType(ai, "pigZombieSpeedCompensationKey"),
                "pigZombieSpeedCompensationKey type is NamespacedKey");
        check(load(ZP + "ZombieLifecycleService$GhastVolleyState") != null,
                "GhastVolleyState nested state type stays with the Ghast volley state");
        eq(0, instanceFieldNames(zm).size(), "ZombieManager no longer owns any instance state");

        // Shared round/spawn glue that was on ZombieManager now lives ONCE on GameManager.
        eq(int.class, fieldType(gm, "waveGeneration"), "GameManager.waveGeneration type is int");
        eq(java.util.Map.class, fieldType(gm, "spawnWaveContext"), "GameManager.spawnWaveContext type is Map");
        eq(java.util.Map.class, fieldType(gm, "pigZombieBaseSpeed"), "GameManager.pigZombieBaseSpeed type is Map");
        eq(java.util.Map.class, fieldType(gm, "giantNextAttackAt"), "GameManager.giantNextAttackAt type is Map");
        eq(java.util.Map.class, fieldType(gm, "blazeBurnAttributedUntil"), "GameManager.blazeBurnAttributedUntil type is Map");
        eq(org.bukkit.NamespacedKey.class, fieldType(gm, "blazeFireballKey"), "GameManager.blazeFireballKey type is NamespacedKey");
        eq(org.bukkit.scheduler.BukkitTask.class, fieldType(lifecycleRound, "ghastVolleyTask"), "GameRoundService.ghastVolleyTask type is BukkitTask");
        eq(org.bukkit.scheduler.BukkitTask.class, fieldType(lifecycleRound, "heavyChaserTask"), "GameRoundService.heavyChaserTask type is BukkitTask");
        check(Modifier.isFinal(declaredField(gm, "blazeFireballKey").getModifiers()),
                "GameManager.blazeFireballKey is final (set once in the constructor)");
        check(Modifier.isFinal(declaredField(gm, "spawnWaveContext").getModifiers())
                        && Modifier.isFinal(declaredField(gm, "pigZombieBaseSpeed").getModifiers())
                        && Modifier.isFinal(declaredField(gm, "giantNextAttackAt").getModifiers())
                        && Modifier.isFinal(declaredField(gm, "blazeBurnAttributedUntil").getModifiers()),
                "GameManager shared glue maps are final live containers");

        // The ten ops references are installed after super(), not final, on GameManager (not on ZombieManager).
        final String[][] opsFields = {
                {"ufoOperations", "UfoOperations"}, {"bossOperations", "BossOperations"},
                {"rangedOperations", "RangedOperations"}, {"cubeOperations", "CubeOperations"},
                {"spawnOperations", "SpawnOperations"}, {"lifecycleOperations", "LifecycleOperations"},
                {"aiOperations", "AiOperations"}, {"carrierOperations", "CarrierOperations"},
                {"cleanupOperations", "CleanupOperations"}, {"fxOperations", "FxOperations"}};
        for (final String[] entry : opsFields) {
            eq(opsOf(entry[1]), fieldType(gm, entry[0]), "GameManager." + entry[0] + " type is nested " + entry[1]);
            check(!Modifier.isFinal(declaredField(gm, entry[0]).getModifiers()),
                    "GameManager." + entry[0] + " is installed after super(), not final");
            check(!hasDeclaredField(zm, entry[0]), "ZombieManager no longer declares ops reference " + entry[0]);
        }
        // GameManager must not copy per-service state (ownership stays with the focused services).
        for (final String moved : new String[]{"ufoFallMultiplierOriginal", "ufoVisualBlocks", "ufoOpeningTask",
                "worldEnderId", "worldEnderDeadlineAt", "worldEnderWipeTask", "rainbowArmorFrame",
                "chaglugluCarriers", "pigZombieSpeedCompensationKey", "cubeNextGrowAt", "megaChainCubes",
                "ghastVolleys", "ghastFireballKey", "deathKillerNames", "specialMobNextAt", "roundSpawnIndex",
                "spawningWaveIndex", "giantWarningTasks", "eyeHunterNextShotAt", "rainbowVolleyTasks"}) {
            check(!hasDeclaredField(gm, moved), "GameManager does not copy service-owned state " + moved);
        }
        check(!hasDeclaredField(ranged, "ghastVolleys") && !hasDeclaredField(cube, "ghastVolleys")
                        && !hasDeclaredField(spawn, "deathKillerNames") && !hasDeclaredField(life, "roundSpawnIndex"),
                "spawn/lifecycle/ranged/cube state is not duplicated across services");
    }

    // ------------------------------------------------- 4. host wiring / installers / source shape

    private static void testHostWiringAndSource() {
        final Class<?> gm = load(GM);
        final Class<?> zm = load(ZM);

        // Host callbacks/accessors the services reach through `host.` are public on GameManager.
        final Object[][] hostMethods = {
                {"recordedChanges", "java.util.Set"},
                {"setSessionBlock", "void", "org.bukkit.block.Block", "org.bukkit.block.data.BlockData"},
                {"restoreSessionBlocks", "void", "java.util.Set"},
                {"updateHud", "void"},
                {"onlineParticipants", "java.util.List"},
                {"broadcastLocalized", "void", "io.github.zombiesaa.i18n.LocalizedText$LocalizedLine"},
                {"showTitleAllLocalized", "void", "io.github.zombiesaa.i18n.LocalizedText$LocalizedLine",
                        "io.github.zombiesaa.i18n.LocalizedText$LocalizedLine",
                        "net.kyori.adventure.text.format.NamedTextColor",
                        "net.kyori.adventure.text.format.NamedTextColor"},
                {"waveGeneration", "int"},
                {"nextRoundSpawnIndex", "int"},
                {"spawnZombie", "void", "io.github.zombiesaa.core.content.ZombieKind", "int"},
                {"spawnWaveZombieAt", "org.bukkit.entity.LivingEntity", "io.github.zombiesaa.core.content.ZombieKind",
                        "org.bukkit.Location"},
                {"downPlayer", "void", "org.bukkit.entity.Player", "java.lang.String"},
                {"nearestAlivePlayer", "org.bukkit.entity.Player", "org.bukkit.Location"},
                {"nearestWindowTo", "io.github.zombiesaa.runtime.RuntimeSupport$WindowRuntime",
                        "org.bukkit.Location", "double"},
                {"isInteriorSide", "boolean", "io.github.zombiesaa.runtime.RuntimeSupport$WindowRuntime",
                        "org.bukkit.Location"},
                {"playWorldSound", "void", "org.bukkit.Location", "org.bukkit.Sound", "float", "float"},
                {"chaglugluCarrierKey", "org.bukkit.NamespacedKey"},
                {"rainbowArmorFrame", "int"},
                {"blazeFireballKey", "org.bukkit.NamespacedKey"},
                {"blazeBurnAttributedUntil", "java.util.Map"},
                {"zombieKey", "org.bukkit.NamespacedKey"},
                {"megaChainCubes", "java.util.Set"},
                {"actionBarUntil", "java.util.Map"},
                {"huds", "java.util.Map"},
                {"snapshots", "java.util.Map"},
                {"sneakRepairNextAt", "java.util.Map"},
                {"blockChanges", "java.util.List"},
                {"windowRuntimes", "java.util.Map"},
                {"windowBreakIntervalMillis", "long"},
                {"roundsClockStartedAtMillis", "long"},
                {"roundStartedAtMillis", "long"},
                {"gameOverDelaySeconds", "int"},
                {"powerUpDropChance", "double"},
        };
        for (final Object[] entry : hostMethods) {
            final String name = (String) entry[0];
            final Class<?>[] params = new Class<?>[entry.length - 2];
            for (int i = 2; i < entry.length; i++) {
                params[i - 2] = typeFor((String) entry[i]);
            }
            final Method method = declared(gm, name, params);
            check(Modifier.isPublic(method.getModifiers()), "GameManager." + name + " is public");
            eq(typeFor((String) entry[1]), method.getReturnType(), "GameManager." + name + " return type");
        }
        // Legacy live-collection / task accessors used by the services and old call sites.
        for (final String wrapper : new String[]{"putSpawnWaveContext", "clearSpawnWaveContext", "pigZombieBaseSpeed",
                "giantNextAttackAt", "incrementWaveGeneration", "cancelGhastAndHeavyChaserTasks",
                "scheduleFirstVolley", "clearSpecialMobNextAt", "nextWindowBreak", "burnUntil", "zombieNavNext",
                "internalDamageVictims", "pendingArmorBypass", "roundTask", "setRoundTask", "clearRoundTask",
                "cancelRoundTask", "cancelCountdownTask", "gameOverTask", "setGameOverTask", "roundTransitionPending",
                "setRoundTransitionPending", "resetWaveState", "hasPendingWaves", "wavesReleased",
                "resetWavesReleased", "incrementWavesSpawned", "resetWavesSpawned", "setNextWaveAtMillis",
                "setWavesTotal", "setRoundStartedAtMillis", "spawnAreaOf", "isSpawnAreaActive", "waveTasks",
                "cancelWaveTasks", "applyKnockback", "isZombieOrOwnedProjectile", "superDamageZombieFromSession",
                "cubeNextGrowAt", "cubeGrowAttempts", "fixedMagmaCubes", "slimeNextAttackAt", "chainLineageRoot",
                "chainLineageSpawned", "setCleaningUp", "clearSession", "clearActiveWorld", "clearActiveMap",
                "clearActiveSpawn", "resetCountdownLeft", "cancelHudTask", "cancelReloadBarTask",
                "cancelGameOverTask", "cancelWindowRepairTask", "cancelSlimeWalkTask", "cancelPowerUpBarTask",
                "cancelBurstTasks", "clearPowerUpBars", "clearDoorHolograms", "clearComponentDisplays",
                "restoreBlocks", "windowBreakRadius", "interiorWindowSpot", "breakWindowBoardAt",
                "removeSpawnWaveContext"}) {
            check(hasDeclaredMethodNamed(gm, wrapper), "GameManager exposes live host wrapper " + wrapper);
        }
        check(!hasDeclaredMethodNamed(zm, "spawnZombie") && !hasDeclaredMethodNamed(zm, "recordedChanges"),
                "ZombieManager exposes no instance delegators/host wrappers any more");

        // Installers are one-time protected methods on GameManager.
        final Object[][] installers = {
                {"installZombieServices", new String[]{"UfoOperations", "BossOperations"}},
                {"installRangedService", new String[]{"RangedOperations"}},
                {"installCubeService", new String[]{"CubeOperations"}},
                {"installSpawnService", new String[]{"SpawnOperations"}},
                {"installLifecycleService", new String[]{"LifecycleOperations"}},
                {"installAiService", new String[]{"AiOperations"}},
                {"installCarrierService", new String[]{"CarrierOperations"}},
                {"installCleanupService", new String[]{"CleanupOperations"}},
                {"installFxService", new String[]{"FxOperations"}},
        };
        for (final Object[] entry : installers) {
            final String[] opsNames = (String[]) entry[1];
            final Class<?>[] params = new Class<?>[opsNames.length];
            for (int i = 0; i < opsNames.length; i++) {
                params[i] = opsOf(opsNames[i]);
            }
            final Method m = declared(gm, (String) entry[0], params);
            check(Modifier.isProtected(m.getModifiers()), "GameManager." + entry[0] + " is protected");
            eq(void.class, m.getReturnType(), "GameManager." + entry[0] + " returns void");
            check(!hasDeclaredMethodNamed(zm, (String) entry[0]), "ZombieManager no longer declares " + entry[0]);
        }

        // Source-level wiring + sizes + package direction.
        final Path root = sourceRoot();
        final String zmSrc = readSource(root.resolve("zombie").resolve("ZombieManager.java"));
        final String gmSrc = readSource(root.resolve("runtime").resolve("GameManager.java"));
        final String baseSrc = readSource(root.resolve("runtime").resolve("RuntimeSupport.java"));
        final String lifecycleSrc = readSource(root.resolve("runtime").resolve("lifecycle").resolve("GameLifecycleService.java"));
        final String lifecycleRoundSrc = readSource(root.resolve("runtime").resolve("lifecycle").resolve("GameRoundService.java"));
        final String lifecycleJoinSrc = readSource(root.resolve("runtime").resolve("lifecycle").resolve("GameJoinService.java"));
        final String opsSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieOperations.java"));

        final int zmLines = zmSrc.split("\n").length;
        final int gmLines = gmSrc.split("\n").length;
        final int baseLines = baseSrc.split("\n").length;
        check(zmLines < 250, "ZombieManager static shim is small (" + zmLines + " lines, was 1978)");
        check(gmLines < 2000, "P5: GameManager facade is below 2000 lines (" + gmLines + " lines)");
        check(gmLines > 1200, "GameManager still holds the real facade/host glue (" + gmLines + " lines)");
        check(baseLines < 2000, "RuntimeSupport stays below 2000 lines (" + baseLines + ")");
        for (final String[] pair : SERVICES) {
            final int lines = readSource(root.resolve("runtime").resolve("zombie").resolve(pair[0] + ".java")).split("\n").length;
            check(lines < 2000, pair[0] + " stays below 2000 lines (" + lines + ")");
        }
        check(!zmSrc.contains("extends ") && !zmSrc.contains("implements "),
                "ZombieManager source has no extends/implements clause (out of every chain)");
        check(zmSrc.contains("public final class ZombieManager {"), "ZombieManager declaration is a final standalone shim");
        check(zmSrc.contains("private ZombieManager()"), "ZombieManager has a private utility constructor");
        check(!zmSrc.contains("import io.github.zombiesaa.runtime"),
                "ZombieManager still imports no runtime package (no zombie<->runtime cycle)");
        check(!zmSrc.contains("private BukkitTask") && !zmSrc.contains("private final NamespacedKey")
                        && !zmSrc.contains("private int waveGeneration") && !zmSrc.contains("private final Map"),
                "ZombieManager source declares no instance field any more");

        // GameManager declares the 10 nested operations interfaces + WaveContext + merged fields.
        for (final String[] pair : SERVICES) {
            check(opsSrc.contains("public interface " + pair[1] + " {"),
                    "ZombieOperations declares nested interface " + pair[1]);
        }
        check(opsSrc.contains("public record WaveContext(int waveIndex, int waveAtSeconds) {"),
                "ZombieOperations declares WaveContext record");
        check(gmSrc.contains("private int waveGeneration;")
                        && gmSrc.contains("private final Map<UUID, Long> blazeBurnAttributedUntil = new HashMap<>();")
                        && gmSrc.contains("private final Map<UUID, ZombieOperations.WaveContext> spawnWaveContext = new HashMap<>();")
                        && gmSrc.contains("private final Map<UUID, Long> giantNextAttackAt = new HashMap<>();")
                        && gmSrc.contains("private final Map<UUID, Double> pigZombieBaseSpeed = new HashMap<>();")
                        && lifecycleRoundSrc.contains("private BukkitTask ghastVolleyTask;")
                        && lifecycleRoundSrc.contains("private BukkitTask heavyChaserTask;")
                        && gmSrc.contains("private final NamespacedKey blazeFireballKey;"),
                "GameManager declares the merged zombie glue state/key; the two 1-tick task handles live in GameRoundService");
        eq(1, countOccurrences(lifecycleJoinSrc, "private record RejoinState("),
                "RejoinState moved with the /rejoin state into GameJoinService");

        // Constructor order: composition object -> blaze key -> HUD -> Map -> Weapon* -> zombie services
        // -> adminDebugService -> lifecycleService (which owns the settings menu/listeners/dummies).
        final String[] ordered = {
                "        this.support = new RuntimeSupport(plugin, worldManager, this);",
                "        this.blazeFireballKey = new NamespacedKey(plugin, \"aa_blaze_fireball\");",
                "        support.hudService = new HudService(this);",
                "        support.mapService = new MapService(this);",
                "        support.weaponFxService = new WeaponFxService(this);",
                "        support.weaponSkillService = new WeaponSkillService(this, support.weaponFxService);",
                "        support.weaponCombatService = new WeaponCombatService(this, support.weaponFxService, support.weaponSkillService);",
                "        installZombieServices(new ZombieUfoService(this), new ZombieBossService(this));",
                "        installRangedService(new ZombieRangedService(this));",
                "        installCubeService(new ZombieCubeService(this));",
                "        installSpawnService(new ZombieSpawnService(this));",
                "        installLifecycleService(new ZombieLifecycleService(this));",
                "        installAiService(new ZombieAiService(this));",
                "        installCarrierService(new ZombieCarrierService(this));",
                "        installCleanupService(new ZombieCleanupService(this));",
                "        installFxService(new ZombieFxService(this));",
                "        this.adminDebugService = new AdminDebugService(this);",
                "        this.lifecycleService = new GameLifecycleService(this, support);",
        };
        int cursor = gmSrc.indexOf("    public GameManager(final Plugin plugin, final WorldView worldManager) {");
        check(cursor >= 0, "GameManager constructor found");
        for (final String line : ordered) {
            final int at = gmSrc.indexOf(line, cursor);
            check(at > cursor, "GameManager constructor order preserved at: " + line.trim());
            cursor = at;
        }
        eq(0, countOccurrences(gmSrc, "new GameManager("), "GameManager source never constructs another GameManager");
        eq(1, countOccurrences(gmSrc, "new ZombieUfoService("), "GameManager creates exactly one ZombieUfoService");
        eq(1, countOccurrences(gmSrc, "new ZombieBossService("), "GameManager creates exactly one ZombieBossService");
        eq(1, countOccurrences(gmSrc, "new ZombieRangedService("), "GameManager creates exactly one ZombieRangedService");
        eq(1, countOccurrences(gmSrc, "new ZombieCubeService("), "GameManager creates exactly one ZombieCubeService");
        eq(1, countOccurrences(gmSrc, "new ZombieSpawnService("), "GameManager creates exactly one ZombieSpawnService");
        eq(1, countOccurrences(gmSrc, "new ZombieLifecycleService("), "GameManager creates exactly one ZombieLifecycleService");
        eq(1, countOccurrences(gmSrc, "new ZombieAiService("), "GameManager creates exactly one ZombieAiService");
        eq(1, countOccurrences(gmSrc, "new ZombieCarrierService("), "GameManager creates exactly one ZombieCarrierService");
        eq(1, countOccurrences(gmSrc, "new ZombieCleanupService("), "GameManager creates exactly one ZombieCleanupService");
        eq(1, countOccurrences(gmSrc, "new ZombieFxService("), "GameManager creates exactly one ZombieFxService");

        // Ops call counts moved verbatim with the glue (old call sites keep the old names).
        final String[][] opCounts = {
                {"ufoOperations.", "8"}, {"bossOperations.", "5"}, {"rangedOperations.", "20"},
                {"cubeOperations.", "15"}, {"spawnOperations.", "12"}, {"lifecycleOperations.", "23"},
                {"aiOperations.", "8"}, {"carrierOperations.", "8"}, {"cleanupOperations.", "2"},
                {"fxOperations.", "2"}};
        for (final String[] entry : opCounts) {
            eq(Integer.parseInt(entry[1]), countOccurrences(gmSrc, entry[0]),
                    "GameManager calls " + entry[0] + " exactly " + entry[1] + " times (same as former ZombieManager glue)");
        }
        // Thin one-line delegator shapes preserved on GameManager.
        for (final String oldOneLine : new String[]{
                "public void spawnUfoDropZombie(final ZombieKind kind) {\n        ufoOperations.spawnUfoDropZombie(kind);\n    }",
                "public Location worldEnderSpawnLocation() {\n        return bossOperations.worldEnderSpawnLocation();\n    }",
                "public boolean isManagedMobProjectile(final Projectile projectile) {\n        return rangedOperations.isManagedMobProjectile(projectile);\n    }",
                "public void handleSlimeSplit(final SlimeSplitEvent event) {\n        cubeOperations.handleSlimeSplit(event);\n    }",
                "public void maintainRangedVolley(final TrackedZombie tracked, final LivingEntity entity, final long now) {\n        rangedOperations.maintainRangedVolley(tracked, entity, now);\n    }"}) {
            check(gmSrc.contains(oldOneLine),
                    "thin one-line delegator preserved on GameManager: " + oldOneLine.substring(0, Math.min(56, oldOneLine.length())));
        }
        check(gmSrc.contains("protected void installZombieServices(final ZombieOperations.UfoOperations ufo, final ZombieOperations.BossOperations boss) {")
                        && gmSrc.contains("this.ufoOperations = ufo;") && gmSrc.contains("this.bossOperations = boss;"),
                "GameManager declares installZombieServices and stores the two references once");
        check(gmSrc.contains("protected void installRangedService(final ZombieOperations.RangedOperations ranged) {")
                        && gmSrc.contains("protected void installCubeService(final ZombieOperations.CubeOperations cube) {"),
                "GameManager declares the R4-03b installers");
        check(gmSrc.contains("protected void installSpawnService(final ZombieOperations.SpawnOperations spawn) {")
                        && gmSrc.contains("protected void installLifecycleService(final ZombieOperations.LifecycleOperations lifecycle) {"),
                "GameManager declares the R4-03c installers");
        for (final String install : new String[]{"installAiService(final ZombieOperations.AiOperations ai)", "installCarrierService(final ZombieOperations.CarrierOperations carrier)",
                "installCleanupService(final ZombieOperations.CleanupOperations cleanup)", "installFxService(final ZombieOperations.FxOperations fx)"}) {
            check(gmSrc.contains("protected void " + install + " {"), "GameManager declares " + install);
        }

        // The session-end overrides forward to the cleanup service directly (not to a removed super method),
        // and the old super-to-ZombieManager paths are gone.
        check(gmSrc.contains("        cleanupOperations.cleanupSession(reason);\n"),
                "GameManager.cleanupSession forwards to cleanupOperations.cleanupSession(reason)");
        check(gmSrc.contains("        cleanupOperations.abortSetup();\n"),
                "GameManager.abortSetup forwards to cleanupOperations.abortSetup()");
        check(gmSrc.contains("        aiOperations.handleEntityTarget(event);\n"),
                "GameManager.handleEntityTarget forwards to aiOperations.handleEntityTarget(event)");
        check(gmSrc.contains("        fxOperations.tickRainbowArmor();\n"),
                "GameManager.tickRainbowArmor forwards to fxOperations.tickRainbowArmor()");
        check(gmSrc.contains("        return lifecycleOperations.jumpToRound(roundNumber);\n"),
                "GameManager.jumpToRound forwards to lifecycleOperations.jumpToRound(roundNumber)");
        check(gmSrc.contains("        lifecycleOperations.downPlayer(player);\n"),
                "GameManager.downPlayer(Player) forwards to lifecycleOperations.downPlayer(player)");
        check(gmSrc.contains("public void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount) {\n        lifecycleOperations.damageZombieFromSession(target, attacker, amount);"),
                "GameManager.damageZombieFromSession(3) forwards to lifecycleOperations");
        check(gmSrc.contains("lifecycleOperations.damageZombieFromSession(target, attacker, amount, armorBypassAmount);"),
                "GameManager.damageZombieFromSession(4) forwards to lifecycleOperations");
        for (final String forbiddenSuper : new String[]{"super.cleanupSession(", "super.abortSetup(", "super.handleEntityTarget(",
                "super.tickRainbowArmor(", "super.jumpToRound(", "super.downPlayer("}) {
            check(!gmSrc.contains(forbiddenSuper), "GameManager no longer calls removed ZombieManager super path: " + forbiddenSuper);
        }
        // superDamageZombieFromSession must still reach the RuntimeSupport core implementation.
        check(gmSrc.contains("public void superDamageZombieFromSession(final LivingEntity target, final Player attacker, final double amount) {\n        support.damageZombieFromSession(target, attacker, amount);\n    }"),
                "superDamageZombieFromSession(3) still reaches the composed RuntimeSupport core method");
        check(gmSrc.contains("support.damageZombieFromSession(target, attacker, amount, armorBypassAmount);"),
                "superDamageZombieFromSession(4) still reaches the composed RuntimeSupport core method");

        // Each service source: GameManager host + GameManager.<Ops> interface, no manager/runtime construction.
        for (final String[] pair : SERVICES) {
            final String svcSrc = readSource(root.resolve("runtime").resolve("zombie").resolve(pair[0] + ".java"));
            check(svcSrc.contains("implements ZombieOperations." + pair[1]), pair[0] + " implements ZombieOperations." + pair[1]);
            check(svcSrc.contains("private final GameManager host;"), pair[0] + " holds one final GameManager host");
            check(svcSrc.contains("import io.github.zombiesaa.runtime.GameManager;"), pair[0] + " imports GameManager");
            check(!svcSrc.contains("implements ZombieManager.") && !svcSrc.contains("private final ZombieManager host;"),
                    pair[0] + " no longer uses ZombieManager as a host/port type");
            for (final String forbidden : new String[]{"new ZombieManager(", "new GameManager(", "new M4Runtime(",
                    "new WeaponFxService(", "new HudService(", "new MapService(", "new ZombieUfoService(",
                    "new ZombieBossService(", "new ZombieRangedService(", "new ZombieCubeService(",
                    "new ZombieSpawnService(", "new ZombieLifecycleService(", "new ZombieAiService(",
                    "new ZombieCarrierService(", "new ZombieCleanupService(", "new ZombieFxService("}) {
                check(!svcSrc.contains(forbidden), pair[0] + " does not construct managers/services: " + forbidden);
            }
        }
        // Representative live-host reads per service (unchanged host API usage).
        final String[][] hostNeedles = {
                {"ZombieUfoService", "host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                        "host.cleaningUp()", "host.currentMapRules()", "host.recordedChanges()", "host.setSessionBlock(",
                        "host.restoreSessionBlocks(", "host.nextRoundSpawnIndex()", "host.spawnZombie(",
                        "host.spawnWaveZombieAt("},
                {"ZombieBossService", "host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                        "host.cleaningUp()", "host.currentMapRules()", "host.waveGeneration()", "host.updateHud();",
                        "host.onlineParticipants()", "host.broadcastLocalized(", "host.showTitleAllLocalized(",
                        "host.downPlayer("},
                {"ZombieRangedService", "host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                        "host.cleaningUp()", "host.igniteChargedCreeper(", "host.fireLordAuraPulse(",
                        "host.guardianLaserPulse(", "host.isGhastFireball(", "host.removeSpawnWaveContext(",
                        "host.blazeFireballKey()", "host.blazeBurnAttributedUntil()", "host.rainbowArmorFrame()",
                        "host.nearestAlivePlayer(", "host.nearestWindowTo(", "host.isInteriorSide(",
                        "host.playWorldSound(", "ZombieFxService.spreadDirection("},
                {"ZombieCubeService", "host.spawnZombieAt(", "host.removeChaglugluCarrier(",
                        "host.clearRainbowVolleyState(", "host.pickStreetSpawnLocation(", "host.playWorldSound(",
                        "host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()", "host.cleaningUp()",
                        "host.activeMap()", "host.zombieKey()", "ZombieManager.isCubeKind("},
                {"ZombieSpawnService", "host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                        "host.m4Runtime()", "host.activeMap()", "host.zombieKey()", "host.roundsClockStartedAtMillis()",
                        "host.roundStartedAtMillis()", "host.wavesReleased()", "host.waveTasks()", "host.spawnUfoDropZombie(",
                        "host.startUfoOpeningAnimation(", "host.setupUfoVisualsForRound(", "host.clearUfoRoundState(",
                        "host.worldEnderSpawnLocation(", "host.onWorldEnderSpawned(", "host.onRoundCleared()",
                        "host.handleGameOverAfterState(", "host.showRoundBanner(", "host.attachChaglugluCarrier(",
                        "ZombieManager.isGiantKind(", "ZombieManager.isStreetSpawnKind(", "ZombieManager.isLargeCube(",
                        "ZombieManager.isCubeKind(", "ZombieManager.megaSpawnMessage(", "ZombieFxService.hideFloatingNameTag("},
                {"ZombieLifecycleService", "host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                        "host.cleaningUp()", "host.m4Runtime()", "host.activeMap()", "host.zombieKey()", "host.spawnRound(",
                        "host.cancelGiantWarnings(", "host.applyKnockback(", "host.superDamageZombieFromSession(",
                        "host.isZombieOrOwnedProjectile(", "host.cancelWaveTasks()", "host.roundsClockStartedAtMillis()",
                        "host.powerUpDropChance()", "host.powerUpDropLifetimeSeconds()", "host.setGameOverTask(",
                        "host.cancelRoundTask()", "host.cancelCountdownTask()", "host.setRoundTransitionPending(",
                        "host.resetWaveState()", "host.hasPendingWaves()", "host.burnUntil()", "host.nextWindowBreak()",
                        "host.zombieNavNext()", "host.internalDamageVictims()", "host.pendingArmorBypass()",
                        "host.pigZombieBaseSpeed()", "host.giantNextAttackAt()", "host.chaglugluCarrierKey()",
                        "ZombieFxService.releaseFloatingNameTag("},
                {"ZombieAiService", "host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                        "host.spawnWaveContext()", "host.giantNextAttackAt()", "host.pigZombieBaseSpeed()",
                        "host.cubeNextGrowAt()", "host.cubeGrowAttempts()", "host.megaChainCubes()", "host.fixedMagmaCubes()",
                        "ZombieManager.isGiantKind("},
                {"ZombieCarrierService", "host.session()", "host.zombies()", "host.plugin()",
                        "host.spawningWaveIndex()", "host.spawningWaveAtSeconds()", "host.zombieNavNext()"},
                {"ZombieCleanupService", "host.session()", "host.cleaningUp()", "host.m4Runtime()",
                        "host.onlineParticipants()", "host.huds()", "host.snapshots()", "host.blockChanges()",
                        "host.liveWindowRuntimes()", "host.nextWindowBreak()", "host.burnUntil()",
                        "host.clearSpawnWaveContext()", "host.removeAllChaglugluCarriers()", "host.clearZombies()",
                        "host.resetWaveState()", "host.cancelWaveTasks()", "host.cancelPowerUpBarTask()",
                        "host.cancelBurstTasks()", "host.clearPowerUpBars()", "host.clearDoorHolograms()",
                        "host.clearComponentDisplays()", "host.restoreBlocks()", "host.worldManager()"},
                {"ZombieFxService", "host.session()", "host.zombies()", "private int rainbowArmorFrame;",
                        "public static void hideFloatingNameTag(", "public static void releaseFloatingNameTag(",
                        "public static Vector spreadDirection(", "public static void muteRainbowArmorEquipSounds(",
                        "public static void muteEquipSound("},
        };
        for (final String[] entry : hostNeedles) {
            final String svcSrc = readSource(root.resolve("runtime").resolve("zombie").resolve(entry[0] + ".java"));
            for (int i = 1; i < entry.length; i++) {
                check(svcSrc.contains(entry[i]), entry[0] + " reads live host/shared helper: " + entry[i]);
            }
        }

        // zombie package as a whole: runtime import count stays 0 (one-way runtime -> zombie only).
        int zombieRuntimeImports = 0;
        final Path zombieDir = root.resolve("zombie");
        try (Stream<Path> files = Files.list(zombieDir)) {
            for (final Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                zombieRuntimeImports += countOccurrences(readSource(file), "import io.github.zombiesaa.runtime");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot list " + zombieDir + " (" + ex.getMessage() + ")");
        }
        eq(0, zombieRuntimeImports, "no zombie/* source imports runtime.* (services live in runtime.zombie, one-way only)");

        // Production-wide counts: still one manager/runtime and one of each focused service.
        int newManager = 0;
        int newM4 = 0;
        int newZombieManager = 0;
        final int[] newServices = new int[SERVICES.length];
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                final String s = readSource(file);
                newManager += countOccurrences(s, "new GameManager(");
                newM4 += countOccurrences(s, "new M4Runtime(");
                newZombieManager += countOccurrences(s, "new ZombieManager(");
                for (int i = 0; i < SERVICES.length; i++) {
                    newServices[i] += countOccurrences(s, "new " + SERVICES[i][0] + "(");
                }
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root + " (" + ex.getMessage() + ")");
        }
        eq(1, newManager, "still exactly one `new GameManager(` call site in production");
        eq(1, newM4, "still exactly one `new M4Runtime(` call site in production");
        eq(0, newZombieManager, "no `new ZombieManager(` anywhere in production (static-only shim)");
        for (int i = 0; i < SERVICES.length; i++) {
            eq(1, newServices[i], "exactly one `new " + SERVICES[i][0] + "(` in production (GameManager)");
        }
    }

    // ------------------------------------------------- 5. construction null-guards

    private static void testConstructionGuards() {
        for (final String[] pair : SERVICES) {
            boolean threw = false;
            try {
                final Constructor<?> ctor = load(ZP + pair[0]).getDeclaredConstructors()[0];
                ctor.newInstance((Object) null);
            } catch (final ReflectiveOperationException ex) {
                threw = ex.getCause() instanceof NullPointerException;
            }
            check(threw, pair[0] + " rejects a null host with NullPointerException");
        }
        final Class<?> gm = load(GM);
        for (final String[] pair : SERVICES) {
            final Class<?> ops = opsOf(pair[1]);
            eq(load(ZP + "ZombieOperations"), ops.getDeclaringClass(), pair[1] + " is declared on ZombieOperations (the port holder)");
            check(ops.isAssignableFrom(load(ZP + pair[0])), pair[0] + " is assignable to the " + pair[1] + " install slot");
        }
        // ZombieManager is a pure utility: it implements no host port and is assignable from nothing in the runtime.
        check(!load("io.github.zombiesaa.runtime.admin.AdminDebugHost").isAssignableFrom(load(ZM)),
                "ZombieManager implements no host port");
    }

    // ------------------------------------------------- 6. baby zombie clothing regression (2026-12-24)

    /** Collapses all whitespace runs so source contracts can span line breaks. */
    private static String squash(final String text) {
        return text.replaceAll("\\s+", " ");
    }

    /** Source text with // comments removed and whitespace collapsed (code-shape checks). */
    private static String code(final String text) {
        return squash(text.replaceAll("(?m)//.*$", " "));
    }

    /**
     * Source contract for the 2026-12-24 "baby zombie without clothes"
     * regression (the head was visible while the body armour was missing).
     *
     * <p>Paper 26.2 evidence (server jar bytecode, see verify/ report):
     * {@code CraftRegionAccessor#addEntity(entity, reason, consumer,
     * randomizeData)} runs the spawn consumer BEFORE
     * {@code addEntityToWorld(entity, reason)}; {@code ServerEntity}'s first
     * {@code ClientboundBundlePacket} (add entity + non-default synched data +
     * attributes + equipment, built by {@code sendPairingData}) therefore
     * reflects the state at pairing time. {@code Zombie#setBaby(boolean)} /
     * {@code CraftZombie#setBaby} only write the synced baby flag and the baby
     * speed modifier (no equipment handling), and slot writes never broadcast
     * by themselves: equipment reaches clients only through
     * {@code LivingEntity.tick() -> detectEquipmentUpdates()} (or the pairing
     * bundle). Writing {@code setBaby()} / {@code applyEquipment()} AFTER
     * {@code world.spawn()} returned therefore paired the entity as an adult
     * with empty hands and deferred the real state to later tick-driven sync
     * rounds.</p>
     *
     * <p>This test pins the production ordering that fixes it: age, sanitizer
     * and equipment all go through the spawn callback
     * ({@code VanillaMobVariants.spawnUnrandomized(..., Consumer)}), and
     * {@code spawnZombieAt} no longer touches age/equipment after the spawn.</p>
     */
    private static void testBabySpawnEquipmentOrdering() {
        final Path root = sourceRoot();
        final String v = code(readSource(root.resolve("zombie/VanillaMobVariants.java")));
        final String a = code(readSource(root.resolve("zombie/ZombieAppearance.java")));
        final String s = code(readSource(root.resolve("runtime/zombie/ZombieSpawnService.java")));

        // 1. The spawn helper accepts the before-add callback and hands it to
        //    World#spawn with randomizeData=false (the overload Paper runs the
        //    consumer from before addEntityToWorld).
        check(v.contains("public static LivingEntity spawnUnrandomized(final World world, final Location location, "
                        + "final EntityType type, final Consumer<? super LivingEntity> beforeAdd)"),
                "VanillaMobVariants.spawnUnrandomized accepts a before-add Consumer");
        check(v.contains("world.spawn(location, spawnClass, CreatureSpawnEvent.SpawnReason.CUSTOM, false, callback)"),
                "the consumer is passed to World#spawn(randomizeData=false, consumer) - run before addEntityToWorld");
        check(v.contains("return spawnUnrandomized(world, location, type, null);"),
                "the 3-arg spawnUnrandomized delegates to the consumer overload (one spawn path)");

        // 2. spawnZombieAt passes the loadout callback to spawnUnrandomized and
        //    does not apply age / equipment after the entity is tracked.
        final int at = s.indexOf("public LivingEntity spawnZombieAt(final ZombieKind kind, final Location location, "
                + "final int slimeSizeOverride, final double healthOverride, final double attackOverride, "
                + "final boolean growingBlob) {");
        check(at >= 0, "ZombieSpawnService.spawnZombieAt(growingBlob) source found");
        final int helper = s.indexOf("private void applySpawnLoadout(", at);
        check(helper > at, "applySpawnLoadout helper is declared after spawnZombieAt");
        final String spawnAt = s.substring(at, helper);
        check(spawnAt.contains("VanillaMobVariants.spawnUnrandomized(host.activeWorld(), location, entityType, "
                        + "living -> applySpawnLoadout(living, kind, appearance, profileId, paperOldOne, difficulty))"),
                "spawnZombieAt applies the whole loadout inside the spawn callback (before addEntityToWorld)");
        check(!spawnAt.contains("applyBody("),
                "spawnZombieAt no longer calls applyBody() after world.spawn returned");
        check(!spawnAt.contains("applyEquipment("),
                "spawnZombieAt no longer calls applyEquipment() after world.spawn returned");
        check(!spawnAt.contains("equipment.clear()") && !spawnAt.contains("getEquipment()"),
                "spawnZombieAt no longer clears/rewrites equipment after the entity is tracked");
        check(!spawnAt.contains("setBaby(") && !spawnAt.contains("setAdult("),
                "spawnZombieAt no longer flips baby/adult after the entity is tracked");
        check(!s.contains("appearance.applyBody(") && !s.contains("appearance.applyEquipment("),
                "the spawn service applies the appearance only through applySpawnState / applySpawnLoadout");

        // 3. The loadout helper still carries the spawn-time hand overrides, so
        //    moving them into the callback did not drop them.
        final int spawnMethod = s.indexOf("public void spawnZombie(final ZombieKind kind, final int index)", helper);
        check(spawnMethod > helper, "spawnZombie follows applySpawnLoadout");
        final String loadout = s.substring(helper, spawnMethod);
        check(loadout.contains("appearance.applySpawnState(living)"),
                "applySpawnLoadout delegates to ZombieAppearance.applySpawnState");
        check(loadout.indexOf("mainHandForRound(") > 0
                        && loadout.contains("equipment.setItemInMainHand(new ItemStack(Material.PAPER))")
                        && loadout.contains("new ItemStack(Material.DIAMOND_AXE)"),
                "round-dependent weapon / paper Old One / RIP diamond axe overrides stay in the loadout");
        check(loadout.contains("pig.setAngry(true)"),
                "Pig Zombie anger stays in the loadout (applied before addEntityToWorld)");
        check(loadout.contains("muteRainbowArmorEquipSounds(equipment)"),
                "rainbow armour equip-sound muting stays in the loadout");

        // 4. applySpawnState order: body age -> sanitize -> clear -> equipment
        //    (chest/legs/boots, head last inside applyEquipment).
        final int state = a.indexOf("public void applySpawnState(final LivingEntity living) {");
        check(state >= 0, "ZombieAppearance.applySpawnState exists");
        final int stateEnd = a.indexOf("public void applyEquipment(final EntityEquipment equipment)", state);
        check(stateEnd > state, "applySpawnState is declared before applyEquipment");
        final String applySpawnState = a.substring(state, stateEnd);
        final int bodyAt = applySpawnState.indexOf("applyBody(living);");
        final int sanitizeAt = applySpawnState.indexOf("VanillaMobVariants.sanitize(living);");
        final int clearAt = applySpawnState.indexOf("equipment.clear();");
        final int equipAt = applySpawnState.indexOf("applyEquipment(equipment);");
        check(bodyAt >= 0 && sanitizeAt > bodyAt && clearAt > sanitizeAt && equipAt > clearAt,
                "applySpawnState applies body -> sanitize -> clear -> equipment, in that order");

        // 5. RuntimeSelfTest probes the same production entry point and now
        //    asserts the BODY armour slots (previously only the head slot).
        final Path runtimeTest = Path.of("plugin", "src", "test", "java", "io", "github", "zombiesaa",
                "selftest", "runtime", "RuntimeSelfTest.java");
        final String rt = squash(readSource(runtimeTest));
        check(rt.contains("skin.applySpawnState(living);"),
                "RuntimeSelfTest probes call the production applySpawnState (pre-add spawn callback path)");
        check(rt.contains("eq.getChestplate(), eq.getLeggings(), eq.getBoots()"),
                "RuntimeSelfTest kinds.spawn.all now asserts chest/legs/boots, not just the head slot");
        check(rt.contains(":armor[") && rt.contains("spawnProblems.append(kind.id()).append(\":armor[\")"),
                "RuntimeSelfTest reports missing body armour per kind");
    }

    /**
     * P7 R7-02 prerequisite: the pure per-map zombie-stats / zombie-skins
     * overrides finally reach the spawn policy. The helper is pure JDK: floor
     * HP/speed tables, scalar attack, valid skin id/alias and fallback cases
     * are checked without a server.
     */
    private static void testZombieOverridePolicy() {
        final TreeMap<Integer, Double> hp = new TreeMap<>();
        hp.put(1, 60.0);
        hp.put(10, 120.0);
        final TreeMap<Integer, Double> speed = new TreeMap<>();
        speed.put(1, 0.25);
        speed.put(20, 0.33);
        final ZombieStatOverride alien = new ZombieStatOverride("alien", hp, speed, 9.5, "Dead End Zombie");
        final MapRules de = Standard30MapRules.of(MapKind.DE, "deadend", "Dead End",
                List.of(), List.of(), Map.of("alien", alien),
                Map.of("alien", "pig_zombie", "space_grunt", "no_such_appearance"));

        // Floor semantics: below first key -> base; between keys -> lower key.
        eq(60.0, ZombieOverridePolicy.maxHealth(de, ZombieKind.ALIEN, 1, 20.0), "hp at first key uses override");
        eq(60.0, ZombieOverridePolicy.maxHealth(de, ZombieKind.ALIEN, 9, 20.0), "hp floor holds 60 before R10");
        eq(120.0, ZombieOverridePolicy.maxHealth(de, ZombieKind.ALIEN, 10, 20.0), "hp R10 switches to 120");
        eq(120.0, ZombieOverridePolicy.maxHealth(de, ZombieKind.ALIEN, 30, 20.0), "hp floor holds 120 after R10");
        eq(9.5, ZombieOverridePolicy.attackDamage(de, ZombieKind.ALIEN, 3.0), "attack override wins");
        eq(0.25, ZombieOverridePolicy.movementSpeed(de, ZombieKind.ALIEN, 19, 0.38), "speed floor holds 0.25");
        eq(0.33, ZombieOverridePolicy.movementSpeed(de, ZombieKind.ALIEN, 20, 0.38), "speed R20 switches to 0.33");
        check(ZombieOverridePolicy.appearance(de, ZombieKind.ALIEN) == ZombieAppearance.of(ZombieKind.PIG_ZOMBIE),
                "zombie-skins id resolves to the override appearance");
        check(ZombieOverridePolicy.appearance(de, ZombieKind.SPACE_GRUNT) == ZombieAppearance.of(ZombieKind.SPACE_GRUNT),
                "unknown zombie-skins override falls back to the base appearance");

        // Kinds / rounds without an entry, and maps without any overrides, keep old values.
        eq(25.0, ZombieOverridePolicy.maxHealth(de, ZombieKind.SPACE_GRUNT, 1, 25.0),
                "kind without a stat override keeps its base hp");
        eq(4.0, ZombieOverridePolicy.attackDamage(de, ZombieKind.SPACE_GRUNT, 4.0),
                "kind without a stat override keeps its base attack");
        eq(0.36, ZombieOverridePolicy.movementSpeed(de, ZombieKind.PIG_ZOMBIE, 1, 0.36),
                "kind without a stat override keeps its base speed");
        eq(30.0, ZombieOverridePolicy.maxHealth(de, ZombieKind.ALIEN, 0, 30.0),
                "round below the first hp key falls back to base");
        final MapRules aa = AlienArcadiumRules.create();
        eq(20.0, ZombieOverridePolicy.maxHealth(aa, ZombieKind.ALIEN, 1, 20.0),
                "AA with no overrides keeps its base hp");
        check(ZombieOverridePolicy.appearance(aa, ZombieKind.ALIEN) == ZombieAppearance.of(ZombieKind.ALIEN),
                "AA with no skin overrides keeps its base appearance");
        eq(3.0, ZombieOverridePolicy.attackDamage(null, ZombieKind.ALIEN, 3.0),
                "null rules keep the base attack");

        // Source contract: spawn must go through the policy, not bypass it.
        final String spawnSource = code(readSource(sourceRoot().resolve("runtime/zombie/ZombieSpawnService.java")));
        check(spawnSource.contains("ZombieOverridePolicy.appearance(mapRules, kind)"),
                "spawnZombieAt resolves the appearance through ZombieOverridePolicy");
        check(spawnSource.contains("ZombieOverridePolicy.maxHealth(mapRules, difficulty, kind, round, baseMaxHp)"),
                "spawnZombieAt applies the difficulty-aware map hp override");
        check(spawnSource.contains("ZombieOverridePolicy.attackDamage(mapRules, difficulty, kind, baseAttack)"),
                "spawnZombieAt applies the difficulty-aware map attack override");
        check(spawnSource.contains("ZombieOverridePolicy.movementSpeed(mapRules, difficulty, kind, round, baseSpeed)"),
                "spawnZombieAt applies the difficulty-aware map movement-speed override");
        check(!spawnSource.contains("ZombieAppearance.of(kind)"),
                "spawnZombieAt no longer bypasses zombie-skins with the base appearance");
        check(spawnSource.contains("ZombieTags.monsterTags(kind, profileId)"),
                "spawnZombieAt writes the profile tag alongside monster tags");

        // Difficulty-scoped zombie-stats precedence: difficulty-specific entry
        // beats shared; shared covers undeclared difficulties; AA unchanged.
        final ZombieStatOverride ripAlien = new ZombieStatOverride("alien",
                new TreeMap<>(Map.of(1, 99.0)), new TreeMap<>(), 11.0, "Rip Boss");
        final MapRules diffRules = Standard30MapRules.of(MapKind.DE, "deadend", "Dead End",
                List.of(), List.of(), Map.of("alien", alien),
                Map.of(io.github.zombiesaa.core.session.GameDifficulty.RIP, Map.of("alien", ripAlien)),
                Map.of("alien", "de_zombie"));
        eq(99.0, ZombieOverridePolicy.maxHealth(diffRules,
                        io.github.zombiesaa.core.session.GameDifficulty.RIP, ZombieKind.ALIEN, 1, 20.0),
                "RIP difficulty stat override wins over shared stat");
        eq(60.0, ZombieOverridePolicy.maxHealth(diffRules,
                        io.github.zombiesaa.core.session.GameDifficulty.EZ, ZombieKind.ALIEN, 1, 20.0),
                "EZ without difficulty stat falls back to shared stat");
        check(ZombieOverridePolicy.hasSkinOverride(diffRules, ZombieKind.ALIEN),
                "hasSkinOverride true when zombie-skins resolves to an appearance");
        check(ZombieOverridePolicy.keepAppearanceHand(diffRules, ZombieKind.ALIEN),
                "skin-overridden kinds keep their appearance hand (skip AA weapon override)");
        check(!ZombieOverridePolicy.keepAppearanceHand(AlienArcadiumRules.create(), ZombieKind.ALIEN),
                "AA without skin overrides keeps its AA mainHandForRound weapon table");
        eq("WOODEN_AXE", ZombieOverridePolicy.profileMainHand("de_zombie", 7), "DE zombie wood axe R7");
        eq("STONE_AXE", ZombieOverridePolicy.profileMainHand("de_zombie", 8), "DE zombie stone axe R8");
        eq("IRON_AXE", ZombieOverridePolicy.profileMainHand("de_zombie", 9), "DE zombie iron axe R9");
        eq("DIAMOND_AXE", ZombieOverridePolicy.profileMainHand("de_empowered_zombie", 19), "Empowered diamond axe R19");
        eq("DIAMOND_SWORD", ZombieOverridePolicy.profileMainHand("de_empowered_zombie", 20), "Empowered diamond sword R20");
    }

    public static void main(final String[] args) {
        testChainAndShim();
        testServiceShapesAndInterfaces();
        testStateOwnership();
        testHostWiringAndSource();
        testConstructionGuards();
        testBabySpawnEquipmentOrdering();
        testZombieOverridePolicy();
        System.out.println("ZOMBIE_SERVICES_SELFTEST_PASS=" + passed);
    }
}
