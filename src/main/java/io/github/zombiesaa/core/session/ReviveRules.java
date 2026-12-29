package io.github.zombiesaa.core.session;

/**
 * Pure revive rules (task-34). Kept free of Bukkit so pure callers
 * suite can pin them without loading the Paper API.
 *
 * <p>The hold-Shift rescue and Team Machine Full Revive paths bring the
 * participant back at <b>half</b> of their maximum health, never below
 * {@link #MIN_HEALTH} HP. The next-round auto revive restores <b>full</b>
 * health (Hypixel parity, see {@link #roundStartHealth(double)}). The
 * {@code MAX_HEALTH} attribute itself is still set to the full value.
 * {@code /rejoin} does not use this rule.</p>
 */
public final class ReviveRules {
    /** Lower bound for a revived participant's health. */
    public static final double MIN_HEALTH = 1.0;

    private ReviveRules() {
    }

    /**
     * Health a revived participant gets back: 50% of {@code maxHealth}, with
     * a floor of {@link #MIN_HEALTH}. A non-finite or non-positive input also
     * yields the floor (never NaN / a negative health value).
     */
    public static double reviveHealth(final double maxHealth) {
        if (!Double.isFinite(maxHealth) || maxHealth <= 0.0) {
            return MIN_HEALTH;
        }
        return Math.max(MIN_HEALTH, maxHealth * 0.5);
    }

    /**
     * Health a participant gets back from the next-round auto revive:
     * <b>full</b> maximum health (Hypixel parity), with the same
     * {@link #MIN_HEALTH} floor for non-finite / non-positive input.
     */
    public static double roundStartHealth(final double maxHealth) {
        if (!Double.isFinite(maxHealth) || maxHealth <= 0.0) {
            return MIN_HEALTH;
        }
        return Math.max(MIN_HEALTH, maxHealth);
    }
}
