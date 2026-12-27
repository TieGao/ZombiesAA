package io.github.zombiesaa.runtime;

import io.github.zombiesaa.api.CompanionActions;
import io.github.zombiesaa.api.CompanionCommandHandler;
import io.github.zombiesaa.api.CompanionMenuProvider;
import io.github.zombiesaa.api.CompanionProvider;
import io.github.zombiesaa.api.GameView;
import io.github.zombiesaa.api.ZombiesAAApi;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;

/** Runtime implementation of the public extension API. */
public final class ZombiesAAApiImpl implements ZombiesAAApi {
    private final GameManager manager;
    private final CompanionBridge companionBridge;
    private final CompanionActions actions;

    public ZombiesAAApiImpl(final GameManager manager, final CompanionBridge companionBridge) {
        this.manager = manager;
        this.companionBridge = companionBridge;
        this.actions = new CompanionActionsImpl(manager);
    }

    @Override
    public GameView game() {
        return new GameViewImpl(manager);
    }

    @Override
    public CompanionActions actions() {
        return actions;
    }

    @Override
    public void registerCompanionProvider(final CompanionProvider provider) {
        companionBridge.registerProvider(provider);
    }

    @Override
    public void registerCompanionMenu(final CompanionMenuProvider provider) {
        companionBridge.registerMenu(provider);
    }

    @Override
    public void registerCompanionCommand(final CompanionCommandHandler handler) {
        companionBridge.registerCommand(handler);
    }

    @Override
    public void unregisterCompanionProvider() {
        companionBridge.registerProvider(null);
    }

    @Override
    public void unregisterCompanionMenu() {
        companionBridge.registerMenu(null);
    }

    @Override
    public void unregisterCompanionCommand() {
        companionBridge.registerCommand(null);
    }

    @Override
    public boolean hasCompanionProvider() {
        return companionBridge.hasProvider();
    }

    @Override
    public boolean openCompanionMenu(final Player player) {
        return companionBridge.openMenu(player, game());
    }

    @Override
    public List<String> companionTabComplete(final CommandSender sender, final String[] args) {
        return companionBridge.tabComplete(sender, args);
    }
}
