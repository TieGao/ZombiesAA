package io.github.zombiesaa;

import io.github.zombiesaa.game.GameListener;
import io.github.zombiesaa.game.GameManager;
import io.github.zombiesaa.lobby.LobbyManager;
import io.github.zombiesaa.party.PartyCommand;
import io.github.zombiesaa.party.PartyListener;
import io.github.zombiesaa.party.PartyManager;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class ZombiesAAPlugin extends JavaPlugin {
    private WorldManager worldManager;
    private PartyManager partyManager;
    private GameManager gameManager;
    private LobbyManager lobbyManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        worldManager = new WorldManager(this);
        worldManager.loadConfiguredWorlds();

        partyManager = new PartyManager(
                getConfig().getInt("party.max-size", 4),
                getConfig().getLong("party.invite-timeout-seconds", 60L) * 1000L);
        getServer().getPluginManager().registerEvents(new PartyListener(partyManager), this);

        gameManager = new GameManager(this, worldManager);
        gameManager.loadMaps();
        getServer().getPluginManager().registerEvents(new GameListener(gameManager), this);
        lobbyManager = new LobbyManager(this, worldManager, gameManager);
        getServer().getPluginManager().registerEvents(lobbyManager, this);
        lobbyManager.enable();

        final PluginCommand zombies = requireCommand("zombies");
        final ZombiesCommand zombiesExecutor = new ZombiesCommand(this, worldManager, gameManager);
        zombies.setExecutor(zombiesExecutor);
        zombies.setTabCompleter(zombiesExecutor);

        final PluginCommand party = requireCommand("party");
        final PartyCommand partyExecutor = new PartyCommand(worldManager, partyManager, gameManager);
        party.setExecutor(partyExecutor);
        party.setTabCompleter(partyExecutor);

        getLogger().info("ZombiesAA enabled; commands: /zombies (alias /zb), /party; loaded worlds: "
                + worldManager.loadedWorldKeys() + "; AA gameplay=" + gameManager.isGameMap("aa"));
    }

    @Override
    public void onDisable() {
        if (lobbyManager != null) {
            lobbyManager.disable();
        }
        if (gameManager != null) {
            gameManager.shutdown();
        }
    }

    private PluginCommand requireCommand(final String name) {
        final PluginCommand command = getCommand(name);
        if (command == null) {
            throw new IllegalStateException("Command " + name + " is missing from plugin.yml");
        }
        return command;
    }

    public WorldManager getWorldManager() {
        return worldManager;
    }

    public PartyManager getPartyManager() {
        return partyManager;
    }

    public GameManager getGameManager() {
        return gameManager;
    }

    public LobbyManager getLobbyManager() {
        return lobbyManager;
    }
}
