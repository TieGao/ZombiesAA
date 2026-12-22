package io.github.zombiesaa.zombie;

import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AbstractCubeMob;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Predicate;

/**
 * Runtime wiring for {@link CubeGroundRules}: turns a vanilla Slime /
 * MagmaCube body into a normal ground walker.
 *
 * <p><b>Why reflection is needed.</b> In Paper 26.2 every cube mob is an
 * {@code AbstractCubeMob}; its constructor hard-wires
 * {@code AbstractCubeMob$CubeMobMoveControl}, whose {@code tick()} can only
 * hop (it calls {@code JumpControl#jump}). There is no Bukkit API to replace
 * that controller. The server's ordinary ground mobs (Zombie et al.) use the
 * base {@code MoveControl}, whose {@code tick()} implements normal walking
 * and one-block stepping. This class installs that base controller on the
 * cube's NMS handle and clears the cube's own goals — those goals cast
 * {@code getMoveControl()} back to {@code CubeMobMoveControl} and would
 * otherwise throw. AI/aware stay enabled so {@code PathNavigation} and the
 * new {@code MoveControl} tick normally; {@code ZombieManager} drives
 * {@code getPathfinder().moveTo(...)} exactly like an ordinary zombie.</p>
 *
 * <p>If a server update ever moves or renames the NMS fields, {@link #install}
 * returns a failed {@link Result} with the concrete exception; the caller logs
 * it and the runtime selftest fails before deployment.</p>
 */
public final class CubeGroundMovement {
    private static final String NMS_MOB = "net.minecraft.world.entity.Mob";
    private static final String NMS_MOVE_CONTROL =
            "net.minecraft.world.entity.ai.control.MoveControl";

    private CubeGroundMovement() {
    }

    /** Outcome of one installation attempt (a failure carries the exception detail for the log/selftest). */
    public record Result(boolean success, String detail) {
        static Result ok() {
            return new Result(true, "moveControl=" + NMS_MOVE_CONTROL
                    + ", stepHeight=" + CubeGroundRules.STEP_HEIGHT);
        }

        static Result fail(final String detail) {
            return new Result(false, detail == null ? "unknown" : detail);
        }
    }

    /**
     * Installs zombie-style ground movement on {@code entity}. The entity must
     * be a Bukkit {@link AbstractCubeMob} and a {@link Mob}; every production
     * cube kind is both.
     */
    public static Result install(final LivingEntity entity) {
        if (!(entity instanceof AbstractCubeMob) || !(entity instanceof Mob mob)) {
            return Result.fail("not an AbstractCubeMob/Mob");
        }
        try {
            // 1. One-block step: PathNavigation's node evaluator and the
            //    physics auto-step both read Mob#maxUpStep(), which reads this
            //    attribute (LivingEntity#maxUpStep -> Attributes.STEP_HEIGHT).
            final AttributeInstance stepHeight = mob.getAttribute(Attribute.STEP_HEIGHT);
            if (stepHeight != null) {
                stepHeight.setBaseValue(CubeGroundRules.STEP_HEIGHT);
            }

            // 2. Replace the hop-only controller with the base walking one.
            final Method getHandle = entity.getClass().getMethod("getHandle");
            final Object handle = getHandle.invoke(entity);
            final ClassLoader loader = handle.getClass().getClassLoader();
            final Class<?> mobClass = Class.forName(NMS_MOB, false, loader);
            if (!mobClass.isInstance(handle)) {
                return Result.fail("handle is not " + NMS_MOB);
            }
            final Class<?> moveControlClass = Class.forName(NMS_MOVE_CONTROL, false, loader);
            final Constructor<?> constructor = moveControlClass.getConstructor(mobClass);
            final Object groundMoveControl = constructor.newInstance(handle);
            final Field moveControlField = findField(handle.getClass(), "moveControl");
            if (moveControlField == null) {
                return Result.fail("NMS field moveControl not found");
            }
            moveControlField.setAccessible(true);
            moveControlField.set(handle, groundMoveControl);

            // 3. Cube goals assume CubeMobMoveControl and would ClassCastException.
            //    Clearing them leaves only our Pathfinder lane; manual melee and
            //    target selection live in ZombieManager.
            clearGoals(handle, "goalSelector");
            clearGoals(handle, "targetSelector");

            // 4. PathNavigation and MoveControl only tick while the mob is
            //    aware and AI is enabled.
            mob.setAI(true);
            mob.setAware(true);
            return Result.ok();
        } catch (final ReflectiveOperationException | RuntimeException ex) {
            return Result.fail(ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    /** Walks the NMS class hierarchy because moveControl lives on {@code net.minecraft.world.entity.Mob}. */
    private static Field findField(final Class<?> type, final String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                return current.getDeclaredField(name);
            } catch (final NoSuchFieldException ignored) {
                // keep walking up to Mob
            }
        }
        return null;
    }

    /** Removes every goal from a {@code GoalSelector}; both selectors expose {@code removeAllGoals(Predicate)}. */
    private static void clearGoals(final Object handle, final String fieldName)
            throws ReflectiveOperationException {
        final Field selectorField = findField(handle.getClass(), fieldName);
        if (selectorField == null) {
            return;
        }
        selectorField.setAccessible(true);
        final Object selector = selectorField.get(handle);
        if (selector == null) {
            return;
        }
        final Method removeAll = selector.getClass().getMethod("removeAllGoals", Predicate.class);
        removeAll.invoke(selector, (Predicate<Object>) goal -> true);
    }
}
