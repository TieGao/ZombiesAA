package io.github.zombiesaa.command;

import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.game.GameManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** /zombies and its alias /zb: admin/map commands. */
public final class ZombiesCommand implements CommandExecutor, TabCompleter {
    private final ZombiesAAPlugin plugin;
    private final WorldManager worldManager;
    private final GameManager gameManager;
    private final QuickMenu quickMenu;
    private final io.github.zombiesaa.party.PartyManager partyManager;

    public ZombiesCommand(final ZombiesAAPlugin plugin, final WorldManager worldManager,
                          final GameManager gameManager, final QuickMenu quickMenu,
                          final io.github.zombiesaa.party.PartyManager partyManager) {
        this.plugin = plugin;
        this.worldManager = worldManager;
        this.gameManager = gameManager;
        this.quickMenu = quickMenu;
        this.partyManager = partyManager;
    }

    @Override
    public boolean onCommand(final CommandSender sender, final Command command,
                             final String label, final String[] args) {
        if (args.length == 0) {
            sendUsage(sender);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "worlds" -> worlds(sender);
            case "spawn" -> spawn(sender, args);
            case "tp" -> teleport(sender, args);
            case "start" -> start(sender, args);
            case "stop" -> gameManager.stopGame(sender);
            case "forcestart" -> gameManager.forceStart(sender);
            case "rejoin" -> gameManager.rejoin(sender);
            case "forcejoin" -> gameManager.forceJoin(sender, args.length > 1 ? args[1] : null);
            case "skip" -> skip(sender, args);
            case "status" -> gameManager.sendStatus(sender);
            case "gui" -> gui(sender, args);
            case "debug" -> debug(sender, args);
            case "selftest" -> gameManager.runRuntimeSelfTest(sender);
            case "reload" -> reload(sender);
            default -> sender.sendMessage(Component.text("Unknown subcommand: " + args[0], NamedTextColor.RED));
        }
        return true;
    }

    private void worlds(final CommandSender sender) {
        sender.sendMessage(Component.text("Zombies worlds (" + worldManager.snapshot().size() + "):", NamedTextColor.GOLD));
        for (final Map.Entry<String, World> entry : worldManager.snapshot().entrySet()) {
            final World world = entry.getValue();
            final Location spawn = worldManager.getSpawn(entry.getKey());
            sender.sendMessage(Component.text(" - " + entry.getKey() + " -> " + world.getName()
                    + (worldManager.isMain(entry.getKey()) ? " [main]" : "")
                    + " chunks=" + world.getLoadedChunks().length
                    + " spawn=" + (spawn == null ? "?" : spawn.getBlockX() + "," + spawn.getBlockY() + "," + spawn.getBlockZ()),
                    NamedTextColor.GRAY));
        }
    }

    private void spawn(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /zombies spawn <key>", NamedTextColor.YELLOW));
            return;
        }
        final Location spawn = worldManager.getSpawn(args[1].toLowerCase());
        if (spawn == null) {
            sender.sendMessage(Component.text("Unknown world key: " + args[1], NamedTextColor.RED));
            return;
        }
        sender.sendMessage(Component.text("Spawn " + args[1] + ": " + spawn.getWorld().getName()
                + " " + spawn.getX() + "," + spawn.getY() + "," + spawn.getZ(), NamedTextColor.GREEN));
    }

    private void teleport(final CommandSender sender, final String[] args) {
        if (args.length < 3) {
            sender.sendMessage(Component.text("Usage: /zombies tp <player> <key>", NamedTextColor.YELLOW));
            return;
        }
        final Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(Component.text("Player not online: " + args[1], NamedTextColor.RED));
            return;
        }
        final String key = args[2].toLowerCase();
        final Location spawn = worldManager.getSpawn(key);
        if (spawn == null) {
            sender.sendMessage(Component.text("Unknown world key: " + args[2], NamedTextColor.RED));
            return;
        }
        target.teleport(spawn);
        sender.sendMessage(Component.text("Teleported " + target.getName() + " to " + key + " (" + spawn.getWorld().getName() + ")", NamedTextColor.GREEN));
    }

    private void reload(final CommandSender sender) {
        plugin.reloadConfig();
        worldManager.loadConfiguredWorlds();
        gameManager.loadMaps();
        sender.sendMessage(Component.text("Zombies config reloaded; worlds: " + worldManager.loadedWorldKeys(), NamedTextColor.GREEN));
    }

    private void start(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /zombies start <map> [player...]", NamedTextColor.YELLOW));
            return;
        }
        final String key = args[1].toLowerCase(Locale.ROOT);
        final Set<UUID> targets = new LinkedHashSet<>();
        if (args.length > 2) {
            for (int i = 2; i < args.length; i++) {
                final Player target = Bukkit.getPlayerExact(args[i]);
                if (target == null) {
                    sender.sendMessage(Component.text("Player not online: " + args[i], NamedTextColor.RED));
                    return;
                }
                targets.add(target.getUniqueId());
            }
        } else if (sender instanceof final Player player) {
            // 2026-12-19 feedback ("组队了也没进入游戏"): `/zombies start aa`
            // used to start a solo game even when the player was in a party.
            // Now the whole party is included (all members must be online).
            final List<UUID> party = partyManager == null
                    ? List.of() : partyManager.getPartyMembers(player.getUniqueId());
            if (party.isEmpty()) {
                targets.add(player.getUniqueId());
            } else {
                for (final UUID member : party) {
                    final Player online = Bukkit.getPlayer(member);
                    if (online == null || !online.isOnline()) {
                        sender.sendMessage(Component.text(
                                "A party member is offline: " + member + " — party start cancelled.",
                                NamedTextColor.RED));
                        return;
                    }
                    targets.add(member);
                }
            }
        } else {
            for (final Player online : Bukkit.getOnlinePlayers()) {
                targets.add(online.getUniqueId());
            }
        }
        gameManager.startGame(sender, key, new ArrayList<>(targets));
    }

    private static void sendUsage(final CommandSender sender) {
        sender.sendMessage(Component.text(
                "Usage: /zombies <worlds|tp <player> <key>|spawn <key>|start <map> [player...]  (empty = your party)|stop|forcestart|rejoin|forcejoin [player]|skip [round]|status|gui [player]|reload|selftest|debug ...>",
                NamedTextColor.YELLOW));
    }

    /** {@code /zombies skip [round]}: same semantics as {@code /skipround [round]}. */
    private void skip(final CommandSender sender, final String[] args) {
        if (args.length > 2) {
            sender.sendMessage(Component.text("Usage: /zombies skip [round]", NamedTextColor.YELLOW));
            return;
        }
        Integer target = null;
        if (args.length == 2) {
            try {
                target = Integer.valueOf(args[1].trim());
            } catch (final NumberFormatException ex) {
                sender.sendMessage(Component.text("Round number must be an integer.", NamedTextColor.RED));
                return;
            }
        }
        gameManager.skipRound(sender, target);
    }

    private void gui(final CommandSender sender, final String[] args) {
        if (args.length > 2) {
            sender.sendMessage(Component.text("Usage: /zombies gui [player]", NamedTextColor.YELLOW));
            return;
        }
        quickMenu.open(sender, args.length == 2 ? args[1] : null);
    }

    private void debug(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            sendDebugUsage(sender);
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "gold" -> {
                if (args.length != 4) {
                    sendDebugUsage(sender);
                    return;
                }
                try {
                    gameManager.debugGold(sender, args[2], Long.parseLong(args[3]));
                } catch (final NumberFormatException ex) {
                    sender.sendMessage(Component.text("Gold amount must be an integer.", NamedTextColor.RED));
                }
            }
            case "killzombies" -> {
                if (args.length != 3) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugKillZombies(sender, args[2]);
            }
            case "down" -> {
                if (args.length != 3) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugDown(sender, args[2]);
            }
            case "round" -> {
                if (args.length != 3) {
                    sendDebugUsage(sender);
                    return;
                }
                try {
                    gameManager.debugSetRound(sender, Integer.parseInt(args[2]));
                } catch (final NumberFormatException ex) {
                    sender.sendMessage(Component.text("Round number must be an integer.", NamedTextColor.RED));
                }
            }
            case "breakwindow" -> {
                if (args.length > 3) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugBreakWindow(sender, args.length == 3 ? args[2] : null);
            }
            case "weapon" -> {
                if (args.length < 4 || args.length > 5) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugGiveWeapon(sender, args[2], args[3],
                        args.length == 5 ? args[4] : null);
            }
            case "upgrade" -> {
                if (args.length != 3) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugUpgradeWeapon(sender, args[2]);
            }
            case "skill" -> {
                if (args.length != 4) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugGiveSkill(sender, args[2], args[3]);
            }
            case "buyperk" -> {
                if (args.length != 4) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugBuyPerk(sender, args[2], args[3]);
            }
            case "grantperk" -> {
                if (args.length != 4) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugGrantPerk(sender, args[2], args[3]);
            }
            case "refill" -> {
                if (args.length != 3) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugRefill(sender, args[2]);
            }
            case "powerup" -> {
                if (args.length != 4) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugPowerUp(sender, args[2], args[3]);
            }
            case "machine" -> {
                if (args.length < 4 || args.length > 5) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugMachine(sender, args[2], args[3], args.length == 5 ? args[4] : null);
            }
            case "drop" -> {
                if (args.length != 4) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugDropPowerUp(sender, args[2], args[3]);
            }
            default -> sendDebugUsage(sender);
        }
    }

    private static void sendDebugUsage(final CommandSender sender) {
        sender.sendMessage(Component.text(
                "Usage: /zombies debug gold <player> <amount> | killzombies <player> | down <player>"
                        + " | round <n>"
                        + " | breakwindow [windowId] | weapon <player> <weaponId> [1-4]"
                        + " | upgrade <player> | skill <player> <heal|lightning_rod>"
                        + " | buyperk <player> <perkId> | grantperk <player> <perkId> | refill <player>"
                        + " | powerup <player> <insta_kill|max_ammo|double_gold|shopping_spree|carpenter|bonus_gold>"
                        + " | machine <player> <componentId> [ammo_supply|full_revive|dragons_wrath]"
                        + " | drop <player> <powerUpId>",
                NamedTextColor.YELLOW));
    }

    @Override
    public List<String> onTabComplete(final CommandSender sender, final Command command,
                                      final String alias, final String[] args) {
        if (args.length == 1) {
            return filter(List.of("worlds", "spawn", "tp", "start", "stop", "forcestart", "status", "gui",
                    "rejoin", "forcejoin", "skip", "reload", "debug", "selftest"), args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("forcejoin")) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("skip")) {
            return filter(ZombiesAdminTabCompleter.roundNumbers(), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("gui")) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("spawn") || args[0].equalsIgnoreCase("tp")
                || args[0].equalsIgnoreCase("start"))) {
            if (args[0].equalsIgnoreCase("spawn")) {
                return filter(worldManager.loadedWorldKeys(), args[1]);
            }
            if (args[0].equalsIgnoreCase("start")) {
                return filter(worldManager.loadedWorldKeys().stream()
                        .filter(key -> !"lobby".equalsIgnoreCase(key)).toList(), args[1]);
            }
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("start")) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[args.length - 1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("tp")) {
            return filter(worldManager.loadedWorldKeys(), args[2]);
        }
        return List.of();
    }

    private static List<String> filter(final List<String> values, final String prefix) {
        return values.stream().filter(v -> v.toLowerCase().startsWith(prefix.toLowerCase()))
                .collect(Collectors.toCollection(ArrayList::new));
    }
}
