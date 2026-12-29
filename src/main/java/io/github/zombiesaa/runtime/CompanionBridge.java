package io.github.zombiesaa.runtime;

import io.github.zombiesaa.api.CompanionCommandHandler;
import io.github.zombiesaa.api.CompanionMenuProvider;
import io.github.zombiesaa.api.CompanionProvider;
import io.github.zombiesaa.api.CompanionStartRequest;
import io.github.zombiesaa.api.GameView;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Main-plugin side of the optional companion extension.
 *
 * <p>Owns only registration and validation. It contains no AI and no
 * companion-specific configuration; the companion plugin implements those.</p>
 */
public final class CompanionBridge {
    private final Plugin plugin;
    private volatile CompanionProvider provider;
    private volatile CompanionMenuProvider menu;
    private volatile CompanionCommandHandler command;

    public CompanionBridge(final Plugin plugin) {
        this.plugin = plugin;
    }

    public void registerProvider(final CompanionProvider newProvider) {
        if (provider != null && newProvider != null && provider != newProvider) {
            plugin.getLogger().warning("Replacing an already registered companion provider");
        }
        provider = newProvider;
    }

    public void registerMenu(final CompanionMenuProvider newMenu) {
        menu = newMenu;
    }

    public void registerCommand(final CompanionCommandHandler newCommand) {
        command = newCommand;
    }

    public boolean hasProvider() {
        return provider != null;
    }

    public boolean hasMenu() {
        return menu != null && menu.isAvailable();
    }

    /** True if {@code uuid} is currently managed by the registered companion provider. */
    public boolean isCompanion(final UUID uuid) {
        final CompanionProvider current = provider;
        if (current == null || uuid == null) {
            return false;
        }
        try {
            return current.isCompanion(uuid);
        } catch (final Throwable ignored) {
            return false;
        }
    }

    /**
     * Asks the companion provider for extra players. Any malformed return
     * value is ignored rather than preventing a normal human game from
     * starting.
     */
    public List<Player> provideCompanions(final CompanionStartRequest request) {
        final CompanionProvider current = provider;
        if (current == null || request == null) {
            return List.of();
        }
        try {
            final List<Player> supplied = current.provideCompanions(request);
            if (supplied == null || supplied.isEmpty()) {
                return List.of();
            }
            final Set<UUID> seen = new HashSet<>(request.humanPlayerIds());
            final List<Player> accepted = new ArrayList<>();
            for (final Player player : supplied) {
                if (player == null || !player.isOnline()) {
                    plugin.getLogger().warning("Companion provider returned a null/offline player; ignored");
                    continue;
                }
                if (!seen.add(player.getUniqueId())) {
                    plugin.getLogger().warning("Companion provider returned a duplicate player "
                            + player.getName() + "; ignored");
                    continue;
                }
                accepted.add(player);
            }
            return List.copyOf(accepted);
        } catch (final Throwable error) {
            plugin.getLogger().log(Level.SEVERE,
                    "Companion provider failed; starting with human players only", error);
            return List.of();
        }
    }

    public void notifySessionStarted(final GameView view) {
        final CompanionProvider current = provider;
        if (current == null) {
            return;
        }
        try {
            current.onSessionStarted(view);
        } catch (final Throwable error) {
            plugin.getLogger().log(Level.WARNING, "Companion session-start callback failed", error);
        }
    }

    public void notifySessionEnded(final UUID sessionId) {
        final CompanionProvider current = provider;
        if (current == null) {
            return;
        }
        try {
            current.onSessionEnded(sessionId);
        } catch (final Throwable error) {
            plugin.getLogger().log(Level.WARNING, "Companion session-end callback failed", error);
        }
    }

    public boolean despawnCompanion(final UUID uuid) {
        final CompanionProvider current = provider;
        if (current == null || uuid == null) {
            return false;
        }
        try {
            return current.despawnCompanion(uuid);
        } catch (final Throwable error) {
            plugin.getLogger().log(Level.WARNING, "Companion despawn callback failed", error);
            return false;
        }
    }

    public boolean openMenu(final Player player, final GameView view) {
        final CompanionMenuProvider current = menu;
        if (current == null || !current.isAvailable() || player == null) {
            return false;
        }
        current.open(player, view);
        return true;
    }

    public boolean handleCommand(final CommandSender sender, final String[] args) {
        final CompanionCommandHandler current = command;
        return current != null && current.handle(sender, args);
    }

    public List<String> tabComplete(final CommandSender sender, final String[] args) {
        final CompanionCommandHandler current = command;
        return current == null ? List.of() : current.tabComplete(sender, args);
    }
}
