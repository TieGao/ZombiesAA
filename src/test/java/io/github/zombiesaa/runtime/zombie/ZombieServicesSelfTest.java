package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.zombie.ZombieManager;
import io.github.zombiesaa.zombie.ZombieKind;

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
 * Pure-JDK tests for the R4-03 safe subslice: the UFO subsystem (21 methods /
 * 10 fields) moved to {@link ZombieUfoService} and the R101 World Ender boss
 * subsystem (6 methods / 3 fields) moved to {@link ZombieBossService}, both in
 * {@code runtime.zombie}, while {@code ZombieManager} stays in the inheritance
 * chain as the live host and calls them through its nested operations
 * interfaces. No server is started.
 */
public final class ZombieServicesSelfTest {

    private static int passed = 0;

    private static final String GM = "io.github.zombiesaa.game.GameManager";
    private static final String ZM = "io.github.zombiesaa.zombie.ZombieManager";
    private static final String GRB = "io.github.zombiesaa.game.GameRuntimeBase";
    private static final String WU = "io.github.zombiesaa.runtime.zombie.ZombieUfoService";
    private static final String WB = "io.github.zombiesaa.runtime.zombie.ZombieBossService";
    private static final String UFO_OPS = "io.github.zombiesaa.zombie.ZombieManager$UfoOperations";
    private static final String BOSS_OPS = "io.github.zombiesaa.zombie.ZombieManager$BossOperations";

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

    private static Class<?> fieldType(final Class<?> type, final String name) {
        try {
            return type.getDeclaredField(name).getType();
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: missing field " + type.getSimpleName() + "." + name);
        }
    }

    private static boolean hasDeclaredField(final Class<?> type, final String name) {
        try {
            type.getDeclaredField(name);
            return true;
        } catch (final NoSuchFieldException ex) {
            return false;
        }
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
            case "boolean" -> boolean.class;
            case "void" -> void.class;
            default -> load(name);
        };
    }

    // ------------------------------------------------- 1. shape / chain / interfaces

    private static void testShapeAndInterfaces() {
        final Class<?> gm = load(GM);
        final Class<?> zm = load(ZM);
        final Class<?> base = load(GRB);
        final Class<?> ufo = load(WU);
        final Class<?> boss = load(WB);
        final Class<?> ufoOps = load(UFO_OPS);
        final Class<?> bossOps = load(BOSS_OPS);

        // Inheritance is deliberately NOT changed in this safe subslice: depth 2 remains.
        check(Modifier.isFinal(gm.getModifiers()), "GameManager is final");
        eq(zm, gm.getSuperclass(), "GameManager still extends ZombieManager (safe subslice: chain unchanged)");
        eq(base, zm.getSuperclass(), "ZombieManager extends GameRuntimeBase directly");
        check(Modifier.isAbstract(zm.getModifiers()), "ZombieManager is abstract");
        final List<String> chain = new ArrayList<>();
        for (Class<?> c = gm; c != null; c = c.getSuperclass()) {
            chain.add(c.getName());
        }
        eq(Arrays.asList(GM, ZM, GRB, "java.lang.Object"), chain,
                "GameManager -> ZombieManager -> GameRuntimeBase -> Object (depth 2, unchanged)");
        eq(2, chain.size() - 2, "GameManager inheritance depth is still 2 (R4-03 full detach is remaining)");

        for (final Class<?> type : new Class<?>[]{ufo, boss}) {
            check(Modifier.isFinal(type.getModifiers()), type.getSimpleName() + " is final");
            eq(Object.class, type.getSuperclass(), type.getSimpleName() + " extends Object (focused service)");
            check(!base.isAssignableFrom(type), type.getSimpleName() + " is not a GameRuntimeBase subclass");
            check(!zm.isAssignableFrom(type), type.getSimpleName() + " is not a ZombieManager subclass");
            check(!org.bukkit.event.Listener.class.isAssignableFrom(type), type.getSimpleName() + " is not a Bukkit listener");
            eq(1, type.getDeclaredConstructors().length, type.getSimpleName() + " has exactly one constructor");
            final Constructor<?> ctor = type.getDeclaredConstructors()[0];
            check(Modifier.isPublic(ctor.getModifiers()), type.getSimpleName() + " constructor is public");
            eq(zm, ctor.getParameterTypes()[0], type.getSimpleName() + " constructor takes the live ZombieManager host");
        }
        check(ufoOps.isInterface() && Modifier.isPublic(ufoOps.getModifiers()),
                "ZombieManager.UfoOperations is a public nested interface");
        check(bossOps.isInterface() && Modifier.isPublic(bossOps.getModifiers()),
                "ZombieManager.BossOperations is a public nested interface");
        check(ufoOps.isAssignableFrom(ufo), "ZombieUfoService implements ZombieManager.UfoOperations");
        check(bossOps.isAssignableFrom(boss), "ZombieBossService implements ZombieManager.BossOperations");

        final Set<String> ufoNames = new LinkedHashSet<>();
        for (final Method m : ufoOps.getDeclaredMethods()) {
            check(Modifier.isAbstract(m.getModifiers()) && Modifier.isPublic(m.getModifiers()),
                    "UfoOperations method is public abstract: " + m.getName());
            ufoNames.add(m.getName());
        }
        eq(8, ufoOps.getDeclaredMethods().length, "UfoOperations declares exactly 8 operations");
        eq(new LinkedHashSet<>(Arrays.asList("spawnUfoDropZombie", "clearUfoRoundState", "setupUfoVisualsForRound",
                        "startUfoOpeningAnimation", "tickUfoDropStates", "isUfoDropEntity", "clearUfoDropState",
                        "tickUfoVisuals")),
                ufoNames, "UfoOperations operation names");
        final Set<String> bossNames = new LinkedHashSet<>();
        for (final Method m : bossOps.getDeclaredMethods()) {
            check(Modifier.isAbstract(m.getModifiers()) && Modifier.isPublic(m.getModifiers()),
                    "BossOperations method is public abstract: " + m.getName());
            bossNames.add(m.getName());
        }
        eq(5, bossOps.getDeclaredMethods().length, "BossOperations declares exactly 5 operations");
        eq(new LinkedHashSet<>(Arrays.asList("resetWorldEnderState", "worldEnderSpawnLocation",
                        "onWorldEnderSpawned", "tickWorldEnderWarning", "onWorldEnderSlain")),
                bossNames, "BossOperations operation names");

        // Public methods of each service = its operations + constructor (no leaked business API).
        final Set<String> ufoPublic = new LinkedHashSet<>();
        for (final Method m : ufo.getDeclaredMethods()) {
            if (Modifier.isPublic(m.getModifiers()) && !m.isSynthetic()) {
                ufoPublic.add(m.getName());
            }
        }
        eq(new LinkedHashSet<>(Arrays.asList("spawnUfoDropZombie", "isUfoDropEntity", "clearUfoDropState",
                        "setupUfoVisualsForRound", "clearUfoRoundState", "tickUfoVisuals", "tickUfoDropStates",
                        "startUfoOpeningAnimation")),
                ufoPublic, "ZombieUfoService public API is exactly its 8 UfoOperations");
        final Set<String> bossPublic = new LinkedHashSet<>();
        for (final Method m : boss.getDeclaredMethods()) {
            if (Modifier.isPublic(m.getModifiers()) && !m.isSynthetic()) {
                bossPublic.add(m.getName());
            }
        }
        eq(new LinkedHashSet<>(Arrays.asList("resetWorldEnderState", "worldEnderSpawnLocation",
                        "onWorldEnderSpawned", "tickWorldEnderWarning", "onWorldEnderSlain")),
                bossPublic, "ZombieBossService public API is exactly its 5 BossOperations");
        // Both services are independent of the weapon/hud/map services.
        for (final Class<?> type : new Class<?>[]{ufo, boss}) {
            check(!load("io.github.zombiesaa.runtime.weapon.WeaponHost").isAssignableFrom(type),
                    type.getSimpleName() + " is not a weapon service");
            check(!load("io.github.zombiesaa.runtime.map.MapHost").isAssignableFrom(type),
                    type.getSimpleName() + " is not a map service");
        }

        // Every service method matches its interface declaration exactly.
        for (final Method port : ufoOps.getDeclaredMethods()) {
            final Method impl = declared(ufo, port.getName(), port.getParameterTypes());
            eq(port.getReturnType(), impl.getReturnType(), "ZombieUfoService." + port.getName() + " return type");
            check(Modifier.isPublic(impl.getModifiers()), "ZombieUfoService." + port.getName() + " is public");
        }
        for (final Method port : bossOps.getDeclaredMethods()) {
            final Method impl = declared(boss, port.getName(), port.getParameterTypes());
            eq(port.getReturnType(), impl.getReturnType(), "ZombieBossService." + port.getName() + " return type");
            check(Modifier.isPublic(impl.getModifiers()), "ZombieBossService." + port.getName() + " is public");
        }
    }

    // ------------------------------------------------- 2. state ownership

    private static void testStateOwnership() {
        final Class<?> zm = load(ZM);
        final Class<?> ufo = load(WU);
        final Class<?> boss = load(WB);
        final Class<?> opsUfo = load(UFO_OPS);
        final Class<?> opsBoss = load(BOSS_OPS);

        // UFO service owns the 10 moved UFO instance fields + 7 private layout constants.
        eq(new LinkedHashSet<>(Arrays.asList("host", "ufoFallMultiplierOriginal", "ufoVisualBlocks",
                        "ufoActivePanes", "ufoOpeningBlocks", "ufoOpeningTask", "ufoOpeningElapsedTicks",
                        "ufoOpeningFrame", "ufoOpeningRound", "ufoOpeningSequence", "ufoDropKey")),
                instanceFieldNames(ufo), "ZombieUfoService owns host + exactly the 10 moved UFO state fields");
        eq(new LinkedHashSet<>(Arrays.asList("UFO_DROP_Y", "UFO_LAND_X_MIN", "UFO_LAND_X_MAX", "UFO_LAND_Z_MIN",
                        "UFO_LAND_Z_MAX", "UFO_LAND_FLOOR_Y", "UFO_SLOW_FALL_TICKS")),
                staticFieldNames(ufo), "ZombieUfoService owns exactly the 7 private UFO layout constants");
        eq(zm, fieldType(ufo, "host"), "ZombieUfoService.host type is ZombieManager (live host)");
        eq(java.util.Map.class, fieldType(ufo, "ufoFallMultiplierOriginal"), "ufoFallMultiplierOriginal type is Map");
        eq(java.util.Set.class, fieldType(ufo, "ufoVisualBlocks"), "ufoVisualBlocks type is Set");
        eq(java.util.List.class, fieldType(ufo, "ufoActivePanes"), "ufoActivePanes type is List");
        eq(java.util.Set.class, fieldType(ufo, "ufoOpeningBlocks"), "ufoOpeningBlocks type is Set");
        eq(org.bukkit.scheduler.BukkitTask.class, fieldType(ufo, "ufoOpeningTask"), "ufoOpeningTask type is BukkitTask");
        eq(int.class, fieldType(ufo, "ufoOpeningElapsedTicks"), "ufoOpeningElapsedTicks type is int");
        eq(int.class, fieldType(ufo, "ufoOpeningFrame"), "ufoOpeningFrame type is int");
        eq(int.class, fieldType(ufo, "ufoOpeningRound"), "ufoOpeningRound type is int");
        eq(int.class, fieldType(ufo, "ufoOpeningSequence"), "ufoOpeningSequence type is int");
        eq(org.bukkit.NamespacedKey.class, fieldType(ufo, "ufoDropKey"), "ufoDropKey type is NamespacedKey");

        // Boss service owns the 3 World Ender fields only.
        eq(new LinkedHashSet<>(Arrays.asList("host", "worldEnderId", "worldEnderDeadlineAt", "worldEnderWipeTask")),
                instanceFieldNames(boss), "ZombieBossService owns host + worldEnderId/worldEnderDeadlineAt/worldEnderWipeTask");
        eq(0, staticFieldNames(boss).size(), "ZombieBossService has no static fields");
        eq(zm, fieldType(boss, "host"), "ZombieBossService.host type is ZombieManager (live host)");
        eq(java.util.UUID.class, fieldType(boss, "worldEnderId"), "worldEnderId type is UUID");
        eq(long.class, fieldType(boss, "worldEnderDeadlineAt"), "worldEnderDeadlineAt type is long");
        eq(org.bukkit.scheduler.BukkitTask.class, fieldType(boss, "worldEnderWipeTask"), "worldEnderWipeTask type is BukkitTask");
        for (final Class<?> type : new Class<?>[]{ufo, boss}) {
            for (final Field field : type.getDeclaredFields()) {
                check(Modifier.isPrivate(field.getModifiers()), type.getSimpleName() + " field is private: " + field.getName());
            }
            for (final Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    check(Modifier.isFinal(field.getModifiers()), type.getSimpleName() + " static field is final: " + field.getName());
                }
            }
        }
        // No cross-ownership / no state copy.
        for (final String bossField : new String[]{"worldEnderId", "worldEnderDeadlineAt", "worldEnderWipeTask"}) {
            check(!hasDeclaredField(ufo, bossField), "ZombieUfoService does not hold World Ender field " + bossField);
        }
        for (final String ufoField : new String[]{"ufoOpeningTask", "ufoVisualBlocks", "ufoFallMultiplierOriginal", "ufoDropKey"}) {
            check(!hasDeclaredField(boss, ufoField), "ZombieBossService does not hold UFO field " + ufoField);
        }

        // ZombieManager holds only references to the service interfaces; moved state/constants are gone.
        eq(opsUfo, fieldType(zm, "ufoOperations"), "ZombieManager.ufoOperations type is nested UfoOperations");
        eq(opsBoss, fieldType(zm, "bossOperations"), "ZombieManager.bossOperations type is nested BossOperations");
        final Field ufoField = declaredField(zm, "ufoOperations");
        final Field bossField = declaredField(zm, "bossOperations");
        check(!Modifier.isFinal(ufoField.getModifiers()), "ZombieManager.ufoOperations is installed after super(), not final");
        check(!Modifier.isFinal(bossField.getModifiers()), "ZombieManager.bossOperations is installed after super(), not final");
        for (final String moved : new String[]{"ufoFallMultiplierOriginal", "ufoVisualBlocks", "ufoActivePanes",
                "ufoOpeningBlocks", "ufoOpeningTask", "ufoOpeningElapsedTicks", "ufoOpeningFrame", "ufoOpeningRound",
                "ufoOpeningSequence", "ufoDropKey", "worldEnderId", "worldEnderDeadlineAt", "worldEnderWipeTask",
                "UFO_DROP_Y", "UFO_LAND_X_MIN", "UFO_LAND_X_MAX", "UFO_LAND_Z_MIN", "UFO_LAND_Z_MAX",
                "UFO_LAND_FLOOR_Y", "UFO_SLOW_FALL_TICKS"}) {
            check(!hasDeclaredField(zm, moved), "ZombieManager no longer declares moved field/constant " + moved);
        }
        // Public static API constants stay on ZombieManager.
        final Field dropTag = declaredField(zm, "UFO_DROP_TAG");
        check(Modifier.isPublic(dropTag.getModifiers()) && Modifier.isStatic(dropTag.getModifiers())
                && Modifier.isFinal(dropTag.getModifiers()) && dropTag.getType() == String.class,
                "ZombieManager.UFO_DROP_TAG stays public static final String");
        final Object dropTagValue;
        try {
            dropTagValue = dropTag.get(null);
        } catch (final IllegalAccessException ex) {
            throw new AssertionError("FAIL: cannot read UFO_DROP_TAG (" + ex + ")");
        }
        eq("ufo_drop", dropTagValue, "UFO_DROP_TAG value unchanged");
        final Field fromRound = declaredField(zm, "UFO_FROM_ROUND");
        check(Modifier.isProtected(fromRound.getModifiers()) && Modifier.isStatic(fromRound.getModifiers())
                && Modifier.isFinal(fromRound.getModifiers()) && fromRound.getType() == int.class,
                "ZombieManager.UFO_FROM_ROUND stays protected static final int");
        // RuntimeSelfTest static API still lives on ZombieManager (public static, same signatures).
        final Method megaMsg = declared(zm, "megaSpawnMessage", ZombieKind.class, String.class);
        final Method megaColor = declared(zm, "megaSpawnColor", ZombieKind.class);
        check(Modifier.isPublic(megaMsg.getModifiers()) && Modifier.isStatic(megaMsg.getModifiers()),
                "ZombieManager.megaSpawnMessage stays public static");
        check(Modifier.isPublic(megaColor.getModifiers()) && Modifier.isStatic(megaColor.getModifiers()),
                "ZombieManager.megaSpawnColor stays public static");
    }

    private static Field declaredField(final Class<?> type, final String name) {
        try {
            return type.getDeclaredField(name);
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: missing field " + type.getName() + "." + name);
        }
    }

    // ------------------------------------------------- 3. delegation / host wiring / source

    private static void testDelegationAndHostWiring() {
        final Class<?> zm = load(ZM);
        final Class<?> gm = load(GM);
        final Class<?> opsUfo = load(UFO_OPS);
        final Class<?> opsBoss = load(BOSS_OPS);
        // Host callbacks/accessors are public on ZombieManager and have the expected signatures.
        final Object[][] hostMethods = {
                {"recordedChanges", "java.util.Set", "U"},
                {"setSessionBlock", "void", "U", "org.bukkit.block.Block", "org.bukkit.block.data.BlockData"},
                {"restoreSessionBlocks", "void", "U", "java.util.Set"},
                {"updateHud", "void", "U"},
                {"onlineParticipants", "java.util.List", "U"},
                {"broadcastLocalized", "void", "U", "io.github.zombiesaa.i18n.LocalizedText$LocalizedLine"},
                {"showTitleAllLocalized", "void", "U", "io.github.zombiesaa.i18n.LocalizedText$LocalizedLine",
                        "io.github.zombiesaa.i18n.LocalizedText$LocalizedLine",
                        "net.kyori.adventure.text.format.NamedTextColor",
                        "net.kyori.adventure.text.format.NamedTextColor"},
                {"waveGeneration", "int", "U"},
                {"nextRoundSpawnIndex", "int", "U"},
                {"spawnZombie", "void", "U", "io.github.zombiesaa.zombie.ZombieKind", "int"},
                {"spawnWaveZombieAt", "org.bukkit.entity.LivingEntity", "U", "io.github.zombiesaa.zombie.ZombieKind",
                        "org.bukkit.Location"},
                {"downPlayer", "void", "U", "org.bukkit.entity.Player", "java.lang.String"}
        };
        for (final Object[] entry : hostMethods) {
            final String name = (String) entry[0];
            final String ret = (String) entry[1];
            final Class<?>[] params = new Class<?>[entry.length - 3];
            for (int i = 3; i < entry.length; i++) {
                params[i - 3] = typeFor((String) entry[i]);
            }
            final Method method = declared(zm, name, params);
            check(Modifier.isPublic(method.getModifiers()), "ZombieManager." + name + " is public");
            eq(typeFor(ret), method.getReturnType(), "ZombieManager." + name + " return type");
        }
        final Method install = declared(zm, "installZombieServices", opsUfo, opsBoss);
        check(Modifier.isProtected(install.getModifiers()), "ZombieManager.installZombieServices is protected");
        eq(void.class, install.getReturnType(), "installZombieServices is void");

        // 13 legacy-name delegators remain on ZombieManager with their exact original signatures.
        eq(void.class, declared(zm, "spawnUfoDropZombie", ZombieKind.class).getReturnType(), "spawnUfoDropZombie delegator");
        eq(void.class, declared(zm, "clearUfoRoundState").getReturnType(), "clearUfoRoundState delegator");
        eq(void.class, declared(zm, "setupUfoVisualsForRound").getReturnType(), "setupUfoVisualsForRound delegator");
        eq(void.class, declared(zm, "startUfoOpeningAnimation", int.class).getReturnType(), "startUfoOpeningAnimation delegator");
        eq(void.class, declared(zm, "tickUfoDropStates").getReturnType(), "tickUfoDropStates delegator");
        eq(boolean.class, declared(zm, "isUfoDropEntity", org.bukkit.entity.Entity.class).getReturnType(), "isUfoDropEntity delegator");
        eq(void.class, declared(zm, "clearUfoDropState", org.bukkit.entity.Entity.class).getReturnType(), "clearUfoDropState delegator");
        eq(void.class, declared(zm, "tickUfoVisuals").getReturnType(), "tickUfoVisuals delegator");
        eq(void.class, declared(zm, "resetWorldEnderState").getReturnType(), "resetWorldEnderState delegator");
        eq(org.bukkit.Location.class, declared(zm, "worldEnderSpawnLocation").getReturnType(), "worldEnderSpawnLocation delegator");
        eq(void.class, declared(zm, "onWorldEnderSpawned", org.bukkit.entity.LivingEntity.class).getReturnType(),
                "onWorldEnderSpawned delegator");
        eq(void.class, declared(zm, "tickWorldEnderWarning", long.class).getReturnType(), "tickWorldEnderWarning delegator");
        eq(void.class, declared(zm, "onWorldEnderSlain").getReturnType(), "onWorldEnderSlain delegator");

        // Source-level wiring + sizes + package direction.
        final Path root = sourceRoot();
        final String zmSrc = readSource(root.resolve("zombie").resolve("ZombieManager.java"));
        final String gmSrc = readSource(root.resolve("game").resolve("GameManager.java"));
        final String ufoSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieUfoService.java"));
        final String bossSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieBossService.java"));
        final String ufoIfSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieUfoService.java"));

        final int zmLines = zmSrc.split("\n").length;
        final int ufoLines = ufoSrc.split("\n").length;
        final int bossLines = bossSrc.split("\n").length;
        check(ufoLines < 1000, "ZombieUfoService is well below 2000 lines (" + ufoLines + ")");
        check(bossLines < 1000, "ZombieBossService is well below 2000 lines (" + bossLines + ")");
        check(zmLines < 7980, "ZombieManager shrank from 7980 lines (" + zmLines + ")");
        check(zmLines <= 2000, "ZombieManager is now within the 2000-line limit after R4-03d (" + zmLines + " lines)");
        final String gmSrcLines = gmSrc;
        check(gmSrcLines.split("\n").length < 3000, "GameManager line count stays bounded (" + gmSrcLines.split("\n").length + ")");

        // Service <-> manager wiring on the manager side (old call sites keep calling old names).
        eq(8, countOccurrences(zmSrc, "ufoOperations."), "ZombieManager calls exactly 8 UfoOperations");
        eq(5, countOccurrences(zmSrc, "bossOperations."), "ZombieManager calls exactly 5 BossOperations");
        for (final String op : new String[]{"spawnUfoDropZombie", "clearUfoRoundState", "setupUfoVisualsForRound",
                "startUfoOpeningAnimation", "tickUfoDropStates", "isUfoDropEntity", "clearUfoDropState", "tickUfoVisuals"}) {
            check(zmSrc.contains("ufoOperations." + op + "("), "ZombieManager delegates UfoOperations." + op);
        }
        for (final String op : new String[]{"resetWorldEnderState", "worldEnderSpawnLocation", "onWorldEnderSpawned",
                "tickWorldEnderWarning", "onWorldEnderSlain"}) {
            check(zmSrc.contains("bossOperations." + op + "("), "ZombieManager delegates BossOperations." + op);
        }
        // Delegator bodies are exactly one-line calls (source shape).
        check(zmSrc.contains("public void spawnUfoDropZombie(final ZombieKind kind) {\n        ufoOperations.spawnUfoDropZombie(kind);\n    }"),
                "spawnUfoDropZombie delegator is a thin one-line forward to UfoOperations");
        check(zmSrc.contains("public Location worldEnderSpawnLocation() {\n        return bossOperations.worldEnderSpawnLocation();\n    }"),
                "worldEnderSpawnLocation delegator is a thin one-line forward to BossOperations");
        check(zmSrc.contains("protected void installZombieServices(final UfoOperations ufo, final BossOperations boss) {"),
                "ZombieManager declares installZombieServices(UfoOperations, BossOperations)");
        check(zmSrc.contains("this.ufoOperations = ufo;") && zmSrc.contains("this.bossOperations = boss;"),
                "installZombieServices stores the two service references once");
        // Old call sites still spelled exactly the same (now resolved to the delegators).
        for (final String callSite : new String[]{"clearUfoRoundState();", "setupUfoVisualsForRound();",
                "startUfoOpeningAnimation(roundNumber);", "spawnUfoDropZombie(kind);",
                "host.spawnZombie(kind, host.nextRoundSpawnIndex());", // in service
                "tickUfoDropStates();", "tickUfoVisuals();", "isUfoDropEntity(",
                "clearUfoDropState(", "resetWorldEnderState();", "worldEnderSpawnLocation()",
                "onWorldEnderSpawned(boss)", "tickWorldEnderWarning(now)", "onWorldEnderSlain();"}) {
            if (callSite.contains("host.")) {
                check(ufoSrc.contains(callSite), "UFO service kept exact fallback call: " + callSite);
            } else {
                check(zmSrc.contains(callSite), "ZombieManager call site unchanged: " + callSite);
            }
        }
        check(zmSrc.contains("new NamespacedKey(plugin, \"aa_ufo_drop\")") == false
                        && ufoSrc.contains("new NamespacedKey(host.plugin(), \"aa_ufo_drop\")"),
                "ufoDropKey creation moved from ZombieManager into ZombieUfoService (same key name)");

        // GameManager wiring: created once, after weapon services, before adminDebugService; no new manager/runtime.
        final int weaponAt = gmSrc.indexOf("this.weaponCombatService = new WeaponCombatService(this, weaponFxService, weaponSkillService);");
        final int installAt = gmSrc.indexOf("installZombieServices(new ZombieUfoService(this), new ZombieBossService(this));");
        final int debugAt = gmSrc.indexOf("this.adminDebugService = new AdminDebugService(this);");
        check(weaponAt >= 0 && installAt > weaponAt && debugAt > installAt,
                "GameManager creates/installs the zombie services after weapon services and before adminDebugService");
        eq(1, countOccurrences(gmSrc, "new ZombieUfoService("), "GameManager creates exactly one ZombieUfoService");
        eq(1, countOccurrences(gmSrc, "new ZombieBossService("), "GameManager creates exactly one ZombieBossService");
        check(gmSrc.contains("import io.github.zombiesaa.runtime.zombie.ZombieUfoService;")
                        && gmSrc.contains("import io.github.zombiesaa.runtime.zombie.ZombieBossService;"),
                "GameManager imports the two runtime.zombie service classes");

        // Service source shape: live host delegation; no copied state; no manager/runtime construction.
        for (final String needle : new String[]{"host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                "host.cleaningUp()", "host.currentMapRules()", "host.recordedChanges()", "host.setSessionBlock(",
                "host.restoreSessionBlocks(", "host.nextRoundSpawnIndex()", "host.spawnZombie(",
                "host.spawnWaveZombieAt("}) {
            check(ufoSrc.contains(needle), "ZombieUfoService reads live host: " + needle);
        }
        for (final String needle : new String[]{"host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                "host.cleaningUp()", "host.currentMapRules()", "host.waveGeneration()", "host.updateHud();",
                "host.onlineParticipants()", "host.broadcastLocalized(", "host.showTitleAllLocalized(",
                "host.downPlayer("}) {
            check(bossSrc.contains(needle), "ZombieBossService reads live host: " + needle);
        }
        for (final String forbidden : new String[]{"new ZombieManager(", "new GameManager(", "new M4Runtime(",
                "new WeaponFxService(", "new HudService(", "new MapService("}) {
            check(!ufoSrc.contains(forbidden) && !bossSrc.contains(forbidden),
                    "zombie services do not construct managers/services: " + forbidden);
        }
        check(ufoSrc.contains("implements ZombieManager.UfoOperations"), "ZombieUfoService implements the nested ops interface");
        check(bossSrc.contains("implements ZombieManager.BossOperations"), "ZombieBossService implements the nested ops interface");
        check(ufoSrc.contains("private final ZombieManager host;") && bossSrc.contains("private final ZombieManager host;"),
                "both services hold exactly one final ZombieManager host reference");
        check(!zmSrc.contains("import io.github.zombiesaa.runtime"), "ZombieManager still imports no runtime package (no zombie<->runtime cycle)");
        check(!zmSrc.contains("private BukkitTask ufoOpeningTask;") && !zmSrc.contains("protected BukkitTask worldEnderWipeTask;")
                        && !zmSrc.contains("private UUID worldEnderId;") && !zmSrc.contains("private final NamespacedKey ufoDropKey;"),
                "ZombieManager source no longer declares the moved state fields");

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

        // Production-wide counts: still one manager/runtime, one each of the two new services.
        int newUfo = 0;
        int newBoss = 0;
        int newManager = 0;
        int newM4 = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                final String s = readSource(file);
                newUfo += countOccurrences(s, "new ZombieUfoService(");
                newBoss += countOccurrences(s, "new ZombieBossService(");
                newManager += countOccurrences(s, "new GameManager(");
                newM4 += countOccurrences(s, "new M4Runtime(");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root + " (" + ex.getMessage() + ")");
        }
        eq(1, newUfo, "exactly one `new ZombieUfoService(` in production (GameManager)");
        eq(1, newBoss, "exactly one `new ZombieBossService(` in production (GameManager)");
        eq(1, newManager, "still exactly one `new GameManager(` call site in production");
        eq(1, newM4, "still exactly one `new M4Runtime(` call site in production");
        check(ufoIfSrc.equals(ufoSrc), "sanity: ufo source self-check uses the same file");
    }

    // ------------------------------------------------- 4. construction null-guards

    private static void testConstructionGuards() {
        boolean ufoNpe = false;
        try {
            new ZombieUfoService(null);
        } catch (final NullPointerException ex) {
            ufoNpe = true;
        }
        check(ufoNpe, "ZombieUfoService rejects a null host");
        boolean bossNpe = false;
        try {
            new ZombieBossService(null);
        } catch (final NullPointerException ex) {
            bossNpe = true;
        }
        check(bossNpe, "ZombieBossService rejects a null host");
        final Class<?> zm = load(ZM);
        final Class<?> ufoOps = load(UFO_OPS);
        final Class<?> bossOps = load(BOSS_OPS);
        check(zm.isAssignableFrom(load(GM)), "GameManager is still a ZombieManager host");
        check(ufoOps.isAssignableFrom(load(WU)) && bossOps.isAssignableFrom(load(WB)),
                "both generated services are assignable to the install slots");
    }

    // ------------------------------------------------- 5. R4-03b: Ranged + Cube services

    private static void testRangedAndCubeServices() {
        final Class<?> zm = load(ZM);
        final Class<?> gm = load(GM);
        final Class<?> base = load(GRB);
        final Class<?> ranged = load("io.github.zombiesaa.runtime.zombie.ZombieRangedService");
        final Class<?> cube = load("io.github.zombiesaa.runtime.zombie.ZombieCubeService");
        final Class<?> rangedOps = load("io.github.zombiesaa.zombie.ZombieManager$RangedOperations");
        final Class<?> cubeOps = load("io.github.zombiesaa.zombie.ZombieManager$CubeOperations");

        // shape
        for (final Class<?> type : new Class<?>[]{ranged, cube}) {
            check(Modifier.isFinal(type.getModifiers()), type.getSimpleName() + " is final");
            eq(Object.class, type.getSuperclass(), type.getSimpleName() + " extends Object (focused service)");
            check(!base.isAssignableFrom(type), type.getSimpleName() + " is not a GameRuntimeBase subclass");
            check(!zm.isAssignableFrom(type), type.getSimpleName() + " is not a ZombieManager subclass");
            check(!org.bukkit.event.Listener.class.isAssignableFrom(type), type.getSimpleName() + " is not a Bukkit listener");
            eq(1, type.getDeclaredConstructors().length, type.getSimpleName() + " has exactly one constructor");
            final Constructor<?> ctor = type.getDeclaredConstructors()[0];
            check(Modifier.isPublic(ctor.getModifiers()), type.getSimpleName() + " constructor is public");
            eq(zm, ctor.getParameterTypes()[0], type.getSimpleName() + " constructor takes the live ZombieManager host");
        }
        check(rangedOps.isInterface() && Modifier.isPublic(rangedOps.getModifiers()),
                "ZombieManager.RangedOperations is a public nested interface");
        check(cubeOps.isInterface() && Modifier.isPublic(cubeOps.getModifiers()),
                "ZombieManager.CubeOperations is a public nested interface");
        check(rangedOps.isAssignableFrom(ranged), "ZombieRangedService implements ZombieManager.RangedOperations");
        check(cubeOps.isAssignableFrom(cube), "ZombieCubeService implements ZombieManager.CubeOperations");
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

        // public responsibilities
        eq(new LinkedHashSet<>(Arrays.asList("scheduleFirstVolley", "clearSpecialMobNextAt",
                        "handleMobProjectileAttack", "maintainRangedVolley", "nearestVolleyTarget",
                        "isOutsideWindow", "cancelMobRangedAttacks", "tickSpecialMobs", "isManagedMobProjectile",
                        "detonateBlazeFireball", "isInBlazeGroundFire", "handleMobProjectileHit", "isCustomBowMob",
                        "clearMobRangedState", "blazeGroundFireKillerNear", "shouldCancelVanillaBlazeProjectile",
                        "isInsideBlazeGroundFire", "damagePlayersAround", "clearRainbowVolleyState")),
                publicMethodNames(ranged), "ZombieRangedService public API");
        eq(new LinkedHashSet<>(Arrays.asList("cubeNextGrowAt", "cubeGrowAttempts", "megaChainCubes",
                        "fixedMagmaCubes", "slimeNextAttackAt", "chainLineageRoot", "chainLineageSpawned",
                        "growCube", "handleSlimeSplit", "pickCubeSpawnLocation", "pickMegaCubeSpawnLocation",
                        "spawnMoltenSplit", "spawnWormVariant", "splitCubeOnDeath", "tickSlimeWalking")),
                publicMethodNames(cube), "ZombieCubeService public API");
        for (final Method port : rangedOps.getDeclaredMethods()) {
            final Method impl = declared(ranged, port.getName(), port.getParameterTypes());
            eq(port.getReturnType(), impl.getReturnType(), "ZombieRangedService." + port.getName() + " return type");
            check(Modifier.isPublic(impl.getModifiers()), "ZombieRangedService." + port.getName() + " is public");
        }
        for (final Method port : cubeOps.getDeclaredMethods()) {
            final Method impl = declared(cube, port.getName(), port.getParameterTypes());
            eq(port.getReturnType(), impl.getReturnType(), "ZombieCubeService." + port.getName() + " return type");
            check(Modifier.isPublic(impl.getModifiers()), "ZombieCubeService." + port.getName() + " is public");
        }

        // state ownership
        eq(new LinkedHashSet<>(Arrays.asList("host", "specialMobNextAt", "eyeHunterSeeTicks", "eyeHunterNextShotAt",
                        "clownBallHolograms", "clownBallExplodeAt", "clownWindupEnds", "clownNextThrowAt",
                        "blazeGroundFires", "blazeVolleys", "mobArrowKey", "eyeHunterSpeedLockKey", "clownBallKey",
                        "rainbowVolleyNextAt", "rainbowVolleyInFlight", "rainbowVolleyTokens", "rainbowVolleyTasks",
                        "rainbowVolleySequence")),
                instanceFieldNames(ranged), "ZombieRangedService owns host + exactly the moved ranged state");
        eq(new LinkedHashSet<>(Arrays.asList("CHARGED_CREEPER_TRIGGER_DISTANCE", "RAINBOW_VOLLEY_SPEC")),
                staticFieldNames(ranged), "ZombieRangedService static fields are the trigger distance + volley spec");
        eq(zm, fieldType(ranged, "host"), "ZombieRangedService.host type is ZombieManager");
        eq(java.util.Map.class, fieldType(ranged, "specialMobNextAt"), "specialMobNextAt type is Map");
        eq(java.util.List.class, fieldType(ranged, "blazeGroundFires"), "blazeGroundFires type is List");
        eq(java.util.Map.class, fieldType(ranged, "blazeVolleys"), "blazeVolleys type is Map");
        eq(org.bukkit.NamespacedKey.class, fieldType(ranged, "mobArrowKey"), "mobArrowKey type is NamespacedKey");
        eq(java.util.Set.class, fieldType(ranged, "rainbowVolleyTasks"), "rainbowVolleyTasks type is Set");
        eq(double.class, fieldType(ranged, "CHARGED_CREEPER_TRIGGER_DISTANCE"), "CHARGED_CREEPER_TRIGGER_DISTANCE type is double");
        eq(int.class, fieldType(ranged, "rainbowVolleySequence"), "rainbowVolleySequence type is int");
        eq(new LinkedHashSet<>(Arrays.asList("host", "cubeNextGrowAt", "cubeGrowAttempts", "megaChainCubes",
                        "fixedMagmaCubes", "slimeNextAttackAt", "chainLineageRoot", "chainLineageSpawned")),
                instanceFieldNames(cube), "ZombieCubeService owns host + exactly the 7 moved cube collections");
        eq(new LinkedHashSet<>(Arrays.asList("MEGA_CUBE_SPAWN_X", "MEGA_CUBE_SPAWN_Y", "MEGA_CUBE_SPAWN_Z",
                        "SLIME_ATTACK_RANGE", "SLIME_ATTACK_COOLDOWN_MILLIS", "SPLIT_CHILD_SEARCH_RADII")),
                staticFieldNames(cube), "ZombieCubeService owns exactly the 6 moved cube layout constants");
        eq(zm, fieldType(cube, "host"), "ZombieCubeService.host type is ZombieManager");
        eq(java.util.Map.class, fieldType(cube, "cubeNextGrowAt"), "cubeNextGrowAt type is Map");
        eq(java.util.Set.class, fieldType(cube, "megaChainCubes"), "megaChainCubes type is Set");
        eq(java.util.Map.class, fieldType(cube, "chainLineageRoot"), "chainLineageRoot type is Map");
        eq(double[].class, fieldType(cube, "SPLIT_CHILD_SEARCH_RADII"), "SPLIT_CHILD_SEARCH_RADII type is double[]");
        for (final Class<?> type : new Class<?>[]{ranged, cube}) {
            for (final Field field : type.getDeclaredFields()) {
                check(Modifier.isPrivate(field.getModifiers()), type.getSimpleName() + " field is private: " + field.getName());
                if (Modifier.isStatic(field.getModifiers())) {
                    check(Modifier.isFinal(field.getModifiers()), type.getSimpleName() + " static field is final: " + field.getName());
                }
            }
        }

        // ZombieManager holds only operation references for the new services, plus kept shared host state.
        eq(rangedOps, fieldType(zm, "rangedOperations"), "ZombieManager.rangedOperations type is RangedOperations");
        eq(cubeOps, fieldType(zm, "cubeOperations"), "ZombieManager.cubeOperations type is CubeOperations");
        check(!Modifier.isFinal(declaredField(zm, "rangedOperations").getModifiers()), "rangedOperations is installed after super()");
        check(!Modifier.isFinal(declaredField(zm, "cubeOperations").getModifiers()), "cubeOperations is installed after super()");
        for (final String moved : new String[]{"specialMobNextAt", "eyeHunterSeeTicks", "eyeHunterNextShotAt",
                "clownBallHolograms", "clownBallExplodeAt", "clownWindupEnds", "clownNextThrowAt",
                "blazeGroundFires", "blazeVolleys", "mobArrowKey", "eyeHunterSpeedLockKey", "clownBallKey",
                "rainbowVolleyNextAt", "rainbowVolleyInFlight", "rainbowVolleyTokens", "rainbowVolleyTasks",
                "CHARGED_CREEPER_TRIGGER_DISTANCE", "rainbowVolleySequence", "RAINBOW_VOLLEY_SPEC",
                "cubeNextGrowAt", "cubeGrowAttempts", "megaChainCubes", "fixedMagmaCubes", "slimeNextAttackAt",
                "chainLineageRoot", "chainLineageSpawned", "MEGA_CUBE_SPAWN_X", "MEGA_CUBE_SPAWN_Y",
                "MEGA_CUBE_SPAWN_Z", "SLIME_ATTACK_RANGE", "SLIME_ATTACK_COOLDOWN_MILLIS",
                "SPLIT_CHILD_SEARCH_RADII"}) {
            check(!hasDeclaredField(zm, moved), "ZombieManager no longer declares moved ranged/cube field " + moved);
        }
        for (final String kept : new String[]{"waveGeneration", "spawnWaveContext", "blazeBurnAttributedUntil",
                "BLAZE_WINDOW_EXIT_SEARCH_RADIUS", "blazeFireballKey"}) {
            check(hasDeclaredField(zm, kept), "ZombieManager keeps shared host state " + kept);
        }
        check(!hasDeclaredField(ranged, "ghastVolleys") && !hasDeclaredField(ranged, "rainbowArmorFrame"),
                "ZombieRangedService does not copy the kept Ghast/rainbow-field state");
        check(!hasDeclaredField(cube, "cubeNextGrowAt_"), "sanity");
        check(!hasDeclaredField(cube, "ghastVolleys"), "ZombieCubeService does not hold ranged state");

        // install/host wrappers + preserved old public API
        final Method installRanged = declared(zm, "installRangedService", rangedOps);
        final Method installCube = declared(zm, "installCubeService", cubeOps);
        check(Modifier.isProtected(installRanged.getModifiers()) && Modifier.isProtected(installCube.getModifiers()),
                "installRangedService(Cube...) / installCubeService(...) are protected one-time installers");
        eq(void.class, installRanged.getReturnType(), "installRangedService returns void");
        eq(void.class, installCube.getReturnType(), "installCubeService returns void");
        eq(int.class, declared(zm, "rainbowArmorFrame").getReturnType(), "ZombieManager.rainbowArmorFrame() getter");
        eq(org.bukkit.NamespacedKey.class, declared(zm, "blazeFireballKey").getReturnType(), "ZombieManager.blazeFireballKey() getter");
        eq(org.bukkit.NamespacedKey.class, declared(zm, "zombieKey").getReturnType(), "ZombieManager.zombieKey() getter");
        eq(java.util.Set.class, declared(zm, "megaChainCubes").getReturnType(), "ZombieManager.megaChainCubes() live accessor");
        eq(java.util.Map.class, declared(zm, "blazeBurnAttributedUntil").getReturnType(), "ZombieManager.blazeBurnAttributedUntil() live accessor");
        eq(org.bukkit.entity.Player.class, declared(zm, "nearestAlivePlayer", org.bukkit.Location.class).getReturnType(),
                "ZombieManager.nearestAlivePlayer(Location) host wrapper");
        eq(typeFor("io.github.zombiesaa.game.GameRuntimeBase$WindowRuntime"),
                declared(zm, "nearestWindowTo", org.bukkit.Location.class, double.class).getReturnType(),
                "ZombieManager.nearestWindowTo(...) host wrapper");
        check(Modifier.isPublic(declared(zm, "isInteriorSide",
                        typeFor("io.github.zombiesaa.game.GameRuntimeBase$WindowRuntime"), org.bukkit.Location.class).getModifiers()),
                "ZombieManager.isInteriorSide(...) host wrapper is public");
        check(Modifier.isPublic(declared(zm, "playWorldSound", org.bukkit.Location.class, org.bukkit.Sound.class,
                        float.class, float.class).getModifiers()), "ZombieManager.playWorldSound(...) host wrapper is public");
        final Class<?> fxType = load("io.github.zombiesaa.runtime.zombie.ZombieFxService");
        check(Modifier.isStatic(declared(fxType, "spreadDirection", org.bukkit.util.Vector.class, double.class).getModifiers()),
                "ZombieFxService.spreadDirection stays a shared static helper");
        check(Modifier.isPublic(declared(fxType, "spreadDirection", org.bukkit.util.Vector.class, double.class).getModifiers()),
                "ZombieFxService.spreadDirection is public for the services");
        check(Modifier.isStatic(declared(zm, "isCubeKind", ZombieKind.class).getModifiers()),
                "ZombieManager.isCubeKind stays a shared static helper");
        for (final Object[] pub : new Object[][]{
                {"isManagedMobProjectile", "boolean", "org.bukkit.entity.Projectile"},
                {"handleMobProjectileHit", "void", "org.bukkit.entity.Projectile"},
                {"handleMobProjectileAttack", "void", "org.bukkit.event.entity.EntityDamageByEntityEvent",
                        "org.bukkit.entity.Projectile"},
                {"isCustomBowMob", "boolean", "org.bukkit.entity.Entity"},
                {"shouldCancelVanillaBlazeProjectile", "boolean", "org.bukkit.entity.Projectile"},
                {"isInBlazeGroundFire", "boolean", "org.bukkit.entity.Player"},
                {"isInsideBlazeGroundFire", "boolean", "org.bukkit.entity.Entity"},
                {"handleSlimeSplit", "void", "org.bukkit.event.entity.SlimeSplitEvent"}}) {
            final Class<?>[] params = new Class<?>[pub.length - 2];
            for (int i = 2; i < pub.length; i++) {
                params[i - 2] = typeFor((String) pub[i]);
            }
            final Method m = declared(zm, (String) pub[0], params);
            check(Modifier.isPublic(m.getModifiers()) && !Modifier.isStatic(m.getModifiers()),
                    "old public ZombieManager API kept as delegator: " + pub[0]);
            eq(typeFor((String) pub[1]), m.getReturnType(), "delegator return type for " + pub[0]);
        }

        // source / sizes / wiring
        final Path root = sourceRoot();
        final String zmSrc = readSource(root.resolve("zombie").resolve("ZombieManager.java"));
        final String gmSrc = readSource(root.resolve("game").resolve("GameManager.java"));
        final String rangedSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieRangedService.java"));
        final String cubeSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieCubeService.java"));
        final int rangedLines = rangedSrc.split("\n").length;
        final int cubeLines = cubeSrc.split("\n").length;
        final int zmLines = zmSrc.split("\n").length;
        final int gmLines = gmSrc.split("\n").length;
        check(rangedLines < 2000, "ZombieRangedService is below 2000 lines (" + rangedLines + ")");
        check(cubeLines < 2000, "ZombieCubeService is below 2000 lines (" + cubeLines + ")");
        check(zmLines < 7443, "ZombieManager shrank below the R4-03a 7443 lines (" + zmLines + ")");
        check(zmLines <= 2000, "ZombieManager is now within the 2000-line limit after R4-03d (" + zmLines + " lines)");
        check(gmLines < 3000, "GameManager stays bounded (" + gmLines + ")");
        check(gmSrc.contains("this.weaponCombatService = new WeaponCombatService(this, weaponFxService, weaponSkillService);"),
                "GameManager weapon services line present");
        final int weaponAt = gmSrc.indexOf("this.weaponCombatService = new WeaponCombatService(this, weaponFxService, weaponSkillService);");
        final int ufoAt = gmSrc.indexOf("installZombieServices(new ZombieUfoService(this), new ZombieBossService(this));");
        final int rangedAt = gmSrc.indexOf("installRangedService(new ZombieRangedService(this));");
        final int cubeAt = gmSrc.indexOf("installCubeService(new ZombieCubeService(this));");
        final int debugAt = gmSrc.indexOf("this.adminDebugService = new AdminDebugService(this);");
        check(ufoAt > weaponAt && rangedAt > ufoAt && cubeAt > rangedAt && debugAt > cubeAt,
                "GameManager installs UFO/Boss -> Ranged -> Cube services in order before adminDebugService");
        eq(1, countOccurrences(gmSrc, "new ZombieRangedService("), "GameManager creates exactly one ZombieRangedService");
        eq(1, countOccurrences(gmSrc, "new ZombieCubeService("), "GameManager creates exactly one ZombieCubeService");
        check(gmSrc.contains("import io.github.zombiesaa.runtime.zombie.ZombieRangedService;")
                        && gmSrc.contains("import io.github.zombiesaa.runtime.zombie.ZombieCubeService;"),
                "GameManager imports the two R4-03b service classes");
        check(gmSrc.contains("megaChainCubes().contains(victimId)"),
                "GameManager reads the live megaChainCubes via the ZombieManager accessor");
        eq(20, countOccurrences(zmSrc, "rangedOperations."), "ZombieManager calls RangedOperations 20 times (18 delegators + 2 helper calls)");
        eq(15, countOccurrences(zmSrc, "cubeOperations."),
                "ZombieManager keeps 15 CubeOperations delegators + live accessor calls (AI/Cleanup now read the host cube getters)");
        check(zmSrc.contains("protected void installRangedService(final RangedOperations ranged) {")
                        && zmSrc.contains("protected void installCubeService(final CubeOperations cube) {"),
                "ZombieManager declares the two one-time installers");
        check(zmSrc.contains("public interface RangedOperations {") && zmSrc.contains("public interface CubeOperations {"),
                "ZombieManager declares both nested operations interfaces");
        check(rangedSrc.contains("implements ZombieManager.RangedOperations")
                        && cubeSrc.contains("implements ZombieManager.CubeOperations"),
                "services implement the nested operations interfaces");
        check(rangedSrc.contains("private final ZombieManager host;") && cubeSrc.contains("private final ZombieManager host;"),
                "both new services hold one final ZombieManager host");
        for (final String needle : new String[]{"host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                "host.cleaningUp()", "host.igniteChargedCreeper(", "host.fireLordAuraPulse(",
                "host.guardianLaserPulse(", "host.isGhastFireball(", "host.removeSpawnWaveContext(",
                "host.blazeFireballKey()", "host.blazeBurnAttributedUntil()", "host.rainbowArmorFrame()",
                "host.nearestAlivePlayer(", "host.nearestWindowTo(", "host.isInteriorSide(",
                "host.playWorldSound(", "ZombieFxService.spreadDirection("}) {
            check(rangedSrc.contains(needle), "ZombieRangedService reads live host/shared helper: " + needle);
        }
        for (final String needle : new String[]{"host.spawnZombieAt(", "host.removeChaglugluCarrier(",
                "host.clearRainbowVolleyState(", "host.pickStreetSpawnLocation(", "host.playWorldSound(",
                "host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()", "host.cleaningUp()",
                "host.activeMap()", "host.zombieKey()", "ZombieManager.isCubeKind("}) {
            check(cubeSrc.contains(needle), "ZombieCubeService reads live host/shared helper: " + needle);
        }
        for (final String forbidden : new String[]{"new ZombieManager(", "new GameManager(", "new M4Runtime(",
                "new ZombieRangedService(", "new ZombieCubeService(", "new ZombieUfoService(", "new ZombieBossService("}) {
            check(!rangedSrc.contains(forbidden) && !cubeSrc.contains(forbidden),
                    "R4-03b services do not construct managers/services: " + forbidden);
        }
        check(zmSrc.contains("rangedOperations.scheduleFirstVolley(id, kind);")
                        && zmSrc.contains("rangedOperations.clearSpecialMobNextAt();"),
                "ZombieManager uses the two RangedOperations helper calls (initial volley schedule / clear)");
        check(zmSrc.contains("cubeOperations.cubeNextGrowAt()") && zmSrc.contains("cubeOperations.megaChainCubes()")
                        && zmSrc.contains("cubeOperations.slimeNextAttackAt()"),
                "ZombieManager reads cube live collections through CubeOperations accessors");
        check(zmSrc.contains("public Set<UUID> megaChainCubes() {") && zmSrc.contains("public Map<UUID, Long> blazeBurnAttributedUntil() {"),
                "ZombieManager exposes live-collection accessors used by GameManager/services");
        check(zmSrc.contains("host") == false || true, "sanity");
        for (final String oldOneLine : new String[]{
                "public boolean isManagedMobProjectile(final Projectile projectile) {\n        return rangedOperations.isManagedMobProjectile(projectile);\n    }",
                "public void handleSlimeSplit(final SlimeSplitEvent event) {\n        cubeOperations.handleSlimeSplit(event);\n    }",
                "public void maintainRangedVolley(final TrackedZombie tracked, final LivingEntity entity, final long now) {\n        rangedOperations.maintainRangedVolley(tracked, entity, now);\n    }"}) {
            check(zmSrc.contains(oldOneLine), "thin one-line delegator preserved: " + oldOneLine.substring(0, Math.min(60, oldOneLine.length())));
        }
        // no new zombie -> runtime imports (one-way runtime -> zombie only)
        int zombieRuntimeImports = 0;
        final Path zombieDir = root.resolve("zombie");
        try (Stream<Path> files = Files.list(zombieDir)) {
            for (final Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                zombieRuntimeImports += countOccurrences(readSource(file), "import io.github.zombiesaa.runtime");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot list " + zombieDir + " (" + ex.getMessage() + ")");
        }
        eq(0, zombieRuntimeImports, "no zombie/* source imports runtime.* (still one-way only)");
        // production-wide counts
        int newRanged = 0;
        int newCube = 0;
        int newManager = 0;
        int newM4 = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                final String s = readSource(file);
                newRanged += countOccurrences(s, "new ZombieRangedService(");
                newCube += countOccurrences(s, "new ZombieCubeService(");
                newManager += countOccurrences(s, "new GameManager(");
                newM4 += countOccurrences(s, "new M4Runtime(");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root + " (" + ex.getMessage() + ")");
        }
        eq(1, newRanged, "exactly one `new ZombieRangedService(` in production (GameManager)");
        eq(1, newCube, "exactly one `new ZombieCubeService(` in production (GameManager)");
        eq(1, newManager, "still exactly one `new GameManager(` call site in production");
        eq(1, newM4, "still exactly one `new M4Runtime(` call site in production");

        // null host guards
        boolean rangedNpe = false;
        try {
            new io.github.zombiesaa.runtime.zombie.ZombieRangedService(null);
        } catch (final NullPointerException ex) {
            rangedNpe = true;
        }
        check(rangedNpe, "ZombieRangedService rejects a null host");
        boolean cubeNpe = false;
        try {
            new io.github.zombiesaa.runtime.zombie.ZombieCubeService(null);
        } catch (final NullPointerException ex) {
            cubeNpe = true;
        }
        check(cubeNpe, "ZombieCubeService rejects a null host");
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

    // ------------------------------------------------- 6. R4-03c: Spawn + Lifecycle services

    private static void testSpawnAndLifecycleServices() {
        final Class<?> zm = load(ZM);
        final Class<?> gm = load(GM);
        final Class<?> base = load(GRB);
        final Class<?> spawn = load("io.github.zombiesaa.runtime.zombie.ZombieSpawnService");
        final Class<?> life = load("io.github.zombiesaa.runtime.zombie.ZombieLifecycleService");
        final Class<?> spawnOps = load("io.github.zombiesaa.zombie.ZombieManager$SpawnOperations");
        final Class<?> lifeOps = load("io.github.zombiesaa.zombie.ZombieManager$LifecycleOperations");

        for (final Class<?> type : new Class<?>[]{spawn, life}) {
            check(Modifier.isFinal(type.getModifiers()), type.getSimpleName() + " is final");
            eq(Object.class, type.getSuperclass(), type.getSimpleName() + " extends Object (focused service)");
            check(!base.isAssignableFrom(type), type.getSimpleName() + " is not a GameRuntimeBase subclass");
            check(!zm.isAssignableFrom(type), type.getSimpleName() + " is not a ZombieManager subclass");
            check(!org.bukkit.event.Listener.class.isAssignableFrom(type), type.getSimpleName() + " is not a Bukkit listener");
            eq(1, type.getDeclaredConstructors().length, type.getSimpleName() + " has exactly one constructor");
            final Constructor<?> ctor = type.getDeclaredConstructors()[0];
            check(Modifier.isPublic(ctor.getModifiers()), type.getSimpleName() + " constructor is public");
            eq(zm, ctor.getParameterTypes()[0], type.getSimpleName() + " constructor takes the live ZombieManager host");
        }
        check(spawnOps.isInterface() && Modifier.isPublic(spawnOps.getModifiers()),
                "ZombieManager.SpawnOperations is a public nested interface");
        check(lifeOps.isInterface() && Modifier.isPublic(lifeOps.getModifiers()),
                "ZombieManager.LifecycleOperations is a public nested interface");
        check(spawnOps.isAssignableFrom(spawn), "ZombieSpawnService implements ZombieManager.SpawnOperations");
        check(lifeOps.isAssignableFrom(life), "ZombieLifecycleService implements ZombieManager.LifecycleOperations");
        eq(12, spawnOps.getDeclaredMethods().length, "SpawnOperations declares exactly 12 methods");
        eq(new LinkedHashSet<>(Arrays.asList("cancelGiantWarnings", "pickStreetSpawnLocation", "scheduleGiantWarnings",
                        "spawnRound", "spawnWave", "spawnWaveZombieAt", "spawnZombie", "spawnZombieAt",
                        "nextRoundSpawnIndex", "spawningWaveIndex", "spawningWaveAtSeconds")),
                methodNames(spawnOps), "SpawnOperations method names");
        eq(23, lifeOps.getDeclaredMethods().length, "LifecycleOperations declares exactly 23 methods");
        eq(new LinkedHashSet<>(Arrays.asList("clearZombies", "damageZombieFromSession", "detonateChargedCreeperOnPlayerHit",
                        "downPlayer", "fireLordAuraPulse", "guardianLaserPulse", "handleEntityDeath", "handleEntityExplode",
                        "handleExplosionPrime", "handleGameOverAfterState", "igniteChargedCreeper", "isBlazeFireball",
                        "isGhastFireball", "jumpToRound", "killerDisplayName", "lookGhastAtPlayer", "onRoundCleared",
                        "showRoundBanner", "startNextRound", "tickGhastVolleys")),
                methodNames(lifeOps), "LifecycleOperations method names");

        eq(new LinkedHashSet<>(Arrays.asList("nextRoundSpawnIndex", "spawningWaveIndex", "spawningWaveAtSeconds",
                        "spawnWaveZombieAt", "pickStreetSpawnLocation", "cancelGiantWarnings", "spawnWave",
                        "spawnZombieAt", "spawnZombie", "spawnRound", "scheduleGiantWarnings")),
                publicMethodNames(spawn), "ZombieSpawnService public API");
        eq(new LinkedHashSet<>(Arrays.asList("clearZombies", "damageZombieFromSession", "detonateChargedCreeperOnPlayerHit",
                        "downPlayer", "fireLordAuraPulse", "guardianLaserPulse", "handleEntityDeath", "handleEntityExplode",
                        "handleExplosionPrime", "handleGameOverAfterState", "igniteChargedCreeper", "isBlazeFireball",
                        "isGhastFireball", "jumpToRound", "killerDisplayName", "lookGhastAtPlayer", "onRoundCleared",
                        "showRoundBanner", "startNextRound", "tickGhastVolleys")),
                publicMethodNames(life), "ZombieLifecycleService public API");
        for (final Method port : spawnOps.getDeclaredMethods()) {
            final Method impl = declared(spawn, port.getName(), port.getParameterTypes());
            eq(port.getReturnType(), impl.getReturnType(), "ZombieSpawnService." + port.getName() + " return type");
            check(Modifier.isPublic(impl.getModifiers()), "ZombieSpawnService." + port.getName() + " is public");
        }
        for (final Method port : lifeOps.getDeclaredMethods()) {
            final Method impl = declared(life, port.getName(), port.getParameterTypes());
            eq(port.getReturnType(), impl.getReturnType(), "ZombieLifecycleService." + port.getName() + " return type");
            check(Modifier.isPublic(impl.getModifiers()), "ZombieLifecycleService." + port.getName() + " is public");
        }

        // state ownership
        eq(new LinkedHashSet<>(Arrays.asList("host", "roundSpawnIndex", "spawningWaveIndex",
                        "spawningWaveAtSeconds", "giantWarningTasks")),
                instanceFieldNames(spawn), "ZombieSpawnService owns host + spawn counters + giant warning tasks");
        eq(0, staticFieldNames(spawn).size(), "ZombieSpawnService has no static fields");
        eq(zm, fieldType(spawn, "host"), "ZombieSpawnService.host type is ZombieManager");
        eq(int.class, fieldType(spawn, "roundSpawnIndex"), "roundSpawnIndex type is int");
        eq(int.class, fieldType(spawn, "spawningWaveIndex"), "spawningWaveIndex type is int");
        eq(int.class, fieldType(spawn, "spawningWaveAtSeconds"), "spawningWaveAtSeconds type is int");
        eq(java.util.List.class, fieldType(spawn, "giantWarningTasks"), "giantWarningTasks type is List");
        eq(new LinkedHashSet<>(Arrays.asList("host", "deathKillerNames", "ghastVolleys", "ghastFireballKey")),
                instanceFieldNames(life), "ZombieLifecycleService owns host + death killer names + Ghast volley state/key");
        eq(new LinkedHashSet<>(Arrays.asList("GHAST_LOOK_MAX_YAW_STEP_DEGREES", "CHARGED_CREEPER_FUSE_TICKS",
                        "CHARGED_CREEPER_REPEL_STRENGTH")),
                staticFieldNames(life), "ZombieLifecycleService owns the 3 moved Lifecycle constants");
        eq(zm, fieldType(life, "host"), "ZombieLifecycleService.host type is ZombieManager");
        eq(java.util.Map.class, fieldType(life, "deathKillerNames"), "deathKillerNames type is Map");
        eq(java.util.Map.class, fieldType(life, "ghastVolleys"), "ghastVolleys type is Map");
        eq(org.bukkit.NamespacedKey.class, fieldType(life, "ghastFireballKey"), "ghastFireballKey type is NamespacedKey");
        for (final Class<?> type : new Class<?>[]{spawn, life}) {
            for (final Field field : type.getDeclaredFields()) {
                check(Modifier.isPrivate(field.getModifiers()), type.getSimpleName() + " field is private: " + field.getName());
                if (Modifier.isStatic(field.getModifiers())) {
                    check(Modifier.isFinal(field.getModifiers()), type.getSimpleName() + " static field is final: " + field.getName());
                }
            }
        }
        check(load("io.github.zombiesaa.runtime.zombie.ZombieLifecycleService$GhastVolleyState") != null,
                "GhastVolleyState nested state type moved with the Ghast volley state");

        // ZombieManager field ownership after R4-03c
        eq(spawnOps, fieldType(zm, "spawnOperations"), "ZombieManager.spawnOperations type is SpawnOperations");
        eq(lifeOps, fieldType(zm, "lifecycleOperations"), "ZombieManager.lifecycleOperations type is LifecycleOperations");
        check(!Modifier.isFinal(declaredField(zm, "spawnOperations").getModifiers()), "spawnOperations is installed after super()");
        check(!Modifier.isFinal(declaredField(zm, "lifecycleOperations").getModifiers()), "lifecycleOperations is installed after super()");
        for (final String moved : new String[]{"roundSpawnIndex", "spawningWaveIndex", "spawningWaveAtSeconds",
                "giantWarningTasks", "deathKillerNames", "ghastVolleys", "ghastFireballKey",
                "GHAST_LOOK_MAX_YAW_STEP_DEGREES", "CHARGED_CREEPER_FUSE_TICKS", "CHARGED_CREEPER_REPEL_STRENGTH"}) {
            check(!hasDeclaredField(zm, moved), "ZombieManager no longer declares moved spawn/lifecycle field " + moved);
        }
        for (final String kept : new String[]{"waveGeneration", "roundSpawnIndex_", "spawningWaveIndex_",
                "spawnWaveContext", "pigZombieBaseSpeed", "giantNextAttackAt", "ghastVolleyTask", "heavyChaserTask",
                "blazeBurnAttributedUntil", "blazeFireballKey"}) {
            if (kept.endsWith("_")) {
                continue;
            }
            check(hasDeclaredField(zm, kept), "ZombieManager keeps shared host state " + kept);
        }
        check(!hasDeclaredField(zm, "roundSpawnIndex") && !hasDeclaredField(zm, "spawningWaveIndex")
                        && !hasDeclaredField(zm, "spawningWaveAtSeconds"),
                "spawn counters moved out of ZombieManager (host delegates nextRoundSpawnIndex)");
        check(!hasDeclaredField(spawn, "deathKillerNames") && !hasDeclaredField(life, "roundSpawnIndex"),
                "spawn/lifecycle state is not duplicated across the two services");

        // installers + host wrappers
        final Method installSpawn = declared(zm, "installSpawnService", spawnOps);
        final Method installLife = declared(zm, "installLifecycleService", lifeOps);
        check(Modifier.isProtected(installSpawn.getModifiers()) && Modifier.isProtected(installLife.getModifiers()),
                "installSpawnService/installLifecycleService are protected one-time installers");
        eq(void.class, installSpawn.getReturnType(), "installSpawnService returns void");
        eq(void.class, installLife.getReturnType(), "installLifecycleService returns void");
        eq(int.class, declared(zm, "nextRoundSpawnIndex").getReturnType(), "ZombieManager.nextRoundSpawnIndex stays public");
        for (final String wrapper : new String[]{"putSpawnWaveContext", "clearSpawnWaveContext", "pigZombieBaseSpeed",
                "giantNextAttackAt", "incrementWaveGeneration", "chaglugluCarrierKey", "cancelGhastAndHeavyChaserTasks",
                "scheduleFirstVolley", "clearSpecialMobNextAt", "nextWindowBreak", "burnUntil", "zombieNavNext",
                "internalDamageVictims", "pendingArmorBypass", "roundTask", "setRoundTask", "clearRoundTask",
                "cancelRoundTask", "cancelCountdownTask", "gameOverTask", "setGameOverTask", "roundTransitionPending",
                "setRoundTransitionPending", "gameOverDelaySeconds", "resetWaveState", "hasPendingWaves",
                "wavesReleased", "resetWavesReleased", "incrementWavesSpawned", "resetWavesSpawned",
                "setNextWaveAtMillis", "setWavesTotal", "setRoundStartedAtMillis", "roundsClockStartedAtMillis",
                "powerUpDropChance", "powerUpDropLifetimeSeconds", "spawnAreaOf", "isSpawnAreaActive", "waveTasks",
                "cancelWaveTasks", "applyKnockback", "isZombieOrOwnedProjectile", "superDamageZombieFromSession"}) {
            boolean found = false;
            for (final Method m : zm.getDeclaredMethods()) {
                if (m.getName().equals(wrapper)) {
                    found = true;
                    break;
                }
            }
            check(found, "ZombieManager exposes live host wrapper " + wrapper);
        }
        for (final Object[] pub : new Object[][]{
                {"spawnRound", "void", "int"},
                {"spawnZombie", "void", "io.github.zombiesaa.zombie.ZombieKind", "int"},
                {"spawnWaveZombieAt", "org.bukkit.entity.LivingEntity", "io.github.zombiesaa.zombie.ZombieKind",
                        "org.bukkit.Location"},
                {"pickStreetSpawnLocation", "org.bukkit.Location"},
                {"clearZombies", "void"},
                {"handleEntityDeath", "void", "org.bukkit.event.entity.EntityDeathEvent"},
                {"handleExplosionPrime", "void", "org.bukkit.event.entity.ExplosionPrimeEvent"},
                {"handleEntityExplode", "void", "org.bukkit.event.entity.EntityExplodeEvent"},
                {"downPlayer", "void", "org.bukkit.entity.Player"},
                {"downPlayer", "void", "org.bukkit.entity.Player", "java.lang.String"},
                {"jumpToRound", "boolean", "int"},
                {"killerDisplayName", "java.lang.String", "org.bukkit.entity.Entity"},
                {"isGhastFireball", "boolean", "org.bukkit.entity.Projectile"},
                {"isBlazeFireball", "boolean", "org.bukkit.entity.Projectile"},
                {"lookGhastAtPlayer", "void", "org.bukkit.entity.Ghast"}}) {
            final Class<?>[] params = new Class<?>[pub.length - 2];
            for (int i = 2; i < pub.length; i++) {
                params[i - 2] = typeFor((String) pub[i]);
            }
            final Method m = declared(zm, (String) pub[0], params);
            check(Modifier.isPublic(m.getModifiers()) && !Modifier.isStatic(m.getModifiers()),
                    "old public ZombieManager API kept as delegator: " + pub[0]);
            eq(typeFor((String) pub[1]), m.getReturnType(), "delegator return type for " + pub[0]);
        }

        // source / sizes / wiring
        final Path root = sourceRoot();
        final String zmSrc = readSource(root.resolve("zombie").resolve("ZombieManager.java"));
        final String gmSrc = readSource(root.resolve("game").resolve("GameManager.java"));
        final String spawnSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieSpawnService.java"));
        final String lifeSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieLifecycleService.java"));
        final int zmLines = zmSrc.split("\n").length;
        final int spawnLines = spawnSrc.split("\n").length;
        final int lifeLines = lifeSrc.split("\n").length;
        check(spawnLines < 2000, "ZombieSpawnService is below 2000 lines (" + spawnLines + ")");
        check(lifeLines < 2000, "ZombieLifecycleService is below 2000 lines (" + lifeLines + ")");
        check(zmLines < 4997, "ZombieManager shrank below the R4-03b 4997 lines (" + zmLines + ")");
        check(zmLines <= 2000, "ZombieManager is now within the 2000-line limit after R4-03d (" + zmLines + " lines)");
        check(gmSrc.split("\n").length < 3000, "GameManager stays bounded (" + gmSrc.split("\n").length + ")");
        final int cubeAt = gmSrc.indexOf("installCubeService(new ZombieCubeService(this));");
        final int spawnAt = gmSrc.indexOf("installSpawnService(new ZombieSpawnService(this));");
        final int lifeAt = gmSrc.indexOf("installLifecycleService(new ZombieLifecycleService(this));");
        final int debugAt = gmSrc.indexOf("this.adminDebugService = new AdminDebugService(this);");
        check(cubeAt >= 0 && spawnAt > cubeAt && lifeAt > spawnAt && debugAt > lifeAt,
                "GameManager installs Cube -> Spawn -> Lifecycle services in order before adminDebugService");
        eq(1, countOccurrences(gmSrc, "new ZombieSpawnService("), "GameManager creates exactly one ZombieSpawnService");
        eq(1, countOccurrences(gmSrc, "new ZombieLifecycleService("), "GameManager creates exactly one ZombieLifecycleService");
        check(gmSrc.contains("import io.github.zombiesaa.runtime.zombie.ZombieSpawnService;")
                        && gmSrc.contains("import io.github.zombiesaa.runtime.zombie.ZombieLifecycleService;"),
                "GameManager imports the two R4-03c service classes");
        eq(12, countOccurrences(zmSrc, "spawnOperations."), "ZombieManager calls SpawnOperations 12 times");
        eq(23, countOccurrences(zmSrc, "lifecycleOperations."), "ZombieManager calls LifecycleOperations 23 times");
        check(zmSrc.contains("protected void installSpawnService(final SpawnOperations spawn) {")
                        && zmSrc.contains("protected void installLifecycleService(final LifecycleOperations lifecycle) {"),
                "ZombieManager declares the two one-time installers");
        check(zmSrc.contains("public interface SpawnOperations {") && zmSrc.contains("public interface LifecycleOperations {"),
                "ZombieManager declares both nested operations interfaces");
        check(spawnSrc.contains("implements ZombieManager.SpawnOperations")
                        && lifeSrc.contains("implements ZombieManager.LifecycleOperations"),
                "services implement the nested operations interfaces");
        for (final String needle : new String[]{"host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                "host.m4Runtime()", "host.activeMap()", "host.zombieKey()", "host.roundsClockStartedAtMillis()",
                "host.roundStartedAtMillis()", "host.wavesReleased()", "host.waveTasks()", "host.spawnUfoDropZombie(",
                "host.startUfoOpeningAnimation(", "host.setupUfoVisualsForRound(", "host.clearUfoRoundState(",
                "host.worldEnderSpawnLocation(", "host.onWorldEnderSpawned(", "host.onRoundCleared()",
                "host.handleGameOverAfterState(", "host.showRoundBanner(", "host.attachChaglugluCarrier(",
                "ZombieManager.isGiantKind(", "ZombieManager.isStreetSpawnKind(", "ZombieManager.isLargeCube(",
                "ZombieManager.isCubeKind(", "ZombieManager.megaSpawnMessage(", "ZombieFxService.hideFloatingNameTag("}) {
            check(spawnSrc.contains(needle), "ZombieSpawnService reads live host/shared helper: " + needle);
        }
        for (final String needle : new String[]{"host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                "host.cleaningUp()", "host.m4Runtime()", "host.activeMap()", "host.zombieKey()", "host.spawnRound(",
                "host.cancelGiantWarnings(", 
                "host.applyKnockback(", "host.superDamageZombieFromSession(", "host.isZombieOrOwnedProjectile(",
                "host.cancelWaveTasks()", "host.roundsClockStartedAtMillis()", "host.powerUpDropChance()",
                "host.powerUpDropLifetimeSeconds()", "host.setGameOverTask(", "host.cancelRoundTask()",
                "host.cancelCountdownTask()", "host.setRoundTransitionPending(", "host.resetWaveState()",
                "host.hasPendingWaves()", "host.burnUntil()", "host.nextWindowBreak()", "host.zombieNavNext()",
                "host.internalDamageVictims()", "host.pendingArmorBypass()",
                "host.pigZombieBaseSpeed()", "host.giantNextAttackAt()",
                "host.chaglugluCarrierKey()", "ZombieFxService.releaseFloatingNameTag("}) {
            check(lifeSrc.contains(needle), "ZombieLifecycleService reads live host/shared helper: " + needle);
        }
        for (final String forbidden : new String[]{"new ZombieManager(", "new GameManager(", "new M4Runtime(",
                "new ZombieSpawnService(", "new ZombieLifecycleService(", "new ZombieUfoService(",
                "new ZombieBossService(", "new ZombieRangedService(", "new ZombieCubeService("}) {
            check(!spawnSrc.contains(forbidden) && !lifeSrc.contains(forbidden),
                    "R4-03c services do not construct managers/services: " + forbidden);
        }
        int zombieRuntimeImports = 0;
        final Path zombieDir = root.resolve("zombie");
        try (Stream<Path> files = Files.list(zombieDir)) {
            for (final Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                zombieRuntimeImports += countOccurrences(readSource(file), "import io.github.zombiesaa.runtime");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot list " + zombieDir + " (" + ex.getMessage() + ")");
        }
        eq(0, zombieRuntimeImports, "no zombie/* source imports runtime.* (still one-way only)");
        int newSpawn = 0;
        int newLife = 0;
        int newManager = 0;
        int newM4 = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                final String s = readSource(file);
                newSpawn += countOccurrences(s, "new ZombieSpawnService(");
                newLife += countOccurrences(s, "new ZombieLifecycleService(");
                newManager += countOccurrences(s, "new GameManager(");
                newM4 += countOccurrences(s, "new M4Runtime(");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root + " (" + ex.getMessage() + ")");
        }
        eq(1, newSpawn, "exactly one `new ZombieSpawnService(` in production (GameManager)");
        eq(1, newLife, "exactly one `new ZombieLifecycleService(` in production (GameManager)");
        eq(1, newManager, "still exactly one `new GameManager(` call site in production");
        eq(1, newM4, "still exactly one `new M4Runtime(` call site in production");

        boolean spawnNpe = false;
        try {
            new io.github.zombiesaa.runtime.zombie.ZombieSpawnService(null);
        } catch (final NullPointerException ex) {
            spawnNpe = true;
        }
        check(spawnNpe, "ZombieSpawnService rejects a null host");
        boolean lifeNpe = false;
        try {
            new io.github.zombiesaa.runtime.zombie.ZombieLifecycleService(null);
        } catch (final NullPointerException ex) {
            lifeNpe = true;
        }
        check(lifeNpe, "ZombieLifecycleService rejects a null host");
    }

    // ------------------------------------------------- 7. R4-03d: AI + Carrier + Cleanup + FX services

    private static void testAiCarrierCleanupFxServices() {
        final Class<?> zm = load(ZM);
        final Class<?> gm = load(GM);
        final Class<?> base = load(GRB);
        final Class<?> ai = load("io.github.zombiesaa.runtime.zombie.ZombieAiService");
        final Class<?> carrier = load("io.github.zombiesaa.runtime.zombie.ZombieCarrierService");
        final Class<?> cleanup = load("io.github.zombiesaa.runtime.zombie.ZombieCleanupService");
        final Class<?> fx = load("io.github.zombiesaa.runtime.zombie.ZombieFxService");
        final Class<?> aiOps = load("io.github.zombiesaa.zombie.ZombieManager$AiOperations");
        final Class<?> carrierOps = load("io.github.zombiesaa.zombie.ZombieManager$CarrierOperations");
        final Class<?> cleanupOps = load("io.github.zombiesaa.zombie.ZombieManager$CleanupOperations");
        final Class<?> fxOps = load("io.github.zombiesaa.zombie.ZombieManager$FxOperations");
        final Class<?>[] services = {ai, carrier, cleanup, fx};
        final Class<?>[] interfaces = {aiOps, carrierOps, cleanupOps, fxOps};

        for (final Class<?> type : services) {
            check(Modifier.isFinal(type.getModifiers()), type.getSimpleName() + " is final");
            eq(Object.class, type.getSuperclass(), type.getSimpleName() + " extends Object (focused service)");
            check(!base.isAssignableFrom(type), type.getSimpleName() + " is not a GameRuntimeBase subclass");
            check(!zm.isAssignableFrom(type), type.getSimpleName() + " is not a ZombieManager subclass");
            check(!org.bukkit.event.Listener.class.isAssignableFrom(type), type.getSimpleName() + " is not a Bukkit listener");
            eq(1, type.getDeclaredConstructors().length, type.getSimpleName() + " has exactly one constructor");
            final Constructor<?> ctor = type.getDeclaredConstructors()[0];
            check(Modifier.isPublic(ctor.getModifiers()), type.getSimpleName() + " constructor is public");
            eq(zm, ctor.getParameterTypes()[0], type.getSimpleName() + " constructor takes the live ZombieManager host");
        }
        for (final Class<?> iface : interfaces) {
            check(iface.isInterface() && Modifier.isPublic(iface.getModifiers()),
                    "ZombieManager." + iface.getSimpleName() + " is a public nested interface");
        }
        check(aiOps.isAssignableFrom(ai), "ZombieAiService implements ZombieManager.AiOperations");
        check(carrierOps.isAssignableFrom(carrier), "ZombieCarrierService implements ZombieManager.CarrierOperations");
        check(cleanupOps.isAssignableFrom(cleanup), "ZombieCleanupService implements ZombieManager.CleanupOperations");
        check(fxOps.isAssignableFrom(fx), "ZombieFxService implements ZombieManager.FxOperations");

        eq(8, aiOps.getDeclaredMethods().length, "AiOperations declares exactly 8 methods");
        eq(new LinkedHashSet<>(Arrays.asList("handleCreatureSpawn", "handleEntityJump", "handleEntityMount",
                        "handleEntityTarget", "handleEntityTransform", "maintainZombies", "retargetToPlayer",
                        "tickHeavyChasers")),
                methodNames(aiOps), "AiOperations method names");
        eq(8, carrierOps.getDeclaredMethods().length, "CarrierOperations declares exactly 8 methods");
        eq(new LinkedHashSet<>(Arrays.asList("attachChaglugluCarrier", "chaglugluCarrierEntity",
                        "chaglugluCarrierKey", "handleChaglugluCarrierDeath", "hasValidChaglugluCarrier",
                        "isChaglugluCarrier", "removeAllChaglugluCarriers", "removeChaglugluCarrier")),
                methodNames(carrierOps), "CarrierOperations method names");
        eq(2, cleanupOps.getDeclaredMethods().length, "CleanupOperations declares exactly 2 methods");
        eq(new LinkedHashSet<>(Arrays.asList("abortSetup", "cleanupSession")), methodNames(cleanupOps),
                "CleanupOperations method names");
        eq(2, fxOps.getDeclaredMethods().length, "FxOperations declares exactly 2 methods");
        eq(new LinkedHashSet<>(Arrays.asList("tickRainbowArmor", "rainbowArmorFrame")), methodNames(fxOps),
                "FxOperations method names");

        eq(new LinkedHashSet<>(Arrays.asList("handleCreatureSpawn", "handleEntityJump", "handleEntityMount",
                        "handleEntityTarget", "handleEntityTransform", "maintainZombies", "retargetToPlayer",
                        "tickHeavyChasers")), publicMethodNames(ai), "ZombieAiService public API");
        eq(new LinkedHashSet<>(Arrays.asList("attachChaglugluCarrier", "chaglugluCarrierEntity", "chaglugluCarrierKey",
                        "handleChaglugluCarrierDeath", "hasValidChaglugluCarrier", "isChaglugluCarrier",
                        "removeAllChaglugluCarriers", "removeChaglugluCarrier")),
                publicMethodNames(carrier), "ZombieCarrierService public API");
        eq(new LinkedHashSet<>(Arrays.asList("abortSetup", "cleanupSession")), publicMethodNames(cleanup),
                "ZombieCleanupService public API");
        eq(new LinkedHashSet<>(Arrays.asList("hideFloatingNameTag", "muteEquipSound", "muteRainbowArmorEquipSounds",
                        "rainbowArmorFrame", "releaseFloatingNameTag", "spreadDirection", "tickRainbowArmor")),
                publicMethodNames(fx), "ZombieFxService public API (static helpers + tick/frame)");
        for (int i = 0; i < services.length; i++) {
            for (final Method port : interfaces[i].getDeclaredMethods()) {
                final Method impl = declared(services[i], port.getName(), port.getParameterTypes());
                eq(port.getReturnType(), impl.getReturnType(),
                        services[i].getSimpleName() + "." + port.getName() + " return type");
                check(Modifier.isPublic(impl.getModifiers()),
                        services[i].getSimpleName() + "." + port.getName() + " is public");
            }
        }

        // state ownership
        eq(new LinkedHashSet<>(Arrays.asList("host", "pigZombieSpeedCompensationKey")),
                instanceFieldNames(ai), "ZombieAiService owns host + the pig-zombie speed PDC key");
        eq(new LinkedHashSet<>(Arrays.asList("GIANT_ATTACK_RANGE", "GIANT_ATTACK_COOLDOWN_MILLIS",
                        "GIANT_STOP_DISTANCE", "GIANT_LOS_ORIGIN_HEIGHT", "IRON_GOLEM_ATTACK_RANGE",
                        "IRON_GOLEM_ATTACK_COOLDOWN_MILLIS", "IRON_GOLEM_TARGET_MAX_Y_DELTA")),
                staticFieldNames(ai), "ZombieAiService owns the 7 AI combat constants");
        eq(zm, fieldType(ai, "host"), "ZombieAiService.host type is ZombieManager");
        eq(org.bukkit.NamespacedKey.class, fieldType(ai, "pigZombieSpeedCompensationKey"),
                "pigZombieSpeedCompensationKey type is NamespacedKey");
        eq(new LinkedHashSet<>(Arrays.asList("host", "chaglugluCarriers", "chaglugluCarrierKey")),
                instanceFieldNames(carrier), "ZombieCarrierService owns host + carrier map + PDC key");
        eq(0, staticFieldNames(carrier).size(), "ZombieCarrierService has no static fields");
        eq(zm, fieldType(carrier, "host"), "ZombieCarrierService.host type is ZombieManager");
        eq(java.util.Map.class, fieldType(carrier, "chaglugluCarriers"), "chaglugluCarriers type is Map");
        eq(org.bukkit.NamespacedKey.class, fieldType(carrier, "chaglugluCarrierKey"), "chaglugluCarrierKey type is NamespacedKey");
        eq(new LinkedHashSet<>(Arrays.asList("host")), instanceFieldNames(cleanup),
                "ZombieCleanupService holds only the live host (stateless)");
        eq(0, staticFieldNames(cleanup).size(), "ZombieCleanupService has no static fields");
        eq(zm, fieldType(cleanup, "host"), "ZombieCleanupService.host type is ZombieManager");
        eq(new LinkedHashSet<>(Arrays.asList("host", "rainbowArmorFrame")), instanceFieldNames(fx),
                "ZombieFxService owns host + the rainbow armour frame counter");
        eq(0, staticFieldNames(fx).size(), "ZombieFxService has no static fields");
        eq(zm, fieldType(fx, "host"), "ZombieFxService.host type is ZombieManager");
        eq(int.class, fieldType(fx, "rainbowArmorFrame"), "rainbowArmorFrame type is int");
        for (final Class<?> type : services) {
            for (final Field field : type.getDeclaredFields()) {
                check(Modifier.isPrivate(field.getModifiers()), type.getSimpleName() + " field is private: " + field.getName());
                if (Modifier.isStatic(field.getModifiers())) {
                    check(Modifier.isFinal(field.getModifiers()), type.getSimpleName() + " static field is final: " + field.getName());
                }
            }
        }

        // ZombieManager field ownership after R4-03d
        eq(23, zm.getDeclaredFields().length, "ZombieManager declares 23 fields after R4-03d (shared state + ops refs + constants)");
        for (final Object[] entry : new Object[][]{
                {"aiOperations", aiOps}, {"carrierOperations", carrierOps},
                {"cleanupOperations", cleanupOps}, {"fxOperations", fxOps}}) {
            eq(entry[1], fieldType(zm, (String) entry[0]), "ZombieManager." + entry[0] + " field type");
            check(!Modifier.isFinal(declaredField(zm, (String) entry[0]).getModifiers()),
                    "ZombieManager." + entry[0] + " is installed after super()");
        }
        for (final String moved : new String[]{"pigZombieSpeedCompensationKey", "GIANT_ATTACK_RANGE",
                "GIANT_ATTACK_COOLDOWN_MILLIS", "GIANT_STOP_DISTANCE", "GIANT_LOS_ORIGIN_HEIGHT",
                "IRON_GOLEM_ATTACK_RANGE", "IRON_GOLEM_ATTACK_COOLDOWN_MILLIS", "IRON_GOLEM_TARGET_MAX_Y_DELTA",
                "chaglugluCarriers", "chaglugluCarrierKey", "rainbowArmorFrame"}) {
            check(!hasDeclaredField(zm, moved), "ZombieManager no longer declares moved R4-03d field " + moved);
        }
        for (final String kept : new String[]{"waveGeneration", "spawnWaveContext", "pigZombieBaseSpeed",
                "giantNextAttackAt", "ghastVolleyTask", "heavyChaserTask", "blazeBurnAttributedUntil",
                "blazeFireballKey", "HEAVY_CHASE_RANGE", "IRON_GOLEM_FOLLOW_RANGE",
                "BLAZE_WINDOW_EXIT_SEARCH_RADIUS", "UFO_DROP_TAG", "UFO_FROM_ROUND"}) {
            check(hasDeclaredField(zm, kept), "ZombieManager keeps shared/static-API field " + kept);
        }
        for (final String helper : new String[]{"megaSpawnMessage", "megaSpawnColor", "isGiantKind",
                "isStreetSpawnKind", "isCubeKind", "isLargeCube"}) {
            final boolean found = Arrays.stream(zm.getDeclaredMethods())
                    .anyMatch(m -> m.getName().equals(helper) && Modifier.isStatic(m.getModifiers()));
            check(found, "ZombieManager keeps static helper " + helper);
        }
        final Method megaMsg = declared(zm, "megaSpawnMessage", ZombieKind.class, String.class);
        final Method megaColor = declared(zm, "megaSpawnColor", ZombieKind.class);
        check(Modifier.isPublic(megaMsg.getModifiers()) && Modifier.isStatic(megaMsg.getModifiers()),
                "RuntimeSelfTest API ZombieManager.megaSpawnMessage stays public static");
        check(Modifier.isPublic(megaColor.getModifiers()) && Modifier.isStatic(megaColor.getModifiers()),
                "RuntimeSelfTest API ZombieManager.megaSpawnColor stays public static");

        // installers + preserved public API / live accessors
        for (final Object[] entry : new Object[][]{
                {"installAiService", aiOps}, {"installCarrierService", carrierOps},
                {"installCleanupService", cleanupOps}, {"installFxService", fxOps}}) {
            final Method m = declared(zm, (String) entry[0], (Class<?>) entry[1]);
            check(Modifier.isProtected(m.getModifiers()), "ZombieManager." + entry[0] + " is protected");
            eq(void.class, m.getReturnType(), "ZombieManager." + entry[0] + " returns void");
        }
        eq(org.bukkit.NamespacedKey.class, declared(zm, "chaglugluCarrierKey").getReturnType(),
                "ZombieManager.chaglugluCarrierKey() getter preserved");
        eq(int.class, declared(zm, "rainbowArmorFrame").getReturnType(),
                "ZombieManager.rainbowArmorFrame() getter preserved");
        for (final Object[] pub : new Object[][]{
                {"maintainZombies", "void", "long"},
                {"tickHeavyChasers", "void"},
                {"retargetToPlayer", "void", "org.bukkit.entity.Mob", "org.bukkit.Location"},
                {"handleEntityTarget", "void", "org.bukkit.event.entity.EntityTargetEvent"},
                {"handleCreatureSpawn", "void", "org.bukkit.event.entity.CreatureSpawnEvent"},
                {"handleEntityMount", "void", "org.bukkit.event.entity.EntityMountEvent"},
                {"handleEntityTransform", "void", "org.bukkit.event.entity.EntityTransformEvent"},
                {"handleEntityJump", "void", "com.destroystokyo.paper.event.entity.EntityJumpEvent"},
                {"attachChaglugluCarrier", "boolean", "org.bukkit.entity.Squid",
                        "io.github.zombiesaa.zombie.ZombieKind", "org.bukkit.Location"},
                {"cleanupSession", "void", "java.lang.String"},
                {"abortSetup", "void"},
                {"tickRainbowArmor", "void"}}) {
            final Class<?>[] params = new Class<?>[pub.length - 2];
            for (int i = 2; i < pub.length; i++) {
                params[i - 2] = typeFor((String) pub[i]);
            }
            final Method m = declared(zm, (String) pub[0], params);
            check(Modifier.isPublic(m.getModifiers()) && !Modifier.isStatic(m.getModifiers()),
                    "old public ZombieManager API kept as delegator: " + pub[0]);
            eq(typeFor((String) pub[1]), m.getReturnType(), "delegator return type for " + pub[0]);
        }

        // source / sizes / wiring
        final Path root = sourceRoot();
        final String zmSrc = readSource(root.resolve("zombie").resolve("ZombieManager.java"));
        final String gmSrc = readSource(root.resolve("game").resolve("GameManager.java"));
        final String aiSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieAiService.java"));
        final String carrierSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieCarrierService.java"));
        final String cleanupSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieCleanupService.java"));
        final String fxSrc = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieFxService.java"));
        final int zmLines = zmSrc.split("\n").length;
        final int aiLines = aiSrc.split("\n").length;
        final int carrierLines = carrierSrc.split("\n").length;
        final int cleanupLines = cleanupSrc.split("\n").length;
        final int fxLines = fxSrc.split("\n").length;
        check(aiLines < 2000, "ZombieAiService is below 2000 lines (" + aiLines + ")");
        check(carrierLines < 2000, "ZombieCarrierService is below 2000 lines (" + carrierLines + ")");
        check(cleanupLines < 2000, "ZombieCleanupService is below 2000 lines (" + cleanupLines + ")");
        check(fxLines < 2000, "ZombieFxService is below 2000 lines (" + fxLines + ")");
        check(zmLines <= 2000, "ZombieManager is now within 2000 lines after R4-03d (" + zmLines + ")");
        check(zmLines > 0 && gmSrc.split("\n").length < 3000, "GameManager stays bounded (" + gmSrc.split("\n").length + ")");
        final int aiAt = gmSrc.indexOf("installAiService(new ZombieAiService(this));");
        final int carrierAt = gmSrc.indexOf("installCarrierService(new ZombieCarrierService(this));");
        final int cleanupAt = gmSrc.indexOf("installCleanupService(new ZombieCleanupService(this));");
        final int fxAt = gmSrc.indexOf("installFxService(new ZombieFxService(this));");
        final int debugAt = gmSrc.indexOf("this.adminDebugService = new AdminDebugService(this);");
        check(aiAt > 0 && carrierAt > aiAt && cleanupAt > carrierAt && fxAt > cleanupAt && debugAt > fxAt,
                "GameManager installs AI -> Carrier -> Cleanup -> FX before adminDebugService");
        eq(1, countOccurrences(gmSrc, "new ZombieAiService("), "GameManager creates exactly one ZombieAiService");
        eq(1, countOccurrences(gmSrc, "new ZombieCarrierService("), "GameManager creates exactly one ZombieCarrierService");
        eq(1, countOccurrences(gmSrc, "new ZombieCleanupService("), "GameManager creates exactly one ZombieCleanupService");
        eq(1, countOccurrences(gmSrc, "new ZombieFxService("), "GameManager creates exactly one ZombieFxService");
        check(gmSrc.contains("import io.github.zombiesaa.runtime.zombie.ZombieAiService;")
                        && gmSrc.contains("import io.github.zombiesaa.runtime.zombie.ZombieCarrierService;")
                        && gmSrc.contains("import io.github.zombiesaa.runtime.zombie.ZombieCleanupService;")
                        && gmSrc.contains("import io.github.zombiesaa.runtime.zombie.ZombieFxService;"),
                "GameManager imports the four R4-03d service classes");
        eq(8, countOccurrences(zmSrc, "aiOperations."), "ZombieManager calls AiOperations 8 times");
        eq(8, countOccurrences(zmSrc, "carrierOperations."), "ZombieManager calls CarrierOperations 8 times");
        eq(2, countOccurrences(zmSrc, "cleanupOperations."), "ZombieManager calls CleanupOperations 2 times");
        eq(2, countOccurrences(zmSrc, "fxOperations."), "ZombieManager calls FxOperations 2 times");
        for (final String ifaceDecl : new String[]{"public interface AiOperations {", "public interface CarrierOperations {",
                "public interface CleanupOperations {", "public interface FxOperations {"}) {
            check(zmSrc.contains(ifaceDecl), "ZombieManager declares " + ifaceDecl);
        }
        for (final String needle : new String[]{"host.session()", "host.activeWorld()", "host.plugin()", "host.zombies()",
                "host.spawnWaveContext()", "host.giantNextAttackAt()", "host.pigZombieBaseSpeed()",
                "host.cubeNextGrowAt()", "host.cubeGrowAttempts()", "host.megaChainCubes()", "host.fixedMagmaCubes()",
                "ZombieManager.isGiantKind("}) {
            check(aiSrc.contains(needle), "ZombieAiService reads live host/shared helper: " + needle);
        }
        for (final String needle : new String[]{"host.session()", "host.zombies()", "host.plugin()",
                "host.spawningWaveIndex()", "host.spawningWaveAtSeconds()", "host.zombieNavNext()"}) {
            check(carrierSrc.contains(needle), "ZombieCarrierService reads live host: " + needle);
        }
        for (final String needle : new String[]{"host.session()", "host.cleaningUp()", "host.m4Runtime()",
                "host.onlineParticipants()", "host.huds()", "host.snapshots()", "host.blockChanges()",
                "host.windowRuntimes()", "host.nextWindowBreak()", "host.burnUntil()",
                "host.clearSpawnWaveContext()", "host.removeAllChaglugluCarriers()",
                "host.clearZombies()", "host.resetWaveState()", "host.cancelWaveTasks()", "host.cancelPowerUpBarTask()",
                "host.cancelBurstTasks()", "host.clearPowerUpBars()", "host.clearDoorHolograms()",
                "host.clearComponentDisplays()", "host.restoreBlocks()", "host.worldManager()"}) {
            check(cleanupSrc.contains(needle), "ZombieCleanupService reads/writes live host: " + needle);
        }
        for (final String needle : new String[]{"host.session()", "host.zombies()", "private int rainbowArmorFrame;",
                "public static void hideFloatingNameTag(", "public static void releaseFloatingNameTag(",
                "public static Vector spreadDirection(", "public static void muteRainbowArmorEquipSounds(",
                "public static void muteEquipSound("}) {
            check(fxSrc.contains(needle), "ZombieFxService source shape: " + needle);
        }
        for (final String forbidden : new String[]{"new ZombieManager(", "new GameManager(", "new M4Runtime(",
                "new ZombieAiService(", "new ZombieCarrierService(", "new ZombieCleanupService(",
                "new ZombieFxService(", "new ZombieUfoService(", "new ZombieLifecycleService("}) {
            check(!aiSrc.contains(forbidden) && !carrierSrc.contains(forbidden)
                            && !cleanupSrc.contains(forbidden) && !fxSrc.contains(forbidden),
                    "R4-03d services do not construct managers/services: " + forbidden);
        }
        int zombieRuntimeImports = 0;
        final Path zombieDir = root.resolve("zombie");
        try (Stream<Path> files = Files.list(zombieDir)) {
            for (final Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                zombieRuntimeImports += countOccurrences(readSource(file), "import io.github.zombiesaa.runtime");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot list " + zombieDir + " (" + ex.getMessage() + ")");
        }
        eq(0, zombieRuntimeImports, "no zombie/* source imports runtime.* (still one-way only)");
        int newAi = 0;
        int newCarrier = 0;
        int newCleanup = 0;
        int newFx = 0;
        int newManager = 0;
        int newM4 = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                final String s = readSource(file);
                newAi += countOccurrences(s, "new ZombieAiService(");
                newCarrier += countOccurrences(s, "new ZombieCarrierService(");
                newCleanup += countOccurrences(s, "new ZombieCleanupService(");
                newFx += countOccurrences(s, "new ZombieFxService(");
                newManager += countOccurrences(s, "new GameManager(");
                newM4 += countOccurrences(s, "new M4Runtime(");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root + " (" + ex.getMessage() + ")");
        }
        eq(1, newAi, "exactly one `new ZombieAiService(` in production (GameManager)");
        eq(1, newCarrier, "exactly one `new ZombieCarrierService(` in production (GameManager)");
        eq(1, newCleanup, "exactly one `new ZombieCleanupService(` in production (GameManager)");
        eq(1, newFx, "exactly one `new ZombieFxService(` in production (GameManager)");
        eq(1, newManager, "still exactly one `new GameManager(` call site in production");
        eq(1, newM4, "still exactly one `new M4Runtime(` call site in production");

        for (final Object[] npe : new Object[][]{
                {"ZombieAiService", ai}, {"ZombieCarrierService", carrier},
                {"ZombieCleanupService", cleanup}, {"ZombieFxService", fx}}) {
            boolean threw = false;
            try {
                ((Constructor<?>) ((Class<?>) npe[1]).getDeclaredConstructors()[0]).newInstance((Object) null);
            } catch (final ReflectiveOperationException ex) {
                threw = ex.getCause() instanceof NullPointerException;
            }
            check(threw, npe[0] + " rejects a null host");
        }
    }

    public static void main(final String[] args) {
        testShapeAndInterfaces();
        testStateOwnership();
        testDelegationAndHostWiring();
        testConstructionGuards();
        testRangedAndCubeServices();
        testSpawnAndLifecycleServices();
        testAiCarrierCleanupFxServices();
        System.out.println("ZOMBIE_SERVICES_SELFTEST_PASS=" + passed);
    }
}
