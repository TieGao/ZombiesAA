package io.github.zombiesaa.bootstrap;
import io.github.arcadecore.api.ArcadeApi;
import io.github.zombiesaa.api.ZombiesAAApi;
import io.github.zombiesaa.arcade.ZombiesArcadeGame;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.runtime.GameListener;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.runtime.HealthRegenManager;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.command.QuickMenu;
import io.github.zombiesaa.command.RejoinCommand;
import io.github.zombiesaa.command.ZombiesCommand;
import io.github.zombiesaa.command.ZombiesAdminTabCompleter;
import io.github.zombiesaa.mark.MarkCommand;
import io.github.zombiesaa.mark.MarkListener;
import io.github.zombiesaa.mark.MarkManager;
import io.github.zombiesaa.runtime.GameRuntime;
import io.github.zombiesaa.runtime.CompanionBridge;
import io.github.zombiesaa.runtime.ZombiesAAApiImpl;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.ServicePriority;

import java.util.List;

public final class ZombiesAAPlugin extends JavaPlugin {
    private ArcadeApi arcadeApi;
    private ZombiesArcadeGame arcadeGame;
    private WorldManager worldManager;
    private GameManager gameManager;
    private GameRuntime gameRuntime;
    private HealthRegenManager healthRegenManager;
    private MarkManager markManager;
    private CompanionBridge companionBridge;
    private ZombiesAAApi api;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        arcadeApi = getServer().getServicesManager().load(ArcadeApi.class);
        if (arcadeApi == null) {
            getLogger().severe("ArcadeCore is required but ArcadeApi was not found; disabling ZombiesAA.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        worldManager = new WorldManager(this);
        worldManager.loadConfiguredWorlds();

        companionBridge = new CompanionBridge(this);
        gameManager = new GameManager(this, worldManager, companionBridge, arcadeApi);
        api = new ZombiesAAApiImpl(gameManager, companionBridge);
        getServer().getServicesManager().register(ZombiesAAApi.class, api, this, ServicePriority.Normal);
        // P3 R3-03: the new composition-root skeleton wraps the one existing
        // GameManager (the live GameContext port). It is created here once and
        // never replaces the legacy manager, registers no listeners and owns no
        // second session/map/state; listener registration order below is
        // unchanged.
        gameRuntime = new GameRuntime(gameManager);
        gameManager.loadMaps();
        getServer().getPluginManager().registerEvents(new GameListener(gameManager), this);
        getServer().getPluginManager().registerEvents(gameManager.settingsMenu(), this);
        getServer().getPluginManager().registerEvents(gameManager.loadoutProtection(), this);
        getServer().getPluginManager().registerEvents(gameManager.practiceDummies(), this);
        // M4Runtime carries a handful of its own @EventHandler methods (lucky-chest
        // claim via right-clicking the floating reward, Team Machine / Perk Vending
        // menu clicks, power-up pickups, revive armor-stand interactions). It is
        // registered HERE exactly once and must NOT also self-register inside its
        // constructor: doing both made every M4 event fire twice (2026-12-19
        // feedback: a picked-up power-up printed its chat message twice).
        getServer().getPluginManager().registerEvents(gameManager.m4Runtime(), this);
        // ArcadeCore owns the shared lobbies, their buffs/protection/HUD/items,
        // global join/quit routing, party state and baseline snapshots.
        // ZombiesAA only registers its own game-side listeners and runtime.
        arcadeGame = new ZombiesArcadeGame(gameManager, getLogger());
        arcadeApi.games().register(arcadeGame);
        getLogger().info("Registered ArcadeGame '" + arcadeGame.id()
                + "' with ArcadeCore (available=" + arcadeGame.available() + ").");

        // Hypixel-style slow in-game regen: vanilla natural/saturation healing
        // is disabled on game worlds and replaced by a fixed 1 HP / 4 s tick.
        healthRegenManager = new HealthRegenManager(this, worldManager, gameManager);
        getServer().getPluginManager().registerEvents(healthRegenManager, this);
        healthRegenManager.enable();

        // Map-authoring marks (/zombiesmark, alias /zm): persisted to marks.yml.
        markManager = new MarkManager(this);
        getServer().getPluginManager().registerEvents(new MarkListener(markManager), this);

        final PluginCommand zombies = requireCommand("zombies");
        final QuickMenu quickMenu = new QuickMenu(this, gameManager);
        getServer().getPluginManager().registerEvents(quickMenu, this);
        final ZombiesCommand zombiesExecutor = new ZombiesCommand(this, worldManager, gameManager,
                quickMenu, arcadeApi);
        zombies.setExecutor(zombiesExecutor);
        zombies.setTabCompleter(new ZombiesAdminTabCompleter(this, zombiesExecutor));

        final PluginCommand hideTutorials = requireCommand("hidetutorials");
        hideTutorials.setExecutor((sender, command, label, args) -> {
            if (sender instanceof Player player) {
                gameManager.toggleGuideHidden(player);
            } else {
                sender.sendMessage(Component.text(
                        "Only players can toggle the Guide.", NamedTextColor.RED));
            }
            return true;
        });

        // 2026-12-20 feedback ("forcestart命令"): standalone /forcestart (alias
        // /fs) in addition to /zombies forcestart and /zb forcestart. Permission
        // zombies.admin is enforced by plugin.yml, so non-ops are refused by
        // Bukkit before reaching the executor.
        final PluginCommand forceStart = requireCommand("forcestart");
        forceStart.setExecutor((sender, command, label, args) -> gameManager.forceStart(sender));

        // 2026-12-20 feedback ("加入 forcejoin 和 rejoin 功能"): /rejoin puts a
        // participant who quit during RUNNING back into the game with their
        // saved loadout; /forcejoin [player] joins the active session mid-game
        // (or restores a quitter through the same path). Permission zombies.play
        // is enforced by plugin.yml; targeting another player with /forcejoin
        // needs zombies.admin for player senders (checked in GameManager).
        final PluginCommand rejoin = requireCommand("rejoin");
        final PluginCommand forceJoin = requireCommand("forcejoin");
        final RejoinCommand rejoinExecutor = new RejoinCommand(gameManager);
        rejoin.setExecutor(rejoinExecutor);
        forceJoin.setExecutor(rejoinExecutor);
        forceJoin.setTabCompleter(rejoinExecutor);

        final PluginCommand zleave = requireCommand("zleave");
        zleave.setExecutor((sender, command, label, args) -> {
            zombiesExecutor.leave(sender, args);
            return true;
        });

        // 2026-12-20 feedback ("加入跳过回合功能(跳过当前回合 跳到指定回合)"):
        // /skipround [round] skips the current round (no argument) or jumps to
        // a specific round 1..maxRound; /zombies skip [round] is the same
        // handler. Permission zombies.play is enforced by plugin.yml; the
        // RUNNING / participant / bounds checks live in GameManager.skipRound.
        final PluginCommand skipRound = requireCommand("skipround");
        skipRound.setExecutor((sender, command, label, args) -> {
            if (args.length > 1) {
                sender.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(sender),
                        "Usage: /skipround [round]", "用法：/skipround [回合]"), NamedTextColor.YELLOW));
                return true;
            }
            Integer target = null;
            if (args.length == 1) {
                try {
                    target = Integer.valueOf(args[0].trim());
                } catch (final NumberFormatException ex) {
                    sender.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(sender),
                            "Round number must be an integer.", "回合数必须是整数。"), NamedTextColor.RED));
                    return true;
                }
            }
            gameManager.skipRound(sender, target);
            return true;
        });
        skipRound.setTabCompleter((sender, command, alias, args) -> args.length == 1
                ? ZombiesAdminTabCompleter.roundNumbers().stream()
                        .filter(value -> value.startsWith(args[0].trim())).toList()
                : List.of());

        final PluginCommand zgui = requireCommand("zgui");
        zgui.setExecutor(quickMenu);
        zgui.setTabCompleter(quickMenu);

        final PluginCommand gold = requireCommand("gold");
        gold.setExecutor((sender, command, label, args) -> {
            if (args.length != 2 && args.length != 3) {
                sender.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(sender),
                        "Usage: /gold <target|@a|*|everyone> [set|add|remove] <amount>",
                        "用法：/gold <目标|@a|*|everyone> [set|add|remove] <数量>"), NamedTextColor.YELLOW));
                return true;
            }
            gameManager.debugGold(sender, args[0], args[1], args.length == 3 ? args[2] : null);
            return true;
        });
        gold.setTabCompleter((sender, command, alias, args) -> {
            if (args.length == 1) {
                final java.util.ArrayList<String> list = new java.util.ArrayList<>(List.of("@a", "*", "everyone", "@s"));
                for (final Player online : getServer().getOnlinePlayers()) {
                    list.add(online.getName());
                }
                final String p = args[0].toLowerCase(java.util.Locale.ROOT);
                return list.stream().filter(v -> v.toLowerCase(java.util.Locale.ROOT).startsWith(p)).toList();
            }
            if (args.length == 2) {
                final String p = args[1].toLowerCase(java.util.Locale.ROOT);
                return List.of("set", "add", "remove", "1000", "5000", "10000").stream()
                        .filter(v -> v.startsWith(p)).toList();
            }
            if (args.length == 3) {
                final String p = args[2].toLowerCase(java.util.Locale.ROOT);
                return List.of("100", "1000", "5000", "10000").stream()
                        .filter(v -> v.startsWith(p)).toList();
            }
            return List.of();
        });

        final PluginCommand zombiesMark = requireCommand("zombiesmark");
        final MarkCommand markExecutor = new MarkCommand(markManager);
        zombiesMark.setExecutor(markExecutor);
        zombiesMark.setTabCompleter(markExecutor);

        getLogger().info("ZombiesAA enabled; commands: /zombies (alias /zb), /forcestart (alias /fs), /rejoin, /forcejoin [player], /skipround [round], /zgui (aliases /zg, /zmenu), /zombiesmark (alias /zm); loaded worlds: "
                + worldManager.loadedWorldKeys() + "; AA gameplay=" + gameManager.isGameMap("aa"));
    }

    @Override
    public void onDisable() {
        if (healthRegenManager != null) {
            healthRegenManager.disable();
        }
        if (gameManager != null) {
            gameManager.shutdown();
        }
        if (arcadeApi != null && arcadeGame != null) {
            final boolean removed = arcadeApi.games().unregister(arcadeGame.id());
            getLogger().info("Unregistered ArcadeGame '" + arcadeGame.id() + "' removed=" + removed + ".");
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

    public GameManager getGameManager() {
        return gameManager;
    }

    /**
     * The P3 runtime skeleton (one {@link GameRuntime} wrapping the single
     * {@code GameManager} instance). Coexists with {@link #getGameManager()};
     * the legacy manager stays the live authority in P3.
     */
    public GameRuntime getGameRuntime() {
        return gameRuntime;
    }

    /** Public extension API for optional companion/other plugins. */
    public ZombiesAAApi getApi() {
        return api;
    }

    public ArcadeApi getArcadeApi() {
        return arcadeApi;
    }
}
