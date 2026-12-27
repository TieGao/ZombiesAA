package io.github.zombiesaa.api;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * Public extension API exposed by the ZombiesAA plugin.
 *
 * <p>The companion plugin depends only on this package. It registers its
 * provider/menu/command services here; the main plugin keeps ownership of
 * session lifecycle, economy, combat and map rules.</p>
 */
public interface ZombiesAAApi {

    GameView game();

    CompanionActions actions();

    void registerCompanionProvider(final CompanionProvider provider);

    void registerCompanionMenu(final CompanionMenuProvider provider);

    void registerCompanionCommand(final CompanionCommandHandler handler);

    void unregisterCompanionProvider();

    void unregisterCompanionMenu();

    void unregisterCompanionCommand();

    boolean hasCompanionProvider();

    boolean openCompanionMenu(final Player player);

    List<String> companionTabComplete(final CommandSender sender, final String[] args);
}
