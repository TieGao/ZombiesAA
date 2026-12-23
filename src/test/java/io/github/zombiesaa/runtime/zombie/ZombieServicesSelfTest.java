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
        check(zmLines > 2000, "ZombieManager is still the known >2000 legacy class (not split further in this subslice)");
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
        check(zmSrc.contains("protected void spawnUfoDropZombie(final ZombieKind kind) {\n        ufoOperations.spawnUfoDropZombie(kind);\n    }"),
                "spawnUfoDropZombie delegator is a thin one-line forward to UfoOperations");
        check(zmSrc.contains("protected Location worldEnderSpawnLocation() {\n        return bossOperations.worldEnderSpawnLocation();\n    }"),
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

    public static void main(final String[] args) {
        testShapeAndInterfaces();
        testStateOwnership();
        testDelegationAndHostWiring();
        testConstructionGuards();
        System.out.println("ZOMBIE_SERVICES_SELFTEST_PASS=" + passed);
    }
}
