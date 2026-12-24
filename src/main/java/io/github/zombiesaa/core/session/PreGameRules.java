package io.github.zombiesaa.core.session;

import io.github.zombiesaa.core.content.WeaponType;

/**
 * Fixed values for the separate preparation-phase (COUNTDOWN) loadout.
 *
 * <p>The pre-game hotbar is not the in-game preset: slot 1 holds a blank Guide
 * book, the normal pistol slot holds a usable Pistol with a 10-round magazine
 * and 999 reserve rounds, and the centre slot holds Settings. Starting round 1
 * replaces this with the normal in-game loadout (Knife + Pistol 10/300 +
 * placeholders) and clears any pre-game shots/reload state.</p>
 */
public final class PreGameRules {
    public static final int PISTOL_MAGAZINE = 10;
    public static final int PISTOL_RESERVE = 999;
    public static final long RETURN_TO_LOBBY_DELAY_TICKS = 60L;

    private PreGameRules() {
    }

    /** Only the Pistol may be fired/reloaded before the game enters RUNNING. */
    public static boolean isCountdownUsable(final WeaponType type) {
        return type == WeaponType.PISTOL;
    }
}
