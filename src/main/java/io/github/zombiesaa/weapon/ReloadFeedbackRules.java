package io.github.zombiesaa.weapon;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;

/**
 * Pure rules for firearm reload feedback (2026-12-20 task-50 "枪械换弹体验").
 *
 * <p><b>What changed:</b></p>
 * <ul>
 *   <li>Reload completion: the {@code BLOCK_NOTE_BLOCK_PLING} sound and the
 *       {@code "<Weapon> reloaded (...)"} actionbar are gone; only the
 *       {@code ITEM_CROSSBOW_LOADING_END} sound stays (handled in
 *       {@code GameManager.tickSession}).</li>
 *   <li>Left-click with a full magazine: silently ignored -- no
 *       {@code "magazine is full."} actionbar, no sound, no reload
 *       ({@link #magazineIsFull(WeaponType, WeaponState)}).</li>
 *   <li>Holding a gun that is reloading: the actionbar shows red bold
 *       {@code RELOADING} ({@link #RELOADING_TEXT}) for as long as that exact
 *       gun is held and its own reload is still running. Switching to a gun
 *       that is not reloading, reload completion, or going down clears it.
 *       Transient feedback (e.g. {@code "Already reloading..."} on another
 *       left click) owns the bar for its hold window, after which
 *       {@code RELOADING} resumes.</li>
 *   <li>Kept unchanged: {@code "Already reloading..."}, {@code "No reserve
 *       ammo."} and the reload-start {@code ENTITY_HORSE_GALLOP} sound.</li>
 * </ul>
 *
 * <p>Pure Java (only {@link WeaponType} / {@link WeaponState}, no Bukkit
 * types) so the display state machine is covered by the dependency-free
 * weapon self-test. {@code HudManager} builds the Adventure component
 * (red + bold) from {@link #RELOADING_TEXT} and drives the per-player state;
 * {@code WeaponCombat} uses {@link #magazineIsFull} for the silent full-mag
 * click gate.</p>
 */
public final class ReloadFeedbackRules {
    /** Exact actionbar text while holding a reloading gun. */
    public static final String RELOADING_TEXT = "RELOADING";

    /** What one HUD tick must do with a participant's actionbar. */
    public enum ActionBarAction {
        /** Leave the actionbar alone. */
        NONE,
        /** Send (or refresh) the red bold {@code RELOADING} actionbar. */
        SHOW_RELOADING,
        /** Clear the actionbar because the reload indicator has ended. */
        CLEAR
    }

    private ReloadFeedbackRules() {
    }

    /**
     * True when a left click on a firearm with a completely full magazine must
     * be silently ignored: no {@code "magazine is full."} actionbar, no sound,
     * and no reload is started. Mirrors the {@code WeaponState#beginReload}
     * precondition for the magazine side of the gate.
     */
    public static boolean magazineIsFull(final WeaponType type, final WeaponState state) {
        return type != null && state != null && type.isFirearm() && state.getType() == type
                && state.getAmmoInMagazine() >= type.getMagazineSize();
    }

    /**
     * Whether the persistent {@code RELOADING} actionbar applies to a
     * participant at {@code now}: the session is RUNNING, the participant is
     * not downed, they are holding a firearm, and that exact held gun's own
     * state is currently reloading (its reload has not reached completion
     * yet). A reload running on a gun that is NOT currently held never shows
     * the indicator.
     */
    public static boolean showsReloadingIndicator(final boolean sessionRunning, final boolean downed,
                                                   final WeaponType heldType, final WeaponState heldState,
                                                   final long now) {
        if (!sessionRunning || downed || heldType == null || heldState == null || !heldType.isFirearm()) {
            return false;
        }
        if (heldState.getType() != heldType) {
            return false;
        }
        return heldState.isReloading(now);
    }

    /**
     * Per-HUD-tick actionbar decision.
     *
     * @param showReloading     {@link #showsReloadingIndicator} for this tick
     * @param wasShowing        whether the RELOADING indicator was already put on screen for this player
     * @param feedbackHoldActive whether a transient feedback message still owns the actionbar
     * @return {@link ActionBarAction#SHOW_RELOADING} while reloading and no
     *         feedback hold is active (re-sent every HUD tick so the bar stays
     *         visible); {@link ActionBarAction#CLEAR} on the first tick the
     *         reload indicator no longer applies unless a transient feedback
     *         message is currently on screen (then {@link ActionBarAction#NONE},
     *         the existing hold-expiry logic clears that message);
     *         {@link ActionBarAction#NONE} otherwise
     */
    public static ActionBarAction actionBarAction(final boolean showReloading, final boolean wasShowing,
                                                  final boolean feedbackHoldActive) {
        if (showReloading) {
            return feedbackHoldActive ? ActionBarAction.NONE : ActionBarAction.SHOW_RELOADING;
        }
        if (wasShowing && !feedbackHoldActive) {
            return ActionBarAction.CLEAR;
        }
        return ActionBarAction.NONE;
    }
}
