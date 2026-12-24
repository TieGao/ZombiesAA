package io.github.zombiesaa.runtime;

import io.github.zombiesaa.platform.WorldView;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.runtime.state.HudState;
import io.github.zombiesaa.runtime.state.LifecycleState;
import io.github.zombiesaa.runtime.state.MapState;
import io.github.zombiesaa.runtime.state.SessionState;
import io.github.zombiesaa.runtime.state.WeaponState;
import io.github.zombiesaa.runtime.state.ZombieState;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Pure-JDK tests for the R3-01/R3-02 runtime skeleton:
 * {@link ServiceRegistry}, {@link GameRuntime} and the six
 * {@code runtime.state} data holders.
 *
 * <p>Everything here runs without a server: the {@link GameContext} stub is a
 * private fake returning null/empty values and is used only to prove that the
 * runtime stores and returns the exact same instance. No production class
 * consumes any of these holders yet (P3), so the source-wiring assertions only
 * check the wiring that P3 does introduce: one {@code GameManager}, one
 * {@code GameRuntime}, one {@code M4Runtime}, unchanged listener registration,
 * and the read-only {@link GameContext} port on {@code RuntimeSupport}.</p>
 */
public final class RuntimeSkeletonSelfTest {

    private static int passed = 0;

    private RuntimeSkeletonSelfTest() {
    }

    private interface Greeter {
        String greet();
    }

    private static final class FancyGreeter implements Greeter {
        @Override
        public String greet() {
            return "hello";
        }
    }

    /**
     * Private fake port. It intentionally returns null/empty everywhere: this
     * test only asserts identity/registry behaviour, never context data.
     */
    private static final class FakeContext implements GameContext {
        @Override
        public Plugin plugin() {
            return null;
        }

        @Override
        public WorldView worldManager() {
            return null;
        }

        @Override
        public Map<String, MapDefinition> maps() {
            return Collections.emptyMap();
        }

        @Override
        public GameSession session() {
            return null;
        }

        @Override
        public MapDefinition activeMap() {
            return null;
        }

        @Override
        public World activeWorld() {
            return null;
        }

        @Override
        public Location activeSpawn() {
            return null;
        }

        @Override
        public MapRules mapRules() {
            return null;
        }

        @Override
        public WeaponItemFactory weaponItems() {
            return null;
        }

        @Override
        public SkillItemFactory skillItems() {
            return null;
        }

        @Override
        public M4Runtime m4Runtime() {
            return null;
        }

        @Override
        public Map<UUID, TrackedZombie> zombies() {
            return Collections.emptyMap();
        }

        @Override
        public boolean cleaningUp() {
            return false;
        }
    }

    // ------------------------------------------------------------------ helpers

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final long expected, final long actual, final String name) {
        if (expected != actual) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void expect(final Class<? extends Throwable> type, final String messageFragment,
                               final Runnable action, final String name) {
        try {
            action.run();
        } catch (final Throwable thrown) {
            if (!type.isInstance(thrown)) {
                throw new AssertionError("FAIL: " + name + " (expected " + type.getSimpleName()
                        + " but got " + thrown.getClass().getName() + ": " + thrown.getMessage() + ")");
            }
            if (messageFragment != null
                    && (thrown.getMessage() == null || !thrown.getMessage().contains(messageFragment))) {
                throw new AssertionError("FAIL: " + name + " (message '" + thrown.getMessage()
                        + "' does not contain '" + messageFragment + "')");
            }
            passed++;
            return;
        }
        throw new AssertionError("FAIL: " + name + " (expected " + type.getSimpleName() + " but nothing was thrown)");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void registerUnchecked(final ServiceRegistry registry, final Class type, final Object service) {
        registry.register(type, service);
    }

    // ---------------------------------------------------------- ServiceRegistry

    private static void testRegistryRegisterAndLookup() {
        final ServiceRegistry registry = new ServiceRegistry();
        eq(0, registry.size(), "fresh registry is empty");
        check(registry.types().isEmpty(), "fresh registry has no types");
        check(!registry.contains(Greeter.class), "fresh registry contains nothing");

        final Greeter greeter = new FancyGreeter();
        registry.register(Greeter.class, greeter);
        eq(1, registry.size(), "one registration");
        check(registry.contains(Greeter.class), "contains registered type");
        check(registry.require(Greeter.class) == greeter, "require returns the exact registered instance");
        check(registry.find(Greeter.class).orElse(null) == greeter, "find returns the exact registered instance");
        eq(Optional.of(greeter), registry.find(Greeter.class), "find is present");
        eq("hello", registry.require(Greeter.class).greet(), "service behaviour is reachable through require");

        // Same instance may be registered under several explicit type keys.
        registry.register(Object.class, greeter);
        eq(2, registry.size(), "same instance under a second key is two registrations");
        check(registry.require(Object.class) == greeter, "second key returns the same instance");
        eq(List.of(Greeter.class, Object.class), new ArrayList<>(registry.types()),
                "types preserve registration order");

        // Type isolation: lookup is by exact key, never by assignability.
        final ServiceRegistry isolated = new ServiceRegistry();
        isolated.register(CharSequence.class, "value");
        check(isolated.contains(CharSequence.class), "registered under CharSequence");
        check(!isolated.contains(String.class), "a CharSequence registration is not a String key");
        check(isolated.find(String.class).isEmpty(), "find(String) is empty for a CharSequence key");
        expect(ServiceNotFoundException.class, String.class.getName(),
                () -> isolated.require(String.class), "require(String) fails for a CharSequence key");
        eq("value", isolated.require(CharSequence.class), "the exact key still resolves");

        // A concrete implementation key does not satisfy its interface key.
        final ServiceRegistry concrete = new ServiceRegistry();
        concrete.register(FancyGreeter.class, new FancyGreeter());
        check(!concrete.contains(Greeter.class), "concrete class key is not the interface key");
        expect(ServiceNotFoundException.class, null, () -> concrete.require(Greeter.class),
                "require(interface) does not search implementors");
    }

    private static void testRegistryDuplicateAndReplace() {
        final ServiceRegistry registry = new ServiceRegistry();
        final Greeter first = new FancyGreeter();
        final Greeter second = new FancyGreeter();
        registry.register(Greeter.class, first);

        expect(IllegalStateException.class, "already registered",
                () -> registry.register(Greeter.class, second), "duplicate register is rejected");
        eq(1, registry.size(), "rejected duplicate leaves size unchanged");
        check(registry.require(Greeter.class) == first, "rejected duplicate leaves original in place");

        check(registry.replace(Greeter.class, second) == first, "replace returns the previous instance");
        check(registry.require(Greeter.class) == second, "replace makes the new instance authoritative");
        eq(1, registry.size(), "replace does not change size");

        expect(IllegalStateException.class, "No service registered",
                () -> registry.replace(Runnable.class, () -> { }), "replace of an absent key is rejected");
        check(!registry.contains(Runnable.class), "rejected replace does not create a registration");
        eq(1, registry.size(), "rejected replace leaves size unchanged");
    }

    private static void testRegistryNullAndTypeValidation() {
        final ServiceRegistry registry = new ServiceRegistry();
        final Greeter greeter = new FancyGreeter();

        expect(NullPointerException.class, "type", () -> registry.register(null, greeter),
                "register rejects null type");
        expect(NullPointerException.class, "service", () -> registry.register(Greeter.class, null),
                "register rejects null service");
        expect(NullPointerException.class, "type", () -> registry.require(null),
                "require rejects null type");
        expect(NullPointerException.class, "type", () -> registry.find(null),
                "find rejects null type");
        expect(NullPointerException.class, "type", () -> registry.contains(null),
                "contains rejects null type");
        eq(0, registry.size(), "rejected registrations do not change the registry");

        // Generics prevent this at compile time; the runtime guard still
        // protects raw/erased callers.
        expect(IllegalArgumentException.class, "not an instance",
                () -> registerUnchecked(registry, String.class, Integer.valueOf(42)),
                "type mismatch is rejected");
        expect(IllegalArgumentException.class, "java.lang.String",
                () -> registerUnchecked(registry, String.class, Integer.valueOf(42)),
                "type-mismatch message names the requested type");
        expect(IllegalArgumentException.class, "java.lang.Integer",
                () -> registerUnchecked(registry, String.class, Integer.valueOf(42)),
                "type-mismatch message names the service type");
        eq(0, registry.size(), "type mismatch leaves the registry empty");
        expect(IllegalArgumentException.class, "not an instance",
                () -> registerUnchecked(registry, Greeter.class, "not a greeter"),
                "unrelated service type is rejected");
        eq(0, registry.size(), "failed type check does not register");
    }

    private static void testRegistryTypesSnapshotAndClear() {
        final ServiceRegistry registry = new ServiceRegistry();
        final Greeter greeter = new FancyGreeter();
        final Runnable runnable = () -> { };
        registry.register(Greeter.class, greeter);
        registry.register(Runnable.class, runnable);

        final Set<Class<?>> types = registry.types();
        eq(Set.of(Greeter.class, Runnable.class), types, "types contains exactly the registered keys");
        eq(List.of(Greeter.class, Runnable.class), new ArrayList<>(types), "types iteration is registration order");
        expect(UnsupportedOperationException.class, null, () -> types.add(String.class),
                "types() view is unmodifiable");
        expect(UnsupportedOperationException.class, null, () -> types.clear(),
                "types() view cannot be cleared");

        registry.register(String.class, "value");
        eq(2, types.size(), "previously returned types() is a snapshot, not a live view");
        eq(3, registry.types().size(), "fresh types() sees the new registration");
        eq(new LinkedHashSet<>(List.of(Greeter.class, Runnable.class, String.class)),
                registry.types(), "ordered snapshot matches");

        registry.clear();
        eq(0, registry.size(), "clear empties the registry");
        check(!registry.contains(Greeter.class), "clear removes existing keys");
        expect(ServiceNotFoundException.class, null, () -> registry.require(Greeter.class),
                "require fails after clear");
        check(registry.find(Greeter.class).isEmpty(), "find is empty after clear");
        check(registry.types().isEmpty(), "types is empty after clear");

        registry.register(Greeter.class, greeter);
        check(registry.require(Greeter.class) == greeter, "registry is reusable after clear");
    }

    // -------------------------------------------------------------- GameRuntime

    private static void testGameRuntimeRegistersContextAndSelf() {
        final FakeContext fake = new FakeContext();
        final GameRuntime runtime = new GameRuntime(fake);

        check(runtime.context() == fake, "context() returns the exact instance passed in");
        check(runtime.require(GameContext.class) == fake, "GameContext service is the same instance");
        check(runtime.require(GameRuntime.class) == runtime, "GameRuntime service is itself");
        check(runtime.find(GameContext.class).orElse(null) == fake, "find(GameContext) resolves");
        check(runtime.find(GameRuntime.class).orElse(null) == runtime, "find(GameRuntime) resolves");
        check(runtime.services().contains(GameContext.class), "registry contains GameContext");
        check(runtime.services().contains(GameRuntime.class), "registry contains GameRuntime");
        eq(2, runtime.services().size(), "construction registers exactly two services");
        eq(List.of(GameContext.class, GameRuntime.class), new ArrayList<>(runtime.services().types()),
                "context registered before runtime");
        check(runtime.services().require(GameContext.class) == fake,
                "services().require agrees with runtime.require");

        // The registry is extensible without touching the context.
        final Greeter greeter = new FancyGreeter();
        runtime.register(Greeter.class, greeter);
        check(runtime.require(Greeter.class) == greeter, "extra service registered on the runtime resolves");
        eq(3, runtime.services().size(), "extra service is counted");

        // A second runtime gets its own registry; nothing is static/shared.
        final FakeContext other = new FakeContext();
        final GameRuntime second = new GameRuntime(other);
        check(second.context() == other, "second runtime keeps its own context");
        check(second.require(GameContext.class) == other, "second runtime resolves its own context");
        check(second.require(GameRuntime.class) == second, "second runtime resolves itself");
        check(!second.services().contains(Greeter.class), "extra service is not shared between runtimes");
        eq(2, second.services().size(), "second runtime has only its two base registrations");
        check(runtime.require(GameContext.class) == fake, "first runtime is unaffected by the second");
        eq(3, runtime.services().size(), "first runtime registry is unchanged");

        expect(NullPointerException.class, "context", () -> new GameRuntime(null),
                "GameRuntime rejects a null context");
    }

    // --------------------------------------------------------- SessionState

    private static void testSessionStateDefaults() {
        final SessionState state = new SessionState();
        eq("", state.getMapId(), "session mapId default is blank");
        eq("", state.getSessionId(), "session sessionId default is blank");
        eq(SessionState.PHASE_NONE, state.getPhase(), "session phase default is none");
        eq("", state.getPhase(), "phase none constant is empty");
        eq(0, state.getRound(), "session round default is 0");
        eq("", state.getDifficulty(), "session difficulty default is blank");
        check(!state.hasActiveSession(), "fresh session state has no active session");
    }

    private static void testSessionStateWritesAndReset() {
        final SessionState state = new SessionState();
        state.setMapId(" aa ");
        state.setSessionId(" session-1 ");
        state.setPhase("countdown");
        state.setRound(12);
        state.setDifficulty("RIP");
        eq("aa", state.getMapId(), "mapId is trimmed");
        eq("session-1", state.getSessionId(), "sessionId is trimmed");
        eq(SessionState.PHASE_COUNTDOWN, state.getPhase(), "phase is normalised to upper case");
        eq(12, state.getRound(), "round is stored");
        eq("rip", state.getDifficulty(), "difficulty is normalised to lower case");
        check(state.hasActiveSession(), "non-blank session id means active");

        state.setPhase("RUNNING");
        eq(SessionState.PHASE_RUNNING, state.getPhase(), "RUNNING accepted");
        state.setPhase("game_over");
        eq(SessionState.PHASE_GAME_OVER, state.getPhase(), "GAME_OVER accepted");
        state.setPhase("");
        eq(SessionState.PHASE_NONE, state.getPhase(), "empty phase clears to none");
        state.setDifficulty("ez");
        eq("ez", state.getDifficulty(), "ez difficulty accepted");
        state.setDifficulty("normal");
        eq("normal", state.getDifficulty(), "normal difficulty accepted");
        state.setDifficulty("");
        eq("", state.getDifficulty(), "empty difficulty accepted");
        state.setRound(0);
        eq(0, state.getRound(), "zero round accepted");

        expect(NullPointerException.class, "mapId", () -> state.setMapId(null), "null mapId rejected");
        expect(NullPointerException.class, "sessionId", () -> state.setSessionId(null), "null sessionId rejected");
        expect(NullPointerException.class, "phase", () -> state.setPhase(null), "null phase rejected");
        expect(IllegalArgumentException.class, "Unknown phase", () -> state.setPhase("paused"),
                "unknown phase rejected");
        expect(IllegalArgumentException.class, "round", () -> state.setRound(-1), "negative round rejected");
        expect(NullPointerException.class, "difficulty", () -> state.setDifficulty(null),
                "null difficulty rejected");
        expect(IllegalArgumentException.class, "Unknown difficulty", () -> state.setDifficulty("hard"),
                "non-canonical difficulty rejected");

        state.setMapId("de");
        state.setSessionId("session-2");
        state.setPhase("RUNNING");
        state.setRound(5);
        state.setDifficulty("normal");
        state.resetForNewSession();
        eq("", state.getMapId(), "reset clears mapId");
        eq("", state.getSessionId(), "reset clears sessionId");
        eq(SessionState.PHASE_NONE, state.getPhase(), "reset clears phase");
        eq(0, state.getRound(), "reset clears round");
        eq("", state.getDifficulty(), "reset clears difficulty");
        check(!state.hasActiveSession(), "reset clears active-session flag");
    }

    // ------------------------------------------------------------- HudState

    private static void testHudStateDefaultsAndWrites() {
        final UUID player = UUID.randomUUID();
        final UUID other = UUID.randomUUID();
        final HudState state = new HudState();

        check(state.getActionBarUntil().isEmpty(), "hud actionBarUntil starts empty");
        check(state.getTabNameUsers().isEmpty(), "hud tabNameUsers starts empty");
        check(state.getReloadIndicatorPlayers().isEmpty(), "hud reloadIndicatorPlayers starts empty");
        eq("", state.getReloadIndicatorSessionId(), "hud reloadIndicatorSessionId starts blank");
        check(state.getIntroBarLanguage().isEmpty(), "hud introBarLanguage starts empty");
        check(state.getPowerUpBarLastTitle().isEmpty(), "hud powerUpBarLastTitle starts empty");
        check(state.getPowerUpBarLastProgress().isEmpty(), "hud powerUpBarLastProgress starts empty");
        eq(0L, state.getActionBarDeadline(player), "unknown player deadline is 0");

        final Map<UUID, Long> actionView = state.getActionBarUntil();
        state.setActionBarUntil(player, 500L);
        eq(500L, state.getActionBarDeadline(player), "actionbar deadline stored");
        eq(Long.valueOf(500L), actionView.get(player), "actionbar map getter is a live view");
        state.setActionBarUntil(player, 900L);
        eq(900L, state.getActionBarDeadline(player), "actionbar deadline overwritten");
        eq(0L, state.getActionBarDeadline(other), "other player deadline stays 0");
        expect(IllegalArgumentException.class, "untilMillis", () -> state.setActionBarUntil(player, -1L),
                "negative actionbar deadline rejected");
        expect(NullPointerException.class, "playerId", () -> state.setActionBarUntil(null, 10L),
                "null actionbar player rejected");
        expect(NullPointerException.class, "playerId", () -> state.getActionBarDeadline(null),
                "null player deadline lookup rejected");
        expect(UnsupportedOperationException.class, null, () -> actionView.put(player, 1L),
                "actionbar map view is unmodifiable");
        state.removeActionBarUntil(player);
        eq(0L, state.getActionBarDeadline(player), "actionbar deadline removed");

        check(state.addTabNameUser(player), "tab user added");
        check(!state.addTabNameUser(player), "duplicate tab user add is a no-op");
        check(state.getTabNameUsers().contains(player), "tab user present");
        expect(UnsupportedOperationException.class, null,
                () -> state.getTabNameUsers().add(other), "tab users view is unmodifiable");
        check(state.removeTabNameUser(player), "tab user removed");
        check(!state.removeTabNameUser(player), "removing absent tab user returns false");

        check(state.addReloadIndicatorPlayer(player), "reload indicator player added");
        check(!state.addReloadIndicatorPlayer(player), "duplicate reload indicator add is a no-op");
        check(state.getReloadIndicatorPlayers().contains(player), "reload indicator player present");
        check(state.removeReloadIndicatorPlayer(player), "reload indicator player removed");
        state.setReloadIndicatorSessionId(" session-9 ");
        eq("session-9", state.getReloadIndicatorSessionId(), "reload indicator session id trimmed");
        expect(NullPointerException.class, "sessionId", () -> state.setReloadIndicatorSessionId(null),
                "null reload indicator session id rejected");

        state.setIntroBarLanguage(player, "zh");
        eq("zh", state.getIntroBarLanguage().get(player), "intro bar language stored");
        state.removeIntroBarLanguage(player);
        check(!state.getIntroBarLanguage().containsKey(player), "intro bar language removed");
        expect(NullPointerException.class, "language", () -> state.setIntroBarLanguage(player, null),
                "null intro bar language rejected");

        state.setPowerUpBarLastTitle(player, "Double Gold");
        eq("Double Gold", state.getPowerUpBarLastTitle().get(player), "power-up bar title stored");
        state.setPowerUpBarLastProgress(player, 0.5f);
        eq(Float.valueOf(0.5f), state.getPowerUpBarLastProgress().get(player), "power-up bar progress stored");
        state.setPowerUpBarLastProgress(player, Float.NaN);
        check(Float.isNaN(state.getPowerUpBarLastProgress().get(player)), "NaN progress sentinel accepted");
        state.setPowerUpBarLastProgress(player, 1.0f);
        eq(Float.valueOf(1.0f), state.getPowerUpBarLastProgress().get(player), "progress 1.0 accepted");
        expect(IllegalArgumentException.class, "progress", () -> state.setPowerUpBarLastProgress(player, 1.01f),
                "progress above 1 rejected");
        expect(IllegalArgumentException.class, "progress", () -> state.setPowerUpBarLastProgress(player, -0.01f),
                "negative progress rejected");
        expect(NullPointerException.class, "title", () -> state.setPowerUpBarLastTitle(player, null),
                "null power-up bar title rejected");
        expect(UnsupportedOperationException.class, null,
                () -> state.getPowerUpBarLastTitle().put(player, "x"), "power-up bar title view is unmodifiable");

        state.resetForNewSession();
        check(state.getActionBarUntil().isEmpty(), "reset clears actionBarUntil");
        check(state.getTabNameUsers().isEmpty(), "reset clears tabNameUsers");
        check(state.getReloadIndicatorPlayers().isEmpty(), "reset clears reloadIndicatorPlayers");
        eq("", state.getReloadIndicatorSessionId(), "reset clears reloadIndicatorSessionId");
        check(state.getIntroBarLanguage().isEmpty(), "reset clears introBarLanguage");
        check(state.getPowerUpBarLastTitle().isEmpty(), "reset clears powerUpBarLastTitle");
        check(state.getPowerUpBarLastProgress().isEmpty(), "reset clears powerUpBarLastProgress");
        eq(0L, state.getActionBarDeadline(player), "reset clears per-player deadlines");
        check(state.addTabNameUser(player), "holder is reusable after reset");
    }

    // ------------------------------------------------------------- MapState

    private static void testMapStateDefaultsAndWrites() {
        final UUID owner = UUID.randomUUID();
        final UUID player = UUID.randomUUID();
        final UUID stand = UUID.randomUUID();
        final MapState state = new MapState();

        eq("", state.getMapId(), "map mapId starts blank");
        eq("", state.getWindowRepairSessionId(), "windowRepairSessionId starts blank");
        eq("", state.getInteractionHintSessionId(), "interactionHintSessionId starts blank");
        check(state.getWindowRepairStates().isEmpty(), "windowRepairStates starts empty");
        check(state.getInteractionHintTargets().isEmpty(), "interactionHintTargets starts empty");
        check(state.getComponentLabelTexts().isEmpty(), "componentLabelTexts starts empty");
        check(state.getDoorHologramLanguages().isEmpty(), "doorHologramLanguages starts empty");
        check(state.getWindowRepair("w1") == null, "unknown window repair is null");
        eq(MapState.RepairState.none(), new MapState.RepairState(null, 0L, false), "RepairState.none shape");
        eq(new MapState.RepairState(null, 0L, false), MapState.RepairState.none(), "RepairState.none equals default");

        state.setMapId(" aa ");
        eq("aa", state.getMapId(), "mapId trimmed");
        state.setWindowRepairSessionId(" s-1 ");
        eq("s-1", state.getWindowRepairSessionId(), "windowRepairSessionId trimmed");
        state.setInteractionHintSessionId(" s-1 ");
        eq("s-1", state.getInteractionHintSessionId(), "interactionHintSessionId trimmed");

        final MapState.RepairState repair = new MapState.RepairState(owner, 1500L, true);
        state.putWindowRepair("w1", repair);
        eq(repair, state.getWindowRepair("w1"), "window repair stored");
        eq(1, state.getWindowRepairStates().size(), "one window repair stored");
        state.putWindowRepair("w1", MapState.RepairState.none());
        eq(MapState.RepairState.none(), state.getWindowRepair("w1"), "window repair overwritten");
        expect(NullPointerException.class, "windowId", () -> state.putWindowRepair(null, repair),
                "null window id rejected");
        expect(NullPointerException.class, "state", () -> state.putWindowRepair("w1", null),
                "null repair state rejected");
        expect(IllegalArgumentException.class, "nextRepairAtMillis",
                () -> new MapState.RepairState(owner, -1L, false), "negative repair deadline rejected");
        expect(UnsupportedOperationException.class, null, () -> state.getWindowRepairStates().clear(),
                "window repair view is unmodifiable");
        check(state.removeWindowRepair("w1") != null, "window repair removed");
        check(state.getWindowRepair("w1") == null, "removed window repair is gone");
        state.clearWindowRepairs();
        check(state.getWindowRepairStates().isEmpty(), "clearWindowRepairs empties the map");

        state.setInteractionHintTarget(player, "door-1");
        eq("door-1", state.getInteractionHintTargets().get(player), "interaction hint target stored");
        state.removeInteractionHintTarget(player);
        check(!state.getInteractionHintTargets().containsKey(player), "interaction hint target removed");
        expect(NullPointerException.class, "playerId", () -> state.setInteractionHintTarget(null, "x"),
                "null hint player rejected");
        expect(NullPointerException.class, "target", () -> state.setInteractionHintTarget(player, null),
                "null hint target rejected");

        state.setComponentLabelText(stand, "Hello");
        eq("Hello", state.getComponentLabelTexts().get(stand), "component label text stored");
        state.removeComponentLabelText(stand);
        check(!state.getComponentLabelTexts().containsKey(stand), "component label text removed");
        expect(UnsupportedOperationException.class, null,
                () -> state.getComponentLabelTexts().put(stand, "x"), "component label view is unmodifiable");

        state.setDoorHologramLanguage("door-1", "zh");
        eq("zh", state.getDoorHologramLanguages().get("door-1"), "door hologram language stored");
        state.removeDoorHologramLanguage("door-1");
        check(!state.getDoorHologramLanguages().containsKey("door-1"), "door hologram language removed");
        expect(NullPointerException.class, "language", () -> state.setDoorHologramLanguage("door-1", null),
                "null door hologram language rejected");

        state.setMapId("de");
        state.setWindowRepairSessionId("s-2");
        state.setInteractionHintSessionId("s-2");
        state.putWindowRepair("w2", repair);
        state.setInteractionHintTarget(player, "door-2");
        state.setComponentLabelText(stand, "World");
        state.setDoorHologramLanguage("door-2", "en");
        state.resetForNewSession();
        eq("", state.getMapId(), "reset clears mapId");
        eq("", state.getWindowRepairSessionId(), "reset clears windowRepairSessionId");
        eq("", state.getInteractionHintSessionId(), "reset clears interactionHintSessionId");
        check(state.getWindowRepairStates().isEmpty(), "reset clears window repairs");
        check(state.getInteractionHintTargets().isEmpty(), "reset clears interaction hint targets");
        check(state.getComponentLabelTexts().isEmpty(), "reset clears component label texts");
        check(state.getDoorHologramLanguages().isEmpty(), "reset clears door hologram languages");
    }

    // ---------------------------------------------------------- ZombieState

    private static void testZombieStateDefaultsAndWrites() {
        final UUID zombie = UUID.randomUUID();
        final ZombieState state = new ZombieState();

        eq(0, state.getWaveGeneration(), "zombie waveGeneration default 0");
        eq(0, state.getWavesSpawned(), "zombie wavesSpawned default 0");
        eq(0, state.getWavesTotal(), "zombie wavesTotal default 0");
        eq(0, state.getWavesReleased().length, "zombie wavesReleased default empty");
        eq(0L, state.getNextWaveAtMillis(), "zombie nextWaveAtMillis default 0");
        eq(0, state.getRoundSpawnIndex(), "zombie roundSpawnIndex default 0");
        eq(-1, state.getSpawningWaveIndex(), "zombie spawningWaveIndex default -1");
        eq(-1, state.getSpawningWaveAtSeconds(), "zombie spawningWaveAtSeconds default -1");
        check(!state.hasPendingWaves(), "fresh zombie state has no pending waves");
        check(state.getBurnUntil().isEmpty(), "zombie burnUntil starts empty");
        eq(0L, state.getBurnUntil(zombie), "unknown zombie burn deadline is 0");

        expect(IndexOutOfBoundsException.class, "waveIndex", () -> state.markWaveReleased(0),
                "markWaveReleased before beginRound is out of bounds");
        expect(IllegalArgumentException.class, "totalWaves", () -> state.beginRound(-1),
                "negative wave count rejected");

        state.beginRound(3);
        eq(1, state.getWaveGeneration(), "beginRound bumps generation");
        eq(3, state.getWavesTotal(), "beginRound sets wavesTotal");
        eq(0, state.getWavesSpawned(), "beginRound resets wavesSpawned");
        eq(3, state.getWavesReleased().length, "beginRound allocates released flags");
        eq(0, state.getRoundSpawnIndex(), "beginRound resets roundSpawnIndex");
        eq(0L, state.getNextWaveAtMillis(), "beginRound resets nextWaveAtMillis");
        check(state.hasPendingWaves(), "fresh round has pending waves");

        check(state.markWaveReleased(1), "first release of a wave returns true");
        eq(1, state.getWavesSpawned(), "wavesSpawned derived from released flags");
        check(state.getWavesReleased()[1], "released flag set");
        check(!state.markWaveReleased(1), "second release of same wave returns false");
        eq(1, state.getWavesSpawned(), "duplicate release does not bump wavesSpawned");
        final boolean[] copy = state.getWavesReleased();
        copy[1] = false;
        copy[0] = true;
        check(state.getWavesReleased()[1], "released-flag getter returns a defensive copy");
        check(!state.getWavesReleased()[0], "mutating the returned array does not change state");
        expect(IndexOutOfBoundsException.class, "waveIndex", () -> state.markWaveReleased(3),
                "wave index == total is out of bounds");
        expect(IndexOutOfBoundsException.class, "waveIndex", () -> state.markWaveReleased(-1),
                "negative wave index is out of bounds");

        eq(0, state.nextSpawnIndex(), "nextSpawnIndex returns current index first");
        eq(1, state.nextSpawnIndex(), "nextSpawnIndex increments");
        eq(2, state.getRoundSpawnIndex(), "roundSpawnIndex reflects two spawns");

        state.setNextWaveAtMillis(2500L);
        eq(2500L, state.getNextWaveAtMillis(), "nextWaveAtMillis stored");
        expect(IllegalArgumentException.class, "nextWaveAtMillis", () -> state.setNextWaveAtMillis(-1L),
                "negative nextWaveAtMillis rejected");

        state.setSpawningWave(2, 15);
        eq(2, state.getSpawningWaveIndex(), "spawning wave index stored");
        eq(15, state.getSpawningWaveAtSeconds(), "spawning wave atSeconds stored");
        state.setSpawningWave(-1, -1);
        eq(-1, state.getSpawningWaveIndex(), "spawning wave can be cleared");
        eq(-1, state.getSpawningWaveAtSeconds(), "spawning wave atSeconds can be cleared");
        expect(IllegalArgumentException.class, "waveIndex", () -> state.setSpawningWave(-2, 0),
                "spawning index below -1 rejected");
        expect(IllegalArgumentException.class, "atSeconds", () -> state.setSpawningWave(0, -2),
                "spawning atSeconds below -1 rejected");

        state.setBurnUntil(zombie, 700L);
        eq(700L, state.getBurnUntil(zombie), "burn deadline stored");
        expect(IllegalArgumentException.class, "untilMillis", () -> state.setBurnUntil(zombie, -1L),
                "negative burn deadline rejected");
        expect(NullPointerException.class, "zombieId", () -> state.setBurnUntil(null, 10L),
                "null zombie id rejected");
        expect(UnsupportedOperationException.class, null, () -> state.getBurnUntil().put(zombie, 1L),
                "burnUntil view is unmodifiable");
        state.removeBurnUntil(zombie);
        eq(0L, state.getBurnUntil(zombie), "burn deadline removed");

        state.beginRound(0);
        eq(2, state.getWaveGeneration(), "zero-wave round still bumps generation");
        eq(0, state.getWavesTotal(), "zero-wave round has no pending waves");
        check(!state.hasPendingWaves(), "zero-wave round is not pending");
        expect(IndexOutOfBoundsException.class, "waveIndex", () -> state.markWaveReleased(0),
                "zero-wave round rejects any release");

        state.beginRound(2);
        check(state.markWaveReleased(0), "wave 0 released");
        check(state.markWaveReleased(1), "wave 1 released");
        eq(2, state.getWavesSpawned(), "both waves counted");
        check(!state.hasPendingWaves(), "all waves released means no pending waves");

        state.setBurnUntil(zombie, 900L);
        state.setNextWaveAtMillis(300L);
        state.setSpawningWave(1, 10);
        state.resetForNewSession();
        eq(0, state.getWaveGeneration(), "reset clears waveGeneration");
        eq(0, state.getWavesSpawned(), "reset clears wavesSpawned");
        eq(0, state.getWavesTotal(), "reset clears wavesTotal");
        eq(0, state.getWavesReleased().length, "reset clears wavesReleased");
        eq(0L, state.getNextWaveAtMillis(), "reset clears nextWaveAtMillis");
        eq(0, state.getRoundSpawnIndex(), "reset clears roundSpawnIndex");
        eq(-1, state.getSpawningWaveIndex(), "reset clears spawningWaveIndex");
        eq(-1, state.getSpawningWaveAtSeconds(), "reset clears spawningWaveAtSeconds");
        check(state.getBurnUntil().isEmpty(), "reset clears burnUntil");
        check(!state.hasPendingWaves(), "reset leaves no pending waves");
        state.beginRound(1);
        eq(1, state.getWaveGeneration(), "generation restarts from zero after reset");
    }

    // ---------------------------------------------------------- WeaponState

    private static void testWeaponStateDefaultsAndWrites() {
        final UUID player = UUID.randomUUID();
        final UUID other = UUID.randomUUID();
        final WeaponState state = new WeaponState();

        check(state.getActiveBursts().isEmpty(), "weapon activeBursts starts empty");
        eq(0, state.getPendingBurstTasks(), "weapon pendingBurstTasks default 0");
        check(state.getFireCooldownUntilMillis().isEmpty(), "weapon cooldown map starts empty");
        check(state.getOutOfAmmoMessageAt().isEmpty(), "weapon outOfAmmoMessageAt starts empty");
        check(state.getArmorShopHintAt().isEmpty(), "weapon armorShopHintAt starts empty");
        eq(0L, state.getFireCooldownUntil(player, "rifle"), "unknown cooldown is 0");
        eq(0L, state.getOutOfAmmoMessageAt(player), "unknown out-of-ammo time is 0");
        eq(0L, state.getArmorShopHintAt(player), "unknown armor-shop hint time is 0");

        check(state.beginBurst(player), "beginBurst adds player");
        check(state.isBurstActive(player), "player is bursting");
        check(!state.isBurstActive(other), "other player is not bursting");
        check(!state.beginBurst(player), "duplicate beginBurst is a no-op");
        expect(UnsupportedOperationException.class, null, () -> state.getActiveBursts().add(other),
                "activeBursts view is unmodifiable");
        check(state.endBurst(player), "endBurst removes player");
        check(!state.endBurst(player), "endBurst on inactive player returns false");
        check(!state.isBurstActive(player), "player no longer bursting");
        expect(NullPointerException.class, "playerId", () -> state.beginBurst(null),
                "null burst player rejected");

        state.setPendingBurstTasks(2);
        eq(2, state.getPendingBurstTasks(), "pending burst task count stored");
        expect(IllegalArgumentException.class, "pendingBurstTasks", () -> state.setPendingBurstTasks(-1),
                "negative pending burst task count rejected");

        state.setFireCooldownUntil(player, " rifle ", 1200L);
        eq(1200L, state.getFireCooldownUntil(player, "rifle"), "cooldown stored under trimmed weapon id");
        eq(0L, state.getFireCooldownUntil(player, "shotgun"), "other weapon id isolated");
        eq(0L, state.getFireCooldownUntil(other, "rifle"), "other player isolated");
        state.setFireCooldownUntil(player, "rifle", 1500L);
        eq(1500L, state.getFireCooldownUntil(player, "rifle"), "cooldown overwritten");
        expect(IllegalArgumentException.class, "untilMillis", () -> state.setFireCooldownUntil(player, "rifle", -1L),
                "negative cooldown rejected");
        expect(IllegalArgumentException.class, "weaponId", () -> state.setFireCooldownUntil(player, "  ", 10L),
                "blank weapon id rejected");
        expect(NullPointerException.class, "weaponId", () -> state.setFireCooldownUntil(player, null, 10L),
                "null weapon id rejected");
        expect(NullPointerException.class, "playerId", () -> state.setFireCooldownUntil(null, "rifle", 10L),
                "null cooldown player rejected");

        final Map<UUID, Map<String, Long>> snapshot = state.getFireCooldownUntilMillis();
        expect(UnsupportedOperationException.class, null, () -> snapshot.put(other, Map.of()),
                "cooldown snapshot is unmodifiable");
        expect(UnsupportedOperationException.class, null, () -> snapshot.get(player).put("x", 1L),
                "nested cooldown snapshot is unmodifiable");
        state.setFireCooldownUntil(player, "shotgun", 2000L);
        check(!snapshot.get(player).containsKey("shotgun"), "cooldown snapshot is detached from later writes");
        eq(Long.valueOf(2000L), state.getFireCooldownUntilMillis().get(player).get("shotgun"),
                "fresh snapshot sees the new weapon cooldown");
        state.clearFireCooldowns(player);
        check(state.getFireCooldownUntilMillis().isEmpty(), "clearFireCooldowns(player) removes the player entry");
        state.setFireCooldownUntil(player, "rifle", 500L);
        state.setFireCooldownUntil(other, "shotgun", 600L);
        state.clearFireCooldowns();
        check(state.getFireCooldownUntilMillis().isEmpty(), "clearFireCooldowns() removes all entries");

        state.setOutOfAmmoMessageAt(player, 300L);
        eq(300L, state.getOutOfAmmoMessageAt(player), "out-of-ammo feedback time stored");
        eq(0L, state.getOutOfAmmoMessageAt(other), "out-of-ammo feedback time is per player");
        expect(IllegalArgumentException.class, "atMillis", () -> state.setOutOfAmmoMessageAt(player, -1L),
                "negative out-of-ammo time rejected");
        expect(UnsupportedOperationException.class, null, () -> state.getOutOfAmmoMessageAt().clear(),
                "out-of-ammo view is unmodifiable");

        state.setArmorShopHintAt(player, 400L);
        eq(400L, state.getArmorShopHintAt(player), "armor-shop hint time stored");
        eq(0L, state.getArmorShopHintAt(other), "armor-shop hint time is per player");
        expect(IllegalArgumentException.class, "atMillis", () -> state.setArmorShopHintAt(player, -1L),
                "negative armor-shop hint time rejected");
        expect(UnsupportedOperationException.class, null, () -> state.getArmorShopHintAt().clear(),
                "armor-shop hint view is unmodifiable");

        state.beginBurst(player);
        state.setPendingBurstTasks(1);
        state.setFireCooldownUntil(player, "rifle", 700L);
        state.resetForNewSession();
        check(state.getActiveBursts().isEmpty(), "reset clears activeBursts");
        eq(0, state.getPendingBurstTasks(), "reset clears pendingBurstTasks");
        check(state.getFireCooldownUntilMillis().isEmpty(), "reset clears cooldowns");
        check(state.getOutOfAmmoMessageAt().isEmpty(), "reset clears out-of-ammo times");
        check(state.getArmorShopHintAt().isEmpty(), "reset clears armor-shop hint times");
        eq(0L, state.getFireCooldownUntil(player, "rifle"), "reset clears per-weapon lookup");
    }

    // ------------------------------------------------------- LifecycleState

    private static void testLifecycleStateDefaultsAndWrites() {
        final LifecycleState state = new LifecycleState();
        eq(0, state.getCountdownLeft(), "lifecycle countdownLeft default 0");
        eq(30, state.getCountdownSeconds(), "lifecycle countdownSeconds default 30");
        eq(3, state.getRoundGapSeconds(), "lifecycle roundGapSeconds default 3");
        eq(3, state.getGameOverDelaySeconds(), "lifecycle gameOverDelaySeconds default 3");
        check(!state.isCleaningUp(), "lifecycle cleaningUp default false");
        check(!state.isRoundTransitionPending(), "lifecycle roundTransitionPending default false");
        eq(0L, state.getRoundStartedAtMillis(), "lifecycle roundStartedAtMillis default 0");
        eq(0L, state.getRoundsClockStartedAtMillis(), "lifecycle roundsClockStartedAtMillis default 0");
        check(!state.isRoundsClockRunning(), "lifecycle rounds clock not running by default");

        state.setCountdownSeconds(45);
        state.setRoundGapSeconds(5);
        state.setGameOverDelaySeconds(4);
        state.setCountdownLeft(45);
        state.setCleaningUp(true);
        state.setRoundTransitionPending(true);
        state.setRoundStartedAtMillis(1000L);
        state.setRoundsClockStartedAtMillis(500L);
        eq(45, state.getCountdownSeconds(), "countdownSeconds stored");
        eq(5, state.getRoundGapSeconds(), "roundGapSeconds stored");
        eq(4, state.getGameOverDelaySeconds(), "gameOverDelaySeconds stored");
        eq(45, state.getCountdownLeft(), "countdownLeft stored");
        check(state.isCleaningUp(), "cleaningUp stored");
        check(state.isRoundTransitionPending(), "roundTransitionPending stored");
        eq(1000L, state.getRoundStartedAtMillis(), "roundStartedAtMillis stored");
        eq(500L, state.getRoundsClockStartedAtMillis(), "roundsClockStartedAtMillis stored");
        check(state.isRoundsClockRunning(), "rounds clock running after a positive start time");

        expect(IllegalArgumentException.class, "countdownLeft", () -> state.setCountdownLeft(-1),
                "negative countdownLeft rejected");
        expect(IllegalArgumentException.class, "countdownSeconds", () -> state.setCountdownSeconds(-1),
                "negative countdownSeconds rejected");
        expect(IllegalArgumentException.class, "roundGapSeconds", () -> state.setRoundGapSeconds(-1),
                "negative roundGapSeconds rejected");
        expect(IllegalArgumentException.class, "gameOverDelaySeconds", () -> state.setGameOverDelaySeconds(-1),
                "negative gameOverDelaySeconds rejected");
        expect(IllegalArgumentException.class, "roundStartedAtMillis", () -> state.setRoundStartedAtMillis(-1L),
                "negative roundStartedAtMillis rejected");
        expect(IllegalArgumentException.class, "roundsClockStartedAtMillis",
                () -> state.setRoundsClockStartedAtMillis(-1L), "negative roundsClockStartedAtMillis rejected");
        state.setCountdownLeft(0);
        eq(0, state.getCountdownLeft(), "zero countdownLeft accepted");
        state.setCleaningUp(false);
        state.setRoundTransitionPending(false);
        state.setCleaningUp(true);
        state.setRoundTransitionPending(true);
        state.setRoundStartedAtMillis(1000L);
        state.setRoundsClockStartedAtMillis(500L);

        state.resetForNewSession();
        eq(0, state.getCountdownLeft(), "reset clears countdownLeft");
        check(!state.isCleaningUp(), "reset clears cleaningUp");
        check(!state.isRoundTransitionPending(), "reset clears roundTransitionPending");
        eq(0L, state.getRoundStartedAtMillis(), "reset clears roundStartedAtMillis");
        eq(0L, state.getRoundsClockStartedAtMillis(), "reset clears roundsClockStartedAtMillis");
        check(!state.isRoundsClockRunning(), "reset stops the rounds clock");
        eq(45, state.getCountdownSeconds(), "reset preserves configured countdownSeconds");
        eq(5, state.getRoundGapSeconds(), "reset preserves configured roundGapSeconds");
        eq(4, state.getGameOverDelaySeconds(), "reset preserves configured gameOverDelaySeconds");
    }

    // ------------------------------------------------- source wiring (R3-03)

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

    private static void testWiringSourceAssertions() {
        // scripts/test.ps1 pushes the project directory (09_AA复刻) as the cwd.
        final Path root = Path.of("plugin", "src", "main", "java", "io", "github", "zombiesaa");
        check(Files.isDirectory(root), "production source root resolves from the project root: " + root.toAbsolutePath());
        final String pluginSource = readSource(root.resolve("bootstrap").resolve("ZombiesAAPlugin.java"));
        final String baseSource = readSource(root.resolve("runtime").resolve("RuntimeSupport.java"));
        final String runtimeSource = readSource(root.resolve("runtime").resolve("GameRuntime.java"));

        // --- ZombiesAAPlugin: exactly one GameManager, then one GameRuntime
        eq(1, countOccurrences(pluginSource, "new GameManager("),
                "ZombiesAAPlugin constructs GameManager exactly once");
        check(pluginSource.contains("gameManager = new GameManager(this, worldManager);"),
                "the original GameManager construction expression is unchanged");
        eq(1, countOccurrences(pluginSource, "new GameRuntime("),
                "ZombiesAAPlugin constructs GameRuntime exactly once");
        check(pluginSource.contains("gameRuntime = new GameRuntime(gameManager);"),
                "GameRuntime wraps the existing GameManager instance");
        final int managerAt = pluginSource.indexOf("new GameManager(");
        final int runtimeAt = pluginSource.indexOf("new GameRuntime(");
        check(managerAt >= 0 && runtimeAt > managerAt, "GameManager is constructed before GameRuntime");
        check(pluginSource.contains("public GameRuntime getGameRuntime()"), "plugin exposes getGameRuntime()");
        check(pluginSource.contains("public GameManager getGameManager()"), "plugin keeps getGameManager()");
        check(!pluginSource.contains("registerEvents(gameRuntime"), "GameRuntime is never registered as a listener");
        check(!pluginSource.contains("new M4Runtime("), "plugin does not create a second M4Runtime");
        check(!pluginSource.contains("gameRuntime.shutdown"), "onDisable does not add a runtime shutdown");
        eq(1, countOccurrences(pluginSource, "gameManager.shutdown()"),
                "GameManager.shutdown() is still called exactly once");
        eq(1, countOccurrences(pluginSource, "registerEvents(gameManager.m4Runtime(), this)"),
                "M4Runtime is still registered exactly once by the plugin");

        // --- production-wide singleton construction sites
        int managerConstructors = 0;
        int m4Constructors = 0;
        try (Stream<Path> files = Files.walk(root)) {
            final List<Path> javaFiles = files.filter(path -> path.toString().endsWith(".java")).toList();
            check(!javaFiles.isEmpty(), "production source walk finds java files");
            for (final Path file : javaFiles) {
                final String source = readSource(file);
                managerConstructors += countOccurrences(source, "new GameManager(");
                m4Constructors += countOccurrences(source, "new M4Runtime(");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root.toAbsolutePath() + " (" + ex.getMessage() + ")");
        }
        eq(1, managerConstructors, "production sources contain exactly one `new GameManager(` call site");
        eq(1, m4Constructors, "production sources contain exactly one `new M4Runtime(` call site");
        eq(1, countOccurrences(baseSource, "new M4Runtime("),
                "the single M4Runtime is created by RuntimeSupport");
        check(baseSource.contains("this.m4Runtime = new M4Runtime(owner, plugin, weaponItems, skillItems);"),
                "M4Runtime still receives the one owning GameManager (owner) and the same dependencies");

        // --- GameRuntime stays a plain composition root without plugin/manager knowledge
        check(!runtimeSource.contains("import io.github.zombiesaa.ZombiesAAPlugin;"),
                "GameRuntime does not import ZombiesAAPlugin");
        check(!runtimeSource.contains("import io.github.zombiesaa.runtime.GameManager;"),
                "GameRuntime does not import GameManager");
        check(!runtimeSource.contains("new GameManager("), "GameRuntime never creates a GameManager");
        check(!runtimeSource.contains("new M4Runtime("), "GameRuntime never creates an M4Runtime");
        check(!runtimeSource.contains("registerEvents"), "GameRuntime never registers listeners");
        check(runtimeSource.contains("services.register(GameContext.class, context);"),
                "GameRuntime registers the context under GameContext");
        check(runtimeSource.contains("services.register(GameRuntime.class, this);"),
                "GameRuntime registers itself under GameRuntime");

        // --- RuntimeSupport implements the read-only port over its live fields
        check(baseSource.contains("import io.github.zombiesaa.runtime.GameContext;"),
                "RuntimeSupport imports the GameContext port");
        check(baseSource.contains("public final class RuntimeSupport implements GameContext"),
                "RuntimeSupport implements GameContext");
        check(baseSource.contains("return Collections.unmodifiableMap(maps);"),
                "maps() returns a live unmodifiable view");
        check(baseSource.contains("public MapRules currentMapRules()"),
                "P2 currentMapRules() accessor is kept");
        eq(1, countOccurrences(baseSource, "return currentMapRules();"),
                "mapRules() delegates to currentMapRules()");
        check(baseSource.contains("return MapRuleResolver.forMap(activeMap);"),
                "currentMapRules() still resolves from the active map on every call");
        check(baseSource.contains("public MapRules mapRules()"), "mapRules() port method is implemented");
        check(baseSource.contains("activeSpawn == null ? null : activeSpawn.clone()"),
                "activeSpawn() keeps the defensive-clone contract");
        check(baseSource.contains("public boolean cleaningUp()"), "cleaningUp() port method is implemented");
        check(baseSource.contains("public Map<UUID, TrackedZombie> zombies() {"),
                "zombies() is implemented directly in RuntimeSupport after R4-04 moved the old WeaponCombat accessor");
        check(!baseSource.contains("Collections.unmodifiableMap(zombies)"),
                "zombies() returns the one live backing map (not copied or wrapped)");
    }

    public static void main(final String[] args) {
        testRegistryRegisterAndLookup();
        testRegistryDuplicateAndReplace();
        testRegistryNullAndTypeValidation();
        testRegistryTypesSnapshotAndClear();
        testGameRuntimeRegistersContextAndSelf();
        testSessionStateDefaults();
        testSessionStateWritesAndReset();
        testHudStateDefaultsAndWrites();
        testMapStateDefaultsAndWrites();
        testZombieStateDefaultsAndWrites();
        testWeaponStateDefaultsAndWrites();
        testLifecycleStateDefaultsAndWrites();
        testWiringSourceAssertions();
        System.out.println("RUNTIME_SKELETON_SELFTEST_PASS=" + passed);
    }
}
