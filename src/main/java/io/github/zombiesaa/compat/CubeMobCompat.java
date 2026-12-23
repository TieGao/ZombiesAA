package io.github.zombiesaa.compat;

import org.bukkit.entity.Entity;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Slime;
import org.bukkit.event.entity.EntityEvent;
import org.bukkit.event.entity.SlimeSplitEvent;

/**
 * Version bridge for the cube-mob API.
 *
 * <p>Paper 26.2 introduced {@code org.bukkit.entity.AbstractCubeMob} as the
 * common super-interface of {@link Slime} and {@link MagmaCube}; from that
 * version on {@link MagmaCube} no longer extends {@link Slime}. 26.1.x only
 * has the older {@code Slime -> MagmaCube} hierarchy. This class never puts
 * {@code AbstractCubeMob} in a constant pool: the two {@code instanceof}
 * branches below resolve against the interface that exists on the running
 * server, so one jar covers both API families.</p>
 *
 * <p>The size getters/setters keep Paper 26.2's convention: {@code getSize()}
 * returns the internal size (NBT Size + 1, minimum 1) and {@code setSize()}
 * clamps to 1..127. Callers convert with
 * {@code CubeSplitRules.nbtSize/apiSize} exactly as before.</p>
 */
public final class CubeMobCompat {
    private CubeMobCompat() {
    }

    /** True for a Slime or a Magma Cube on every supported server version. */
    public static boolean isCube(final Object entity) {
        return entity instanceof Slime || entity instanceof MagmaCube;
    }

    /**
     * Raw {@code getSize()} value of a cube mob, or {@code -1} when
     * {@code entity} is not a cube mob.
     */
    public static int getApiSize(final Entity entity) {
        if (entity instanceof Slime slime) {
            return slime.getSize();
        }
        if (entity instanceof MagmaCube magma) {
            return magma.getSize();
        }
        return -1;
    }

    /**
     * Calls {@code setSize(apiSize)} with Paper 26.2's internal-size
     * convention. Returns {@code false} when {@code entity} is not a cube mob.
     */
    public static boolean setApiSize(final Entity entity, final int apiSize) {
        if (entity instanceof Slime slime) {
            slime.setSize(apiSize);
            return true;
        }
        if (entity instanceof MagmaCube magma) {
            magma.setSize(apiSize);
            return true;
        }
        return false;
    }

    /**
     * Entity of a {@link SlimeSplitEvent} without linking against the covariant
     * {@code SlimeSplitEvent#getEntity()} return type that changed in 26.2
     * ({@code Slime} -> {@code AbstractCubeMob}). {@link EntityEvent#getEntity()}
     * returns the plain {@link Entity} on every version and dispatches through
     * the event's bridge method at runtime.
     */
    public static Entity slimeSplitEntity(final SlimeSplitEvent event) {
        return ((EntityEvent) event).getEntity();
    }
}
