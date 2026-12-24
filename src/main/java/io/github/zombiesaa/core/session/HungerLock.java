package io.github.zombiesaa.core.session;

/**
 * Pure hunger-lock rules (task-43). Kept free of Bukkit so the
 * {@code GameCoreSelfTest} suite can pin the locked values without loading the
 * Paper API.
 *
 * <p>While an AA session exists every participant's hunger is pinned to full:
 * {@code foodLevel = 20} and {@code saturation = 20.0}. The HUD layer enforces
 * it on every 0.5 s HUD tick and the runtime calls the same lock on the
 * revive / rejoin / forcejoin / round-start paths, so sprinting, jumping, being
 * hit or being teleported can never leave a participant hungry during the
 * match. Lobby players (no active session) are never touched; the pre-game
 * food/saturation values are restored by the normal snapshot restore.</p>
 */
public final class HungerLock {
    /** Locked food level (vanilla maximum). */
    public static final int FOOD_LEVEL = 20;
    /** Locked saturation (vanilla maximum at food level 20). */
    public static final float SATURATION = 20.0f;

    private HungerLock() {
    }

    /**
     * True when the given vanilla hunger values already match the lock.
     * A small epsilon is used for the float saturation so a value written as
     * {@link #SATURATION} is recognised without redundant writes.
     */
    public static boolean isLocked(final int foodLevel, final float saturation) {
        return foodLevel == FOOD_LEVEL
                && Float.isFinite(saturation)
                && Math.abs(saturation - SATURATION) <= 0.0001f;
    }
}
