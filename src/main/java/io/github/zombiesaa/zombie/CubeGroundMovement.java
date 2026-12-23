package io.github.zombiesaa.zombie;

import io.github.zombiesaa.compat.CubeMobCompat;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.util.Vector;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Predicate;

/**
 * Runtime wiring for {@link CubeGroundRules}: turns a vanilla Slime /
 * MagmaCube body into a normal ground walker.
 *
 * <p><b>Why reflection is needed.</b> In Paper 26.2 every cube mob is an
 * {@code AbstractCubeMob} (26.1.x has only the Slime/MagmaCube hierarchy —
 * see {@link CubeMobCompat}); its constructor hard-wires
 * {@code AbstractCubeMob$CubeMobMoveControl}, whose {@code tick()} can only
 * hop (it calls {@code JumpControl#jump}). There is no Bukkit API to replace
 * that controller. The server's ordinary ground mobs (Zombie et al.) use the
 * base {@code MoveControl}, whose {@code tick()} implements normal walking
 * and the zombie-style jump request when a path rises more than the step
 * height. This class installs that base controller on the cube's NMS handle
 * and clears the cube's own goals — those goals cast
 * {@code getMoveControl()} back to {@code CubeMobMoveControl} and would
 * otherwise throw. AI/aware stay enabled so {@code PathNavigation} and the
 * new {@code MoveControl} tick normally; {@code ZombieManager} drives
 * {@code getPathfinder().moveTo(...)} exactly like an ordinary zombie.</p>
 *
 * <p><b>Step-up (2026-12-22 follow-up).</b> The step-height attribute is the
 * zombie default 0.6, so vanilla {@code Entity#collide} never snaps a cube up a
 * full block. When the ground {@code MoveControl} meets a one-block ledge it
 * asks {@code JumpControl} to jump, which fires Paper's
 * {@code EntityJumpEvent}. {@code ZombieManager.handleEntityJump} cancels that
 * event for cube kinds (suppressing {@code AbstractCubeMob#jumpFromGround} and
 * the MagmaCube's {@code 0.42 + 0.1×Size} jump power) and calls
 * {@link #applyZombieStepJump(LivingEntity)} instead: the same flat 0.42
 * upward velocity a zombie gets, keeping the current horizontal velocity. The
 * cube then rises over several ticks and lands on the step — the zombie walk
 * up, without any instant teleport and without hop-walking on flat ground.</p>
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
                    + ", stepHeight=" + CubeGroundRules.STEP_HEIGHT
                    + ", stepUpJump=" + CubeGroundRules.STEP_UP_JUMP_POWER);
        }

        static Result fail(final String detail) {
            return new Result(false, detail == null ? "unknown" : detail);
        }
    }

    /**
     * Installs zombie-style ground movement on {@code entity}. The entity must
     * be a Slime/Magma Cube (see {@link CubeMobCompat}) and a {@link Mob};
     * every production cube kind is both.
     */
    public static Result install(final LivingEntity entity) {
        if (!CubeMobCompat.isCube(entity) || !(entity instanceof Mob mob)) {
            return Result.fail("not an AbstractCubeMob/Mob");
        }
        try {
            // 1. Same step height as a zombie (vanilla default 0.6):
            //    PathNavigation's node evaluator and the physics auto-step both
            //    read Mob#maxUpStep(), which reads this attribute
            //    (LivingEntity#maxUpStep -> Attributes.STEP_HEIGHT). Do NOT use
            //    1.0 here: that lets vanilla collide() snap a cube up a full
            //    block in one tick (the "teleport on steps" report). At 0.6 the
            //    ground MoveControl asks JumpControl for the normal zombie
            //    step-up hop when the path rises a full block.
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

    /**
     * Zombie-style step-up hop: vertical velocity {@link CubeGroundRules#STEP_UP_JUMP_POWER}
     * (0.42, the vanilla jump strength a zombie gets from {@code getJumpPower()}),
     * horizontal velocity untouched. Called from the {@code EntityJumpEvent}
     * handler instead of the cube's own {@code jumpFromGround()}, because the
     * MagmaCube override would add {@code 0.1 × Size} and launch large cubes
     * far too high. The event itself is cancelled so the size-scaled vanilla
     * jump never runs; the velocity set here is used by the same tick's
     * {@code travel()}.
     */
    public static void applyZombieStepJump(final LivingEntity entity) {
        if (entity == null || entity.isDead() || !entity.isValid()) {
            return;
        }
        final Vector velocity = entity.getVelocity();
        entity.setVelocity(new Vector(velocity.getX(), CubeGroundRules.STEP_UP_JUMP_POWER, velocity.getZ()));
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
