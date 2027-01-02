package io.github.zombiesaa.command;

import io.github.arcadecore.api.ArcadeApi;
import io.github.arcadecore.api.JoinResult;
import io.github.arcadecore.api.PartySnapshot;
import org.bukkit.plugin.Plugin;
import io.github.zombiesaa.platform.WorldView;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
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
    private final Plugin plugin;
    private final WorldView worldManager;
    private final GameManager gameManager;
    private final QuickMenu quickMenu;
    private final ArcadeApi arcadeApi;

    public ZombiesCommand(final Plugin plugin, final WorldView worldManager,
                          final GameManager gameManager, final QuickMenu quickMenu,
                          final ArcadeApi arcadeApi) {
        this.plugin = plugin;
        this.worldManager = worldManager;
        this.gameManager = gameManager;
        this.quickMenu = quickMenu;
        this.arcadeApi = arcadeApi;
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
            case "pause" -> gameManager.pauseGame(sender, args.length > 1 ? args[1] : null);
            case "continue", "resume" -> gameManager.continueGame(sender, args.length > 1 ? args[1] : null);
            case "purge" -> gameManager.purgeSaves(sender, args.length > 1 ? args[1] : null);
            case "forcestart" -> gameManager.forceStart(sender);
            case "rejoin" -> gameManager.rejoin(sender);
            case "forcejoin" -> gameManager.forceJoin(sender, args.length > 1 ? args[1] : null);
            case "leave" -> leave(sender, java.util.Arrays.copyOfRange(args, 1, args.length));
            case "skip" -> skip(sender, args);
            case "status" -> gameManager.sendStatus(sender);
            case "gui" -> gui(sender, args);
            case "companion" -> {
                if (!gameManager.companionBridge().handleCommand(sender, args)) {
                    reply(sender, NamedTextColor.RED,
                            "The companion plugin is not installed or not enabled.",
                            "陪玩插件未安装或未启用。");
                }
            }
            case "help" -> sendHelp(sender);
            case "debug" -> debug(sender, args);
            case "reload" -> reload(sender);
            default -> replyf(sender, NamedTextColor.RED,
                    "Unknown subcommand: {0}", "未知子命令：{0}", args[0]);
        }
        return true;
    }

    private void worlds(final CommandSender sender) {
        replyf(sender, NamedTextColor.GOLD,
                "Zombies worlds ({0}):", "Zombies 世界（{0}）：", worldManager.snapshot().size());
        final boolean zh = TextLang.isChinese(LocalizedText.lang(sender));
        for (final Map.Entry<String, World> entry : worldManager.snapshot().entrySet()) {
            final World world = entry.getValue();
            final Location spawn = worldManager.getSpawn(entry.getKey());
            final String spawnText = spawn == null ? "?"
                    : spawn.getBlockX() + "," + spawn.getBlockY() + "," + spawn.getBlockZ();
            final String mainTag = worldManager.isMain(entry.getKey())
                    ? (zh ? " [主世界]" : " [main]") : "";
            replyf(sender, NamedTextColor.GRAY,
                    " - {0} -> {1}{2} chunks={3} spawn={4}",
                    " - {0} -> {1}{2} 已加载区块={3} 出生点={4}",
                    entry.getKey(), world.getName(),
                    mainTag,
                    world.getLoadedChunks().length, spawnText);
        }
    }

    private void spawn(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            reply(sender, NamedTextColor.YELLOW,
                    "Usage: /zombies spawn <key>", "用法：/zombies spawn <世界key>");
            return;
        }
        final Location spawn = worldManager.getSpawn(args[1].toLowerCase());
        if (spawn == null) {
            replyf(sender, NamedTextColor.RED,
                    "Unknown world key: {0}", "未知世界 key：{0}", args[1]);
            return;
        }
        replyf(sender, NamedTextColor.GREEN,
                "Spawn {0}: {1} {2},{3},{4}",
                "出生点 {0}：{1} {2},{3},{4}",
                args[1], spawn.getWorld().getName(), spawn.getX(), spawn.getY(), spawn.getZ());
    }

    private void teleport(final CommandSender sender, final String[] args) {
        if (args.length < 3) {
            reply(sender, NamedTextColor.YELLOW,
                    "Usage: /zombies tp <player> <key>", "用法：/zombies tp <玩家> <世界key>");
            return;
        }
        final Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            replyf(sender, NamedTextColor.RED,
                    "Player not online: {0}", "玩家不在线：{0}", args[1]);
            return;
        }
        final String key = args[2].toLowerCase();
        final Location spawn = worldManager.getSpawn(key);
        if (spawn == null) {
            replyf(sender, NamedTextColor.RED,
                    "Unknown world key: {0}", "未知世界 key：{0}", args[2]);
            return;
        }
        target.teleport(spawn);
        replyf(sender, NamedTextColor.GREEN,
                "Teleported {0} to {1} ({2})",
                "已将 {0} 传送至 {1}（{2}）",
                target.getName(), key, spawn.getWorld().getName());
    }

    private void reload(final CommandSender sender) {
        plugin.reloadConfig();
        worldManager.loadConfiguredWorlds();
        gameManager.loadMaps();
        replyf(sender, NamedTextColor.GREEN,
                "Zombies config reloaded; worlds: {0}",
                "Zombies 配置已重载；世界：{0}", worldManager.loadedWorldKeys());
    }

    private void start(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            reply(sender, NamedTextColor.YELLOW,
                    "Usage: /zombies start <map> [player...]",
                    "用法：/zombies start <地图> [玩家…]");
            return;
        }
        final String key = args[1].toLowerCase(Locale.ROOT);
        final Set<UUID> targets = new LinkedHashSet<>();
        if (args.length > 2) {
            for (int i = 2; i < args.length; i++) {
                final Player target = Bukkit.getPlayerExact(args[i]);
                if (target == null) {
                    replyf(sender, NamedTextColor.RED,
                            "Player not online: {0}", "玩家不在线：{0}", args[i]);
                    return;
                }
                targets.add(target.getUniqueId());
            }
        } else if (sender instanceof final Player player) {
            // 2026-12-19 feedback ("组队了也没进入游戏"): `/zombies start aa`
            // used to start a solo game even when the player was in a party.
            // Now the whole party is included (all members must be online).
            final PartySnapshot party = arcadeApi.parties().partyOf(player.getUniqueId());
            if (party.inParty() && !party.leaderId().equals(player.getUniqueId())) {
                reply(sender, NamedTextColor.RED,
                        "Only the party leader can start Zombies.",
                        "只有队长可以开始 Zombies 对局。");
                return;
            }
            targets.addAll(party.members());
        } else {
            for (final Player online : Bukkit.getOnlinePlayers()) {
                targets.add(online.getUniqueId());
            }
        }
        final JoinResult result = gameManager.startGame(sender, key, new ArrayList<>(targets));
        if (result != null && result.message() != null && !result.message().equals(Component.empty())) {
            sender.sendMessage(result.message());
        }
    }

    /** {@code /zleave} and {@code /zb leave [player]}: leave to the shared lobby. */
    public void leave(final CommandSender sender, final String[] args) {
        if (args.length > 1) {
            reply(sender, NamedTextColor.YELLOW,
                    "Usage: /zleave or /zombies leave <player>",
                    "用法：/zleave 或 /zombies leave <玩家>");
            return;
        }
        gameManager.leaveGame(sender, args.length == 1 ? args[0] : null);
    }

    private static void sendUsage(final CommandSender sender) {
        reply(sender, NamedTextColor.YELLOW,
                "Usage: /zombies <help|worlds|tp <player> <key>|spawn <key>|start <map> [player...]  (empty = your party)|stop|pause [name]|continue [name]|purge [name|all]|forcestart|rejoin|forcejoin [player]|leave [player]|skip [round]|status|gui [player]|companion ...|reload|debug ...>",
                "用法：/zombies <help|worlds|tp <玩家> <世界key>|spawn <世界key>|start <地图> [玩家…]（留空 = 你的队伍）|stop|pause [存档名]|continue [存档名]|purge [存档名|all]|forcestart|rejoin|forcejoin [玩家]|leave [玩家]|skip [回合]|status|gui [玩家]|companion ...|reload|debug ...>");
    }

    private static void sendHelp(final CommandSender sender) {
        sendUsage(sender);
        sendDebugUsage(sender);
    }

    /** {@code /zombies skip [round]}: same semantics as {@code /skipround [round]}. */
    private void skip(final CommandSender sender, final String[] args) {
        if (args.length > 2) {
            reply(sender, NamedTextColor.YELLOW,
                    "Usage: /zombies skip [round]", "用法：/zombies skip [回合]");
            return;
        }
        Integer target = null;
        if (args.length == 2) {
            try {
                target = Integer.valueOf(args[1].trim());
            } catch (final NumberFormatException ex) {
                reply(sender, NamedTextColor.RED,
                        "Round number must be an integer.", "回合数必须是整数。");
                return;
            }
        }
        gameManager.skipRound(sender, target);
    }

    private void gui(final CommandSender sender, final String[] args) {
        if (args.length > 2) {
            reply(sender, NamedTextColor.YELLOW,
                    "Usage: /zombies gui [player]", "用法：/zombies gui [玩家]");
            return;
        }
        quickMenu.open(sender, args.length == 2 ? args[1] : null);
    }

    private void debug(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            gameManager.sendDebugRngInfo(sender);
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "help" -> sendDebugUsage(sender);
            case "rng" -> gameManager.sendDebugRngInfo(sender);
            case "gold" -> {
                if (args.length != 4 && args.length != 5) {
                    reply(sender, NamedTextColor.YELLOW,
                            "Usage: /zb debug gold <target|@a|*|everyone> [set|add|remove] <amount>",
                            "用法：/zb debug gold <目标|@a|*|everyone> [set|add|remove] <数量>");
                    return;
                }
                gameManager.debugGold(sender, args[2], args[3], args.length == 5 ? args[4] : null);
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
            case "revive" -> {
                if (args.length > 3) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugRevive(sender, args.length == 3 ? args[2] : null);
            }
            case "round" -> {
                if (args.length != 3) {
                    sendDebugUsage(sender);
                    return;
                }
                try {
                    gameManager.debugSetRound(sender, Integer.parseInt(args[2]));
                } catch (final NumberFormatException ex) {
                    reply(sender, NamedTextColor.RED,
                            "Round number must be an integer.", "回合数必须是整数。");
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
            case "cubeprobe" -> {
                if (args.length > 3) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.debugCubeProbe(sender, args.length == 3 ? args[2] : "blob");
            }
            case "deprobe" -> {
                if (args.length > 3) {
                    sendDebugUsage(sender);
                    return;
                }
                gameManager.runDeProfileProbe(sender, args.length == 3 ? args[2] : "all");
            }
            default -> sendDebugUsage(sender);
        }
    }

    private static void sendDebugUsage(final CommandSender sender) {
        reply(sender, NamedTextColor.YELLOW,
                "Usage: /zombies debug (RNG info) | gold <target|@a|*|everyone> [set|add|remove] <amount> (alias /gold)"
                        + " | killzombies <player> | down <player> | revive [player]"
                        + " | round <n>"
                        + " | breakwindow [windowId] | weapon <player> <weaponId> [1-4]"
                        + " | upgrade <player> | skill <player> <skillId>"
                        + " | buyperk <player> <perkId> | grantperk <player> <perkId> | refill <player>"
                        + " | powerup <player> <insta_kill|max_ammo|double_gold|shopping_spree|carpenter|bonus_gold>"
                        + " | machine <player> <componentId> [ammo_supply|full_revive|dragons_wrath]"
                        + " | drop <player> <powerUpId>",
                "用法：/zombies debug（查看 RNG 信息） | gold <目标|@a|*|everyone> [set|add|remove] <数量>（别名 /gold）"
                        + " | killzombies <玩家> | down <玩家> | revive [玩家]"
                        + " | round <回合>"
                        + " | breakwindow [窗口id] | weapon <玩家> <武器id> [1-4]"
                        + " | upgrade <玩家> | skill <玩家> <skillId>"
                        + " | buyperk <玩家> <perkId> | grantperk <玩家> <perkId> | refill <玩家>"
                        + " | powerup <玩家> <insta_kill|max_ammo|double_gold|shopping_spree|carpenter|bonus_gold>"
                        + " | machine <玩家> <componentId> [ammo_supply|full_revive|dragons_wrath]"
                        + " | drop <玩家> <powerUpId>");
    }

    /** task-49: single-language reply for the sender's own locale (console English). */
    private static void reply(final CommandSender sender, final NamedTextColor color,
                              final String en, final String zh) {
        sender.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(sender), en, zh), color));
    }

    /** task-49: formatted bilingual reply; placeholders use {@code {0}}, {@code {1}}, ... */
    private static void replyf(final CommandSender sender, final NamedTextColor color,
                               final String en, final String zh, final Object... args) {
        sender.sendMessage(Component.text(TextLang.fmt(LocalizedText.lang(sender), en, zh, args), color));
    }

    @Override
    public List<String> onTabComplete(final CommandSender sender, final Command command,
                                      final String alias, final String[] args) {
        if (args.length == 1) {
            return filter(List.of("help", "worlds", "spawn", "tp", "start", "stop", "pause", "continue", "purge",
                    "forcestart", "status", "gui", "companion", "rejoin", "forcejoin", "leave", "skip", "reload", "debug"), args[0]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("continue") || args[0].equalsIgnoreCase("resume"))) {
            return filter(gameManager.listSaveNames(), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("purge")) {
            final List<String> opts = new ArrayList<>();
            opts.add("all");
            opts.addAll(gameManager.listSaveNames());
            return filter(opts, args[1]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("forcejoin") || args[0].equalsIgnoreCase("leave"))) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("skip")) {
            return filter(ZombiesAdminTabCompleter.roundNumbers(), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("gui")) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("companion")) {
            return gameManager.companionBridge().tabComplete(sender, args);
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
