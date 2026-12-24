package io.github.zombiesaa.runtime.weapon;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.weapon.WeaponCombat;
import io.github.zombiesaa.weapon.WeaponEffects;
import io.github.zombiesaa.weapon.WeaponFx;
import io.github.zombiesaa.weapon.WeaponFxHost;
import io.github.zombiesaa.weapon.WeaponSkills;
import io.github.zombiesaa.core.content.WeaponType;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Pure-JDK tests for R4-04: the WeaponEffects/WeaponSkills/WeaponCombat
 * instance chain moved into {@link WeaponFxService}, {@link WeaponSkillService}
 * and {@link WeaponCombatService}, {@code GameManager} now extends
 * {@code ZombieManager} directly, and the old weapon classes are static-helper
 * utility shells (RuntimeSelfTest API unchanged).
 *
 * <p>No server is started. Reflection only loads classes; behavioural checks
 * are on the pure static helpers. Source assertions cover the chain, state
 * ownership, explicit inter-service wiring, the host forwarding layer and the
 * "no weapon -> runtime import" rule.</p>
 */
public final class WeaponServiceSelfTest {

    private static int passed = 0;

    private static final String GM = "io.github.zombiesaa.runtime.GameManager";
    private static final String ZM = "io.github.zombiesaa.zombie.ZombieManager";
    private static final String GRB = "io.github.zombiesaa.runtime.RuntimeSupport";
    private static final String WC = "io.github.zombiesaa.weapon.WeaponCombat";
    private static final String WS = "io.github.zombiesaa.weapon.WeaponSkills";
    private static final String WE = "io.github.zombiesaa.weapon.WeaponEffects";
    private static final String WF = "io.github.zombiesaa.runtime.weapon.WeaponFxService";
    private static final String WSK = "io.github.zombiesaa.runtime.weapon.WeaponSkillService";
    private static final String WCB = "io.github.zombiesaa.runtime.weapon.WeaponCombatService";
    private static final String WH = "io.github.zombiesaa.runtime.weapon.WeaponHost";

    private WeaponServiceSelfTest() {
    }

    // ------------------------------------------------------------------ helpers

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
            return Class.forName(fqn, false, WeaponServiceSelfTest.class.getClassLoader());
        } catch (final ClassNotFoundException ex) {
            throw new AssertionError("FAIL: missing class " + fqn);
        }
    }

    private static Class<?> typeFor(final String name) {
        return switch (name) {
            case "int" -> int.class;
            case "long" -> long.class;
            case "boolean" -> boolean.class;
            case "double" -> double.class;
            case "float" -> float.class;
            default -> load(name);
        };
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
        // scripts/test.ps1 runs tests with the project directory (09_AA复刻) as cwd.
        final Path root = Path.of("plugin", "src", "main", "java", "io", "github", "zombiesaa");
        check(Files.isDirectory(root), "production source root resolves from the project root: " + root.toAbsolutePath());
        return root;
    }

    private static Method declared(final Class<?> type, final String name, final Class<?>... parameters) {
        try {
            return type.getDeclaredMethod(name, parameters);
        } catch (final NoSuchMethodException ex) {
            throw new AssertionError("FAIL: missing method " + type.getName() + "." + name + " (" + ex + ")");
        }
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

    private static Set<String> publicMethodNames(final Class<?> type) {
        final Set<String> names = new LinkedHashSet<>();
        for (final Method method : type.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && !method.isSynthetic()) {
                names.add(method.getName());
            }
        }
        return names;
    }

    private static Class<?> fieldType(final Class<?> type, final String name) {
        try {
            return type.getDeclaredField(name).getType();
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: missing field " + type.getSimpleName() + "." + name);
        }
    }

    // ------------------------------------------------- 1. inheritance chain / utilities

    private static void testInheritanceChain() {
        final Class<?> gameManager = load(GM);
        final Class<?> zombieManager = load(ZM);
        final Class<?> base = load(GRB);
        final Class<?> weaponCombat = load(WC);
        final Class<?> weaponSkills = load(WS);
        final Class<?> weaponEffects = load(WE);
        final Class<?> fxService = load(WF);
        final Class<?> skillService = load(WSK);
        final Class<?> combatService = load(WCB);
        final Class<?> weaponHost = load(WH);

        check(Modifier.isFinal(gameManager.getModifiers()), "GameManager is final");
        eq(Object.class, gameManager.getSuperclass(), "GameManager extends Object (R4-07: inheritance chain removed)");
        check(!zombieManager.isAssignableFrom(gameManager), "ZombieManager left the chain (R4-03e static-only shim)");
        eq(Object.class, zombieManager.getSuperclass(), "ZombieManager extends Object (out of the runtime chain)");
        check(!weaponCombat.isAssignableFrom(gameManager), "GameManager is not a WeaponCombat");
        check(!weaponSkills.isAssignableFrom(gameManager), "GameManager is not a WeaponSkills");
        check(!weaponEffects.isAssignableFrom(gameManager), "GameManager is not a WeaponEffects");

        // Full chain after R4-05/R4-01/R4-02/R4-04/R4-03e: depth 1, no weapon-chain nodes.
        final List<String> chain = new ArrayList<>();
        for (Class<?> current = gameManager; current != null; current = current.getSuperclass()) {
            chain.add(current.getName());
        }
        eq(Arrays.asList(GM, "java.lang.Object"), chain,
                "GameManager -> Object (RuntimeSupport is composed, not inherited; R4-07)");
        eq(0, chain.size() - 2, "GameManager inheritance depth is 0 (was 5 after R4-02, 8 at P3)");
        check(!chain.contains(ZM), "ZombieManager is not in the GameManager inheritance chain (R4-03e)");
        for (final String gone : new String[]{
                "io.github.zombiesaa.weapon.WeaponCombat", "io.github.zombiesaa.weapon.WeaponSkills",
                "io.github.zombiesaa.weapon.WeaponEffects", "io.github.zombiesaa.map.MapRuntime",
                "io.github.zombiesaa.hud.HudManager", "io.github.zombiesaa.dev.DebugCommands"}) {
            check(!chain.contains(gone), gone + " is not in the GameManager inheritance chain");
        }

        // Old weapon classes: static-only utility shells (no state, no instance API, no chain).
        final Object[][] utilities = {
                {weaponEffects, "WeaponEffects", 2},
                {weaponSkills, "WeaponSkills", 2},
                {weaponCombat, "WeaponCombat", 8}
        };
        for (final Object[] util : utilities) {
            final Class<?> type = (Class<?>) util[0];
            final String name = (String) util[1];
            final int methodCount = (Integer) util[2];
            check(Modifier.isFinal(type.getModifiers()), name + " utility is final");
            eq(Object.class, type.getSuperclass(), name + " utility extends Object (not part of the runtime chain)");
            check(!base.isAssignableFrom(type), name + " utility is not a RuntimeSupport subclass");
            check(!org.bukkit.event.Listener.class.isAssignableFrom(type), name + " utility is not a Bukkit listener");
            eq(0, type.getDeclaredFields().length, name + " utility declares no fields");
            final Constructor<?>[] ctors = type.getDeclaredConstructors();
            eq(1, ctors.length, name + " utility has exactly one constructor");
            check(Modifier.isPrivate(ctors[0].getModifiers()), name + " utility constructor is private");
            int staticMethods = 0;
            int instanceMethods = 0;
            for (final Method m : type.getDeclaredMethods()) {
                if (m.isSynthetic()) {
                    continue;
                }
                if (Modifier.isStatic(m.getModifiers())) {
                    staticMethods++;
                } else {
                    instanceMethods++;
                }
            }
            eq(0, instanceMethods, name + " exposes no instance methods (behaviour lives in runtime.weapon services)");
            eq(methodCount, staticMethods, name + " keeps exactly its static helper methods (" + methodCount + ")");
        }

        // Required static API used by RuntimeSelfTest / tests (public static, unchanged signatures).
        final Class<?> itemStack = load("org.bukkit.inventory.ItemStack");
        for (final Method m : new Method[]{
                declared(weaponCombat, "reloadBarDamage", itemStack, double.class),
                declared(weaponCombat, "weaponBarDamage", WeaponType.class, WeaponState.class, long.class, itemStack),
                declared(weaponCombat, "weaponBarDamage", WeaponType.class, WeaponState.class, long.class, itemStack, long.class),
                declared(weaponCombat, "emptyMagazineBarDamage", itemStack),
                declared(weaponCombat, "outOfAmmoMessage"),
                declared(weaponCombat, "outOfAmmoMessage", String.class),
                declared(weaponCombat, "currentItemDamage", itemStack),
                declared(weaponSkills, "lightningRodStrikeMessage", int.class, String.class),
                declared(weaponSkills, "lightningRodStrikeMessage", int.class, String.class, String.class),
                declared(weaponEffects, "jitterLocation", Location.class, double.class),
                declared(weaponEffects, "randomConeDirection", Vector.class, double.class)}) {
            check(Modifier.isPublic(m.getModifiers()) && Modifier.isStatic(m.getModifiers()),
                    "public static helper preserved: " + m.getDeclaringClass().getSimpleName() + "." + m.getName() + '/' + m.getParameterCount());
        }
        check(Modifier.isStatic(declared(weaponCombat, "reloadSettlementPending", WeaponState.class, long.class).getModifiers()),
                "reloadSettlementPending stays a private static helper");

        // Services are plain focused final classes.
        for (final Class<?> type : new Class<?>[]{fxService, skillService, combatService}) {
            check(Modifier.isFinal(type.getModifiers()), type.getSimpleName() + " is final");
            eq(Object.class, type.getSuperclass(), type.getSimpleName() + " extends Object (not a base class)");
            check(!org.bukkit.event.Listener.class.isAssignableFrom(type), type.getSimpleName() + " is not a Bukkit listener");
            check(!base.isAssignableFrom(type), type.getSimpleName() + " is not a RuntimeSupport subclass");
            eq(1, type.getDeclaredConstructors().length, type.getSimpleName() + " has exactly one constructor");
        }
        check(WeaponFxHost.class.isAssignableFrom(fxService), "WeaponFxService implements WeaponFxHost");
        check(Modifier.isInterface(weaponHost.getModifiers()), "WeaponHost is an interface");
        check(load("io.github.zombiesaa.runtime.map.MapHost").isAssignableFrom(weaponHost),
                "WeaponHost extends MapHost");
        check(weaponHost.isAssignableFrom(gameManager), "GameManager implements WeaponHost");
        eq(20, weaponHost.getDeclaredMethods().length, "WeaponHost declares exactly 20 operations");
        eq(new LinkedHashSet<>(Arrays.asList(
                        "updateXpBar", "handleDoorClick", "doorForInteraction", "floatingShopLookingAt",
                        "applyKnockback", "isZombieOrOwnedProjectile", "damageZombieFromSession",
                        "isInstaKillActiveFor", "withInstaKill", "awardWeaponHitGoldFor", "sendGoldChat",
                        "feedback", "tickRainbowArmor", "isExtraWeaponTarget", "extraWeaponTargets",
                        "burnUntil", "internalDamageVictims",
                        "activeBursts", "burstTasks")),
                publicMethodNames(weaponHost), "WeaponHost operation names");

        // WeaponContext is still the behavior-facing port and is implemented by the combat service.
        check(io.github.zombiesaa.runtime.weapon.WeaponContext.class.isAssignableFrom(combatService),
                "WeaponCombatService implements WeaponContext (behaviour classes untouched)");
        check(WeaponFx.class.isAssignableFrom(load("io.github.zombiesaa.weapon.PistolFx")),
                "Fx strategies still implement WeaponFx");
        for (final String fxName : new String[]{"KnifeFx", "PistolFx", "RifleFx", "ShotgunFx", "FlamethrowerFx",
                "GoldDiggerFx", "PuncherFx", "ZapperFx", "RainbowRifleFx", "DoubleBarrelShotgunFx"}) {
            final Method muzzle = declared(load("io.github.zombiesaa.weapon." + fxName), "muzzle", WeaponFxHost.class,
                    load("org.bukkit.World"), Location.class);
            check(Modifier.isPublic(muzzle.getModifiers()), fxName + ".muzzle takes WeaponFxHost (same package, no runtime import)");
        }

        // No weapon -> runtime imports: runtime -> weapon stays one-way (no new weapon<->runtime cycle).
        final Path root = sourceRoot();
        final Path weaponDir = root.resolve("weapon");
        int weaponRuntimeImports = 0;
        try (Stream<Path> files = Files.list(weaponDir)) {
            for (final Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                weaponRuntimeImports += countOccurrences(readSource(file), "import io.github.zombiesaa.runtime");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot list " + weaponDir + " (" + ex.getMessage() + ")");
        }
        eq(0, weaponRuntimeImports, "no weapon/* source imports runtime.* (Fxd use weapon.WeaponFxHost instead)");
    }

    // ------------------------------------------------- 2. service state + wiring

    private static void testServiceStateOwnership() {
        final Class<?> gameManager = load(GM);
        final Class<?> base = load(GRB);
        final Class<?> weaponHost = load(WH);
        final Class<?> fxService = load(WF);
        final Class<?> skillService = load(WSK);
        final Class<?> combatService = load(WCB);

        // WeaponFxService: host + familyFx only; removing the 12-pass cap also
        // removes the old static counter field.
        eq(new LinkedHashSet<>(Arrays.asList("host", "familyFx")), instanceFieldNames(fxService),
                "WeaponFxService owns only host + familyFx");
        eq(Set.of(), staticFieldNames(fxService),
                "WeaponFxService has no static fields after removing the penetration-pass cap");
        eq(weaponHost, fieldType(fxService, "host"), "WeaponFxService.host type is WeaponHost");
        eq(java.util.Map.class, fieldType(fxService, "familyFx"), "WeaponFxService.familyFx type is Map");
        // WeaponSkillService: host + explicit fx only, no state fields.
        eq(new LinkedHashSet<>(Arrays.asList("host", "fx")), instanceFieldNames(skillService),
                "WeaponSkillService owns only host + fx collaborator (stateless)");
        eq(0, staticFieldNames(skillService).size(), "WeaponSkillService has no static fields");
        eq(weaponHost, fieldType(skillService, "host"), "WeaponSkillService.host type is WeaponHost");
        eq(fxService, fieldType(skillService, "fx"), "WeaponSkillService.fx type is WeaponFxService");
        // WeaponCombatService: host/fx/skillService + the 5 former WeaponCombat instance fields.
        eq(new LinkedHashSet<>(Arrays.asList("host", "fx", "skillService", "behaviors", "doorRefusalAt",
                        "outOfAmmoMessageAt", "armorShopHintAt", "rainbowArmorTickCounter", "poisonDots")),
                instanceFieldNames(combatService),
                "WeaponCombatService owns host + fx/skill collaborators + the 5 former WeaponCombat fields");
        eq(new LinkedHashSet<>(Arrays.asList("DOOR_REFUSAL_THROTTLE_MILLIS", "OUT_OF_AMMO_FEEDBACK_THROTTLE_MILLIS",
                        "ARMOR_SHOP_HINT_THROTTLE_MILLIS")),
                staticFieldNames(combatService),
                "WeaponCombatService static fields are only the 3 immutable throttle constants");
        eq(weaponHost, fieldType(combatService, "host"), "WeaponCombatService.host type is WeaponHost");
        eq(fxService, fieldType(combatService, "fx"), "WeaponCombatService.fx type is WeaponFxService");
        eq(skillService, fieldType(combatService, "skillService"), "WeaponCombatService.skillService type is WeaponSkillService");
        eq(java.util.Map.class, fieldType(combatService, "behaviors"), "behaviors type is Map");
        eq(java.util.Map.class, fieldType(combatService, "doorRefusalAt"), "doorRefusalAt type is Map");
        eq(java.util.Map.class, fieldType(combatService, "outOfAmmoMessageAt"), "outOfAmmoMessageAt type is Map");
        eq(java.util.Map.class, fieldType(combatService, "armorShopHintAt"), "armorShopHintAt type is Map");
        eq(int.class, fieldType(combatService, "rainbowArmorTickCounter"), "rainbowArmorTickCounter type is int");
        for (final Class<?> type : new Class<?>[]{fxService, skillService, combatService}) {
            for (final Field field : type.getDeclaredFields()) {
                check(Modifier.isPrivate(field.getModifiers()), type.getSimpleName() + " field is private: " + field.getName());
            }
        }
        for (final Field field : combatService.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                check(Modifier.isFinal(field.getModifiers()), "WeaponCombatService static field is final: " + field.getName());
                check(!java.util.Collection.class.isAssignableFrom(field.getType())
                                && !java.util.Map.class.isAssignableFrom(field.getType()),
                        "WeaponCombatService static field is not a collection: " + field.getName());
            }
        }
        // No state copy in the wrong service.
        check(!instanceFieldNames(skillService).contains("familyFx"), "WeaponSkillService does not hold familyFx");
        check(!instanceFieldNames(combatService).contains("familyFx"), "WeaponCombatService does not hold familyFx");
        for (final String combatOwned : new String[]{"behaviors", "doorRefusalAt", "outOfAmmoMessageAt",
                "armorShopHintAt", "rainbowArmorTickCounter"}) {
            check(!instanceFieldNames(fxService).contains(combatOwned), "WeaponFxService does not hold " + combatOwned);
            check(!instanceFieldNames(skillService).contains(combatOwned), "WeaponSkillService does not hold " + combatOwned);
        }

        // Constructors: exact parameter lists, public, null-safe.
        try {
            final Constructor<?> fxCtor = fxService.getDeclaredConstructor(weaponHost);
            final Constructor<?> skillCtor = skillService.getDeclaredConstructor(weaponHost, fxService);
            final Constructor<?> combatCtor = combatService.getDeclaredConstructor(weaponHost, fxService, skillService);
            check(Modifier.isPublic(fxCtor.getModifiers()), "WeaponFxService(WeaponHost) is public");
            check(Modifier.isPublic(skillCtor.getModifiers()), "WeaponSkillService(WeaponHost, WeaponFxService) is public");
            check(Modifier.isPublic(combatCtor.getModifiers()), "WeaponCombatService(WeaponHost, WeaponFxService, WeaponSkillService) is public");
            boolean fxNpe = false;
            try {
                fxCtor.newInstance((Object) null);
            } catch (final ReflectiveOperationException ex) {
                fxNpe = ex.getCause() instanceof NullPointerException;
            }
            check(fxNpe, "WeaponFxService rejects a null host");
        } catch (final NoSuchMethodException ex) {
            throw new AssertionError("FAIL: missing weapon service constructor: " + ex);
        }

        // Public responsibilities (no business logic leaked between services).
        eq(new LinkedHashSet<>(Arrays.asList("fx", "playGunSound", "playHitSound", "spawnMuzzleEffect", "reloadPitch",
                        "spawnImpactParticles", "spawnExplosionEffect", "drawWeaponTracer", "drawDustLine",
                        "drawRainbowDustLine",
                        "spawnDustBurst", "spawnRainbowDustBurst", "drawParticleLine", "findConeTargets",
                        "findBlastTargets", "tracePellet", "tracePelletPiercing", "isHitscanTarget")),
                publicMethodNames(fxService), "WeaponFxService public responsibilities");
        eq(new LinkedHashSet<>(Arrays.asList("handleSkillUse", "findLightningRodTargets", "applyHeal")),
                publicMethodNames(skillService), "WeaponSkillService public responsibilities");
        eq(new LinkedHashSet<>(Arrays.asList("tickWeaponItems", "tickHeldFire", "syncWeaponItems", "handleItemHeld",
                        "handleInteract", "handleFire", "fireShot", "applyBulletEffects", "autoReloadAfterEmpty",
                        "applyBurn", "applyStun", "applyBlowDartEffects", "sendHitGold", "handleReload", "handleEntityDamageByEntity",
                        "handlePlayerItemDamage", "handlePlayerItemConsume", "maybeAutoReload",
                        "session", "isCleaningUp", "activeWorld", "zombies", "weaponItems", "beginBurst", "endBurst",
                        "scheduleBurst", "cancelBurstTask", "instaKillActiveFor", "awardHitGold", "goldFeedback",
                        "jitter", "coneDirection", "playChainLightningSound", "damageZombieFromSession",
                        "playGunSound", "playHitSound", "spawnMuzzleEffect", "spawnImpactParticles",
                        "spawnExplosionEffect",
                        "drawWeaponTracer", "drawParticleLine", "tracePellet", "tracePelletPiercing",
                        "findConeTargets", "findBlastTargets")),
                publicMethodNames(combatService), "WeaponCombatService public responsibilities (WeaponContext + entries)");
        // Combat service must not accidentally expose FX-internal or skill-internal methods.
        for (final String fxOnly : new String[]{"spawnDustBurst", "drawRainbowDustLine", "drawDustLine", "reloadSettlementPending"}) {
            check(!publicMethodNames(combatService).contains(fxOnly), "WeaponCombatService does not own FX helper " + fxOnly);
        }
        check(!publicMethodNames(skillService).contains("applyBulletEffects"), "WeaponSkillService does not own combat logic");

        // --- source-level wiring
        final Path root = sourceRoot();
        final String baseSource = readSource(root.resolve("runtime").resolve("RuntimeSupport.java"));
        final String gmSource = readSource(root.resolve("runtime").resolve("GameManager.java"));
        final String fxSource = readSource(root.resolve("runtime").resolve("weapon").resolve("WeaponFxService.java"));
        final String skillSource = readSource(root.resolve("runtime").resolve("weapon").resolve("WeaponSkillService.java"));
        final String combatSource = readSource(root.resolve("runtime").resolve("weapon").resolve("WeaponCombatService.java"));
        final String hostSource = readSource(root.resolve("runtime").resolve("weapon").resolve("WeaponHost.java"));
        final String utilityEffects = readSource(root.resolve("weapon").resolve("WeaponEffects.java"));
        final String utilitySkills = readSource(root.resolve("weapon").resolve("WeaponSkills.java"));
        final String utilityCombat = readSource(root.resolve("weapon").resolve("WeaponCombat.java"));

        // sizes: no new >2000 class; services well below the guard; RuntimeSupport stays below 2000.
        final int fxLines = fxSource.split("\n").length;
        final int skillLines = skillSource.split("\n").length;
        final int combatLines = combatSource.split("\n").length;
        final int baseLines = baseSource.split("\n").length;
        check(fxLines < 1000, "WeaponFxService is well below 2000 lines (" + fxLines + ")");
        check(skillLines < 1000, "WeaponSkillService is well below 2000 lines (" + skillLines + ")");
        check(combatLines < 2000, "WeaponCombatService is below 2000 lines (" + combatLines + ")");
        check(baseLines < 2000, "RuntimeSupport stays below 2000 lines after the weapon forwarders (" + baseLines + ")");
        check(utilityCombat.split("\n").length < 300, "WeaponCombat utility is a small static shell");

        // state fields live only in the owning service source
        check(fxSource.contains("private final Map<WeaponFamily, WeaponFx> familyFx = new EnumMap<>(WeaponFamily.class);"),
                "WeaponFxService declares/initialises familyFx");
        check(!skillSource.contains("familyFx") && !combatSource.contains("familyFx"),
                "familyFx is not copied into the skill/combat services");
        for (final String field : new String[]{"behaviors", "doorRefusalAt", "outOfAmmoMessageAt",
                "armorShopHintAt", "rainbowArmorTickCounter"}) {
            check(combatSource.contains(field), "WeaponCombatService owns " + field);
            check(!fxSource.contains(field) && !skillSource.contains(field), field + " is not copied into FX/skill services");
        }
        // explicit collaborators
        check(fxSource.contains("implements WeaponFxHost"), "WeaponFxService implements WeaponFxHost");
        check(skillSource.contains("private final WeaponFxService fx;"), "WeaponSkillService injects WeaponFxService");
        check(combatSource.contains("private final WeaponFxService fx;")
                        && combatSource.contains("private final WeaponSkillService skillService;"),
                "WeaponCombatService injects WeaponFxService + WeaponSkillService");
        check(skillSource.contains("fx.tracePellet(") && skillSource.contains("fx.findConeTargets(")
                        && skillSource.contains("fx.drawParticleLine("),
                "WeaponSkillService calls the FX service for ray/cone/particle helpers");
        check(combatSource.contains("skillService.handleSkillUse("), "WeaponCombatService delegates slot-5 skill use to WeaponSkillService");
        check(combatSource.contains("fx.playGunSound(") && combatSource.contains("fx.playHitSound(")
                        && combatSource.contains("fx.tracePellet(") && combatSource.contains("fx.spawnMuzzleEffect("),
                "WeaponCombatService delegates FX calls to WeaponFxService");
        check(combatSource.contains("fx.reloadPitch(") , "WeaponCombatService delegates reloadPitch to WeaponFxService");
        check(hostSource.contains("void updateXpBar(Player player, GamePlayer gp, long now);")
                        && hostSource.contains("boolean isInstaKillActiveFor(LivingEntity target, long now);")
                        && hostSource.contains("boolean isExtraWeaponTarget(Entity entity);")
                        && hostSource.contains("List<LivingEntity> extraWeaponTargets();")
                        && hostSource.contains("Set<UUID> activeBursts();")
                        && hostSource.contains("Set<BukkitTask> burstTasks();")
                        && hostSource.contains("Map<UUID, Long> burnUntil();")
                        && hostSource.contains("Set<UUID> internalDamageVictims();"),
                "WeaponHost exposes the needed runtime helpers/live collections");
        check(!hostSource.contains("setSession") && !hostSource.contains("setActiveMap") && !hostSource.contains("setMaps"),
                "WeaponHost adds no session/map setters");
        check(fxSource.contains("host.isExtraWeaponTarget(entity)")
                        && fxSource.contains("host.extraWeaponTargets()"),
                "WeaponFxService hitscan and cone target queries both consult the extra-target port");
        check(gmSource.contains("lifecycleService.practiceDummies().isDummy(entity)")
                        && gmSource.contains("lifecycleService.practiceDummies().liveDummies()"),
                "GameManager exposes the COUNTDOWN Practice Dummies through WeaponHost");
        check(fxSource.contains("import io.github.zombiesaa.weapon.WeaponFxHost;")
                        && fxSource.contains("import io.github.zombiesaa.weapon.WeaponFx;"),
                "WeaponFxService imports the weapon-package Fx port/strategy types");

        // Utility static helper imports / widened public static helpers in the services.
        check(utilityEffects.contains("public static Location jitterLocation(")
                        && utilityEffects.contains("public static Vector randomConeDirection("),
                "WeaponEffects utility keeps/widens jitterLocation/randomConeDirection");
        check(utilitySkills.contains("public static Component lightningRodStrikeMessage("),
                "WeaponSkills utility keeps/widens lightningRodStrikeMessage");
        check(utilityCombat.contains("public static int currentItemDamage(")
                        && utilityCombat.contains("public static int reloadBarDamage(")
                        && utilityCombat.contains("public static int weaponBarDamage(")
                        && utilityCombat.contains("public static int emptyMagazineBarDamage(")
                        && utilityCombat.contains("public static Component outOfAmmoMessage("),
                "WeaponCombat utility keeps/widens the RuntimeSelfTest static API");
        check(combatSource.contains("import static io.github.zombiesaa.weapon.WeaponCombat.reloadBarDamage;")
                        || combatSource.contains("import static io.github.zombiesaa.weapon.WeaponCombat.weaponBarDamage;"),
                "WeaponCombatService reuses the static bar helpers via static imports");
        check(combatSource.contains("import static io.github.zombiesaa.weapon.WeaponEffects.jitterLocation;")
                        && combatSource.contains("import static io.github.zombiesaa.weapon.WeaponEffects.randomConeDirection;"),
                "WeaponCombatService reuses WeaponEffects geometry helpers via static imports");
        check(skillSource.contains("import static io.github.zombiesaa.weapon.WeaponSkills.lightningRodStrikeMessage;"),
                "WeaponSkillService reuses the static Lightning Rod message factory");

        // --- RuntimeSupport weapon forwarding layer
        check(baseSource.contains("protected WeaponFxService weaponFxService;")
                        && baseSource.contains("protected WeaponSkillService weaponSkillService;")
                        && baseSource.contains("protected WeaponCombatService weaponCombatService;"),
                "RuntimeSupport declares the three single weapon service fields");
        eq(fxService, fieldType(base, "weaponFxService"), "base.weaponFxService type is WeaponFxService");
        eq(skillService, fieldType(base, "weaponSkillService"), "base.weaponSkillService type is WeaponSkillService");
        eq(combatService, fieldType(base, "weaponCombatService"), "base.weaponCombatService type is WeaponCombatService");
        eq(java.util.Map.class, fieldType(base, "zombies"),
                "RuntimeSupport still holds the live zombies map field");
        // forwarders: {name, returnType, visibility (P/U), params...}
        final Object[][] forwarders = {
                {"handleInteract", "void", "U", "org.bukkit.event.player.PlayerInteractEvent"},
                {"handleEntityDamageByEntity", "void", "U", "org.bukkit.event.entity.EntityDamageByEntityEvent"},
                {"handleItemHeld", "void", "U", "org.bukkit.event.player.PlayerItemHeldEvent"},
                {"handlePlayerItemConsume", "void", "U", "org.bukkit.event.player.PlayerItemConsumeEvent"},
                {"handlePlayerItemDamage", "void", "U", "org.bukkit.event.player.PlayerItemDamageEvent"},
                {"applyBurn", "void", "U", "org.bukkit.entity.LivingEntity", "long"},
                {"isHitscanTarget", "boolean", "P", "org.bukkit.entity.Entity"},
                {"tickWeaponItems", "void", "P"},
                {"handleReload", "void", "P", "org.bukkit.entity.Player", "io.github.zombiesaa.core.session.GamePlayer",
                        "io.github.zombiesaa.core.content.WeaponType"},
                {"reloadPitch", "float", "P", "io.github.zombiesaa.core.content.WeaponType"}
        };
        for (final Object[] entry : forwarders) {
            final String name = (String) entry[0];
            final String ret = (String) entry[1];
            final String vis = (String) entry[2];
            final Class<?>[] params = new Class<?>[entry.length - 3];
            for (int i = 3; i < entry.length; i++) {
                params[i - 3] = typeFor((String) entry[i]);
            }
            final Method method = declared(base, name, params);
            check(vis.equals("U") ? Modifier.isPublic(method.getModifiers()) : Modifier.isProtected(method.getModifiers()),
                    "RuntimeSupport." + name + " visibility " + vis);
            final Class<?> expectedReturn = switch (ret) {
                case "void" -> void.class;
                case "boolean" -> boolean.class;
                case "float" -> float.class;
                default -> load(ret);
            };
            eq(expectedReturn, method.getReturnType(), "RuntimeSupport." + name + " return type");
            final String target = (name.equals("isHitscanTarget") || name.equals("reloadPitch"))
                    ? "weaponFxService." : "weaponCombatService.";
            check(baseSource.contains(target + name + "("),
                    "RuntimeSupport." + name + " forwards to " + target + name);
        }
        check(baseSource.contains("public Map<UUID, TrackedZombie> zombies() {")
                        && baseSource.contains("return zombies;"),
                "RuntimeSupport implements zombies() with the one live map after R4-04 (WeaponCombat left the chain)");

        // --- GameManager: composes RuntimeSupport, creates the 3 services once in order, implements WeaponHost.
        check(gmSource.contains("public final class GameManager implements GameContext, AdminDebugHost, HudHost, MapHost, WeaponHost, M4Host {"),
                "GameManager declaration: implements GameContext, AdminDebugHost, HudHost, MapHost, WeaponHost; extends Object");
        check(gmSource.contains("private final RuntimeSupport support;"),
                "GameManager composes the single RuntimeSupport instance");
        final int superAt = gmSource.indexOf("        this.support = new RuntimeSupport(plugin, worldManager, this);");
        final int hudAt = gmSource.indexOf("        support.hudService = new HudService(this);");
        final int mapAt = gmSource.indexOf("        support.mapService = new MapService(this);");
        final int fxAt = gmSource.indexOf("        support.weaponFxService = new WeaponFxService(this);");
        final int skillAt = gmSource.indexOf("        support.weaponSkillService = new WeaponSkillService(this, support.weaponFxService);");
        final int combatAt = gmSource.indexOf("        support.weaponCombatService = new WeaponCombatService(this, support.weaponFxService, support.weaponSkillService);");
        final int debugAt = gmSource.indexOf("        this.adminDebugService = new AdminDebugService(this);");
        check(superAt >= 0 && hudAt > superAt && mapAt > hudAt, "GameManager initializes hudService then mapService after the RuntimeSupport composition object");
        check(fxAt > mapAt, "weaponFxService is initialized after mapService");
        check(skillAt > fxAt && combatAt > skillAt, "weaponSkillService then weaponCombatService are initialized in dependency order");
        check(debugAt > combatAt, "weapon services are live before adminDebugService");
        eq(1, countOccurrences(gmSource, "new WeaponFxService("), "GameManager creates exactly one WeaponFxService");
        eq(1, countOccurrences(gmSource, "new WeaponSkillService("), "GameManager creates exactly one WeaponSkillService");
        eq(1, countOccurrences(gmSource, "new WeaponCombatService("), "GameManager creates exactly one WeaponCombatService");
        for (final Method port : weaponHost.getDeclaredMethods()) {
            final Method impl = declared(gameManager, port.getName(), port.getParameterTypes());
            check(Modifier.isPublic(impl.getModifiers()) && !Modifier.isStatic(impl.getModifiers()),
                    "GameManager implements WeaponHost." + port.getName() + " as a public instance method");
            eq(gameManager, impl.getDeclaringClass(), "GameManager." + port.getName() + " is declared on GameManager");
            eq(port.getReturnType(), impl.getReturnType(), "GameManager." + port.getName() + " return type matches WeaponHost");
        }
        for (final String call : new String[]{
                "support.updateXpBar(player, gp, now);", "support.handleDoorClick(player, gp, door);",
                "support.applyKnockback(attacker, target, strength);",
                "fxOperations.tickRainbowArmor();", "return support.burnUntil;", "return support.internalDamageVictims;",
                "return support.activeBursts;", "return support.burstTasks;",
                "lifecycleOperations.damageZombieFromSession(target, attacker, amount);"}) {
            check(gmSource.contains(call), "GameManager WeaponHost delegate: " + call);
        }

        // Production-wide: one service set, no old weapon superclass, still one manager/runtime.
        int extendsWeaponCombat = 0;
        int extendsWeaponSkills = 0;
        int extendsWeaponEffects = 0;
        int newFx = 0;
        int newSkill = 0;
        int newCombat = 0;
        int newManager = 0;
        int newM4 = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                final String source = readSource(file);
                extendsWeaponCombat += countOccurrences(source, "extends WeaponCombat");
                extendsWeaponSkills += countOccurrences(source, "extends WeaponSkills");
                extendsWeaponEffects += countOccurrences(source, "extends WeaponEffects");
                newFx += countOccurrences(source, "new WeaponFxService(");
                newSkill += countOccurrences(source, "new WeaponSkillService(");
                newCombat += countOccurrences(source, "new WeaponCombatService(");
                newManager += countOccurrences(source, "new GameManager(");
                newM4 += countOccurrences(source, "new M4Runtime(");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root.toAbsolutePath() + " (" + ex.getMessage() + ")");
        }
        eq(0, extendsWeaponCombat, "no production class extends WeaponCombat any more");
        eq(0, extendsWeaponSkills, "no production class extends WeaponSkills any more");
        eq(0, extendsWeaponEffects, "no production class extends WeaponEffects any more");
        eq(1, newFx, "exactly one `new WeaponFxService(` (GameManager)");
        eq(1, newSkill, "exactly one `new WeaponSkillService(` (GameManager)");
        eq(1, newCombat, "exactly one `new WeaponCombatService(` (GameManager)");
        eq(1, newManager, "still exactly one `new GameManager(` call site in production");
        eq(1, newM4, "still exactly one `new M4Runtime(` call site in production");
    }

    // ------------------------------------------------- 3. pure static helpers unchanged

    private static void testStaticHelpers() {
        // WeaponEffects geometry helpers: zero radius/cone keeps the exact input vectors.
        final Location center = new Location(null, 1.0, 2.0, 3.0);
        final Location same = WeaponEffects.jitterLocation(center, 0.0);
        check(same.getX() == 1.0 && same.getY() == 2.0 && same.getZ() == 3.0,
                "WeaponEffects.jitterLocation(radius 0) returns the same point");
        final Vector aim = new Vector(0.0, 0.0, 1.0);
        final Vector straight = WeaponEffects.randomConeDirection(aim, 0.0);
        check(Math.abs(straight.getX()) < 1.0e-9 && Math.abs(straight.getY()) < 1.0e-9
                        && Math.abs(straight.getZ() - 1.0) < 1.0e-9,
                "WeaponEffects.randomConeDirection(cone 0) keeps the aim direction");

        // WeaponCombat static bar helpers: null-safe pure API used by RuntimeSelfTest.
        check(WeaponCombat.reloadBarDamage(null, 0.5) == 0, "WeaponCombat.reloadBarDamage(null) == 0");
        check(WeaponCombat.emptyMagazineBarDamage(null) == 0, "WeaponCombat.emptyMagazineBarDamage(null) == 0");
        check(WeaponCombat.weaponBarDamage(null, null, 0L, null) == 0,
                "WeaponCombat.weaponBarDamage(null type/state/item) == 0");
        check(WeaponCombat.weaponBarDamage(WeaponType.PISTOL, null, 0L, null) == 0,
                "WeaponCombat.weaponBarDamage(null state/item) == 0");
        check(WeaponCombat.currentItemDamage(null) == 0, "WeaponCombat.currentItemDamage(null) == 0");
        final Component ammoEn = WeaponCombat.outOfAmmoMessage();
        final Component ammoZh = WeaponCombat.outOfAmmoMessage("zh");
        check(ammoEn != null && ammoZh != null && !ammoEn.equals(ammoZh),
                "WeaponCombat.outOfAmmoMessage keeps EN/ZH localised factories");
        eq(ammoEn, WeaponCombat.outOfAmmoMessage("en"), "weapon out-of-ammo default == EN overload");

        // WeaponSkills static Lightning Rod message factories (EN/ZH localised).
        final Component strikeOne = WeaponSkills.lightningRodStrikeMessage(1, "Steve");
        final Component strikeMany = WeaponSkills.lightningRodStrikeMessage(3, null);
        final Component strikeZh = WeaponSkills.lightningRodStrikeMessage(3, null, "zh");
        check(strikeOne != null && strikeMany != null && !strikeMany.equals(strikeZh),
                "WeaponSkills.lightningRodStrikeMessage keeps single/multi + EN/ZH variants");
        eq(strikeMany, WeaponSkills.lightningRodStrikeMessage(3, null, "en"), "strike message default == EN overload");
    }

    // ------------------------------------------------- 4. independent construction

    private static void testIndependentConstruction() {
        final WeaponHost host = (WeaponHost) java.lang.reflect.Proxy.newProxyInstance(
                WeaponHost.class.getClassLoader(), new Class<?>[]{WeaponHost.class}, (proxy, method, args) -> {
                    final Class<?> returnType = method.getReturnType();
                    if (returnType == boolean.class) {
                        return false;
                    }
                    if (returnType == int.class) {
                        return 0;
                    }
                    if (returnType == long.class) {
                        return 0L;
                    }
                    if (returnType == double.class) {
                        return 0.0;
                    }
                    if (returnType == float.class) {
                        return 0.0f;
                    }
                    if (java.util.Map.class.isAssignableFrom(returnType)) {
                        return new java.util.HashMap<>();
                    }
                    if (java.util.Set.class.isAssignableFrom(returnType)) {
                        return new java.util.HashSet<>();
                    }
                    if (java.util.List.class.isAssignableFrom(returnType)) {
                        return new java.util.ArrayList<>();
                    }
                    return null;
                });
        final WeaponFxService fx = new WeaponFxService(host);
        final WeaponSkillService skill = new WeaponSkillService(host, fx);
        final WeaponCombatService combat = new WeaponCombatService(host, fx, skill);
        check(fx != null && skill != null && combat != null,
                "three weapon services construct independently with a stub WeaponHost");
        check(fx.fx(null) == null, "WeaponFxService.fx(null) == null");
        eq(WeaponFx.RELOAD_PITCH, fx.reloadPitch(null), "WeaponFxService.reloadPitch(null) falls back to the FX default");
        check(!fx.isHitscanTarget(null), "WeaponFxService.isHitscanTarget(null) == false");
        fx.spawnMuzzleEffect(null, null, null);
        fx.drawWeaponTracer(null, null, null, 0.0);
        fx.playHitSound(null, null, false);
        check(true, "FX helpers are safe no-ops with an empty stub host");
        check(combat.session() == null && combat.activeWorld() == null && combat.weaponItems() == null
                        && !combat.isCleaningUp(),
                "WeaponCombatService reads its WeaponContext state live from the host");
        check(combat.zombies() != null && combat.zombies().isEmpty(),
                "WeaponCombatService.zombies() delegates to the live host map");
    }

    public static void main(final String[] args) throws Exception {
        testInheritanceChain();
        testServiceStateOwnership();
        testStaticHelpers();
        testIndependentConstruction();
        testBulletBlockPassThrough();
        testPracticeDummyTargets();
        System.out.println("WEAPON_SERVICE_SELFTEST_PASS=" + passed);
    }

    /**
     * 2026-12-24: barrier + incomplete blocks are unconditionally shoot-through
     * (no map-door or barrier exemption, no pass-count budget). The private
     * trace is driven by a proxy World that returns 20 barrier hits before a
     * real blocking hit, so the old 12-pass cut-off would fail this test.
     */
    private static void testBulletBlockPassThrough() throws Exception {
        final Class<?> fxClass = load(WF);
        final Method ignoresBullet = declared(fxClass, "ignoresBullet", Material.class);
        ignoresBullet.setAccessible(true);
        check(Boolean.TRUE.equals(ignoresBullet.invoke(null, Material.BARRIER)),
                "BARRIER is bullet pass-through unconditionally");
        check(Boolean.TRUE.equals(ignoresBullet.invoke(null, Material.OAK_PLANKS)),
                "wooden planks remain bullet pass-through");
        check(Boolean.TRUE.equals(ignoresBullet.invoke(null, Material.OAK_SLAB)),
                "slabs remain bullet pass-through");
        check(Boolean.FALSE.equals(ignoresBullet.invoke(null, new Object[]{null})),
                "null material is not treated as pass-through");

        final List<RayTraceResult> hits = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            hits.add(new RayTraceResult(new Vector(0.5, 64.5, 1.0 + i),
                    fakeBlock(Material.BARRIER), BlockFace.NORTH));
        }
        // A null type stands in for a non-pass-through blocker: Material.isOccluding()
        // needs Paper's live registry, which is unavailable in this pure-JDK test.
        hits.add(new RayTraceResult(new Vector(0.5, 64.5, 21.0),
                fakeBlock(null), BlockFace.NORTH));
        final int[] rayCalls = {0};
        final World world = (World) java.lang.reflect.Proxy.newProxyInstance(
                World.class.getClassLoader(), new Class<?>[]{World.class}, (proxy, method, args) -> {
                    if (method.getName().equals("rayTraceBlocks")) {
                        final int index = rayCalls[0]++;
                        return index < hits.size() ? hits.get(index) : null;
                    }
                    return null;
                });
        final WeaponHost host = (WeaponHost) java.lang.reflect.Proxy.newProxyInstance(
                WeaponHost.class.getClassLoader(), new Class<?>[]{WeaponHost.class}, (proxy, method, args) -> {
                    if (method.getName().equals("activeWorld")) {
                        return world;
                    }
                    return null;
                });
        final WeaponFxService fx = new WeaponFxService(host);
        final Method trace = declared(fxClass, "traceOccludingBlock",
                Location.class, Vector.class, double.class);
        trace.setAccessible(true);
        final RayTraceResult result = (RayTraceResult) trace.invoke(fx,
                new Location(null, 0.5, 64.5, 0.5), new Vector(0.0, 0.0, 1.0), 30.0);
        check(result == hits.get(20) && result.getHitPosition().getZ() == 21.0,
                "20 consecutive BARRIER hits are skipped and the real blocker behind them is found");
        eq(21, rayCalls[0], "trace uses no 12-pass cap: it reaches the 21st block");
    }

    private static Block fakeBlock(final Material type) {
        return (Block) java.lang.reflect.Proxy.newProxyInstance(
                Block.class.getClassLoader(), new Class<?>[]{Block.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getType")) {
                        return type;
                    }
                    if (method.getName().equals("hashCode")) {
                        return System.identityHashCode(proxy);
                    }
                    if (method.getName().equals("equals")) {
                        return proxy == args[0];
                    }
                    if (method.getName().equals("toString")) {
                        return "FakeBlock(" + type + ")";
                    }
                    return null;
                });
    }

    /**
     * 2026-12-24 regression: the P4-04 extraction moved tracePellet into the
     * final WeaponFxService, so GameManager's old practice-dummy override of
     * isHitscanTarget stopped being called. Verify the new WeaponHost port
     * really lets a non-tracked Practice Dummy through while ordinary mobs
     * outside zombies() stay unshootable.
     */
    private static void testPracticeDummyTargets() {
        final java.util.UUID dummyId = java.util.UUID.fromString("00000000-0000-0000-0000-000000000001");
        final java.util.UUID mobId = java.util.UUID.fromString("00000000-0000-0000-0000-000000000002");
        final org.bukkit.entity.LivingEntity dummy = dummyProxy(dummyId, 20.0, "Practice Dummy");
        final org.bukkit.entity.LivingEntity strayMob = dummyProxy(mobId, 20.0, "Stray Zombie");
        final WeaponHost host = (WeaponHost) java.lang.reflect.Proxy.newProxyInstance(
                WeaponServiceSelfTest.class.getClassLoader(), new Class<?>[]{WeaponHost.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("isExtraWeaponTarget")) {
                        return args[0] == dummy;
                    }
                    if (method.getName().equals("extraWeaponTargets")) {
                        return List.of(dummy);
                    }
                    if (java.util.Map.class.isAssignableFrom(method.getReturnType())) {
                        return new java.util.HashMap<>();
                    }
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    return null;
                });
        final WeaponFxService fx = new WeaponFxService(host);
        check(fx.isHitscanTarget(dummy), "COUNTDOWN Practice Dummy passes WeaponFxService.isHitscanTarget");
        check(!fx.isHitscanTarget(strayMob), "untracked ordinary mob is still rejected by isHitscanTarget");
        check(!fx.isHitscanTarget(null), "null entity is still rejected by isHitscanTarget");
    }

    private static org.bukkit.entity.LivingEntity dummyProxy(final java.util.UUID id, final double health,
                                                             final String name) {
        return (org.bukkit.entity.LivingEntity) java.lang.reflect.Proxy.newProxyInstance(
                WeaponServiceSelfTest.class.getClassLoader(),
                new Class<?>[]{org.bukkit.entity.LivingEntity.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isValid" -> true;
                    case "isDead" -> false;
                    case "getHealth" -> health;
                    case "getUniqueId" -> id;
                    case "getName" -> name;
                    case "toString" -> name;
                    default -> null;
                });
    }
}
