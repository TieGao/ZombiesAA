package io.github.zombiesaa.api;

import org.bukkit.entity.Player;

/** Optional companion settings-menu entry opened from the game settings GUI. */
public interface CompanionMenuProvider {

    /** Whether this provider currently has a usable menu/container. */
    boolean isAvailable();

    /** Opens the companion menu for {@code viewer}; called on the main thread. */
    void open(final Player viewer, final GameView view);
}
