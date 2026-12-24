package io.github.zombiesaa.party;

import io.github.zombiesaa.platform.WorldView;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * /party (not /zombies party): shared-command-ready party management.
 *
 * <p>task-49: every player-facing line is rendered in each recipient's own
 * client language (inviter, invitee, kicked member and each remaining member
 * may differ); console senders fall back to English. Command names, player
 * names and map keys stay language-neutral.</p>
 */
public final class PartyCommand implements CommandExecutor, TabCompleter {
    private static final List<String> SUBCOMMANDS = List.of(
            "invite", "accept", "leave", "kick", "list", "disband", "join", "help");

    private final WorldView worldManager;
    private final PartyManager partyManager;
    private final GameManager gameManager;

    public PartyCommand(final WorldView worldManager, final PartyManager partyManager,
                        final GameManager gameManager) {
        this.worldManager = worldManager;
        this.partyManager = partyManager;
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(final CommandSender sender, final Command command,
                             final String label, final String[] args) {
        if (!(sender instanceof final Player player)) {
            sender.sendMessage(Component.text("Only players can use /party.", NamedTextColor.RED));
            return true;
        }
        if (args.length == 0) {
            usage(player);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "invite" -> invite(player, args);
            case "accept" -> accept(player, args);
            case "leave" -> leave(player, args);
            case "kick" -> kick(player, args);
            case "list" -> list(player, args);
            case "disband" -> disband(player, args);
            case "join" -> join(player, args);
            case "help" -> usage(player);
            default -> {
                // 2026-12-19 feedback: "/party <player>" should also invite,
                // so the common short form does not need the "invite" keyword.
                if (args.length == 1 && Bukkit.getPlayerExact(args[0]) != null) {
                    invite(player, new String[]{"invite", args[0]});
                } else {
                    msgf(player, NamedTextColor.RED,
                            "Unknown party subcommand: {0}", "未知的 party 子命令：{0}", args[0]);
                    usage(player);
                }
            }
        }
        return true;
    }

    private void invite(final Player player, final String[] args) {
        if (args.length != 2) {
            msg(player, NamedTextColor.YELLOW,
                    "Usage: /party invite <player>", "用法：/party invite <玩家>");
            return;
        }
        final Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            msgf(player, NamedTextColor.RED,
                    "Player not online: {0}", "玩家不在线：{0}", args[1]);
            return;
        }
        final PartyManager.Result result = partyManager.invite(player.getUniqueId(), target.getUniqueId());
        final long seconds = partyManager.getInviteTimeoutMillis() / 1000L;
        switch (result) {
            case OK -> {
                msgf(player, NamedTextColor.GREEN,
                        "Invite sent to {0} (expires in {1}s).",
                        "已向 {0} 发送邀请（{1} 秒后过期）。", target.getName(), seconds);
                msgf(target, NamedTextColor.GREEN,
                        "{0} invited you to their party. Use /party accept within {1}s.",
                        "{0} 邀请你加入其队伍。请在 {1} 秒内使用 /party accept。",
                        player.getName(), seconds);
            }
            case SELF -> msg(player, NamedTextColor.RED,
                    "You cannot invite yourself.", "你不能邀请自己。");
            case NOT_LEADER -> msg(player, NamedTextColor.RED,
                    "Only the party leader can invite players.", "只有队长可以邀请玩家。");
            case TARGET_IN_PARTY -> msgf(player, NamedTextColor.RED,
                    "{0} is already in a party.", "{0} 已经在队伍中了。", target.getName());
            case PARTY_FULL -> msgf(player, NamedTextColor.RED,
                    "Your party is full (max {0}).", "你的队伍已满（最多 {0} 人）。",
                    partyManager.getMaxPartySize());
            default -> msg(player, NamedTextColor.RED,
                    "Could not invite that player.", "无法邀请该玩家。");
        }
    }

    private void accept(final Player player, final String[] args) {
        if (args.length != 1) {
            msg(player, NamedTextColor.YELLOW, "Usage: /party accept", "用法：/party accept");
            return;
        }
        final UUID id = player.getUniqueId();
        final PartyManager.Result result = partyManager.accept(id);
        switch (result) {
            case OK -> {
                final String leader = nameOf(partyManager.getLeader(id));
                msgf(player, NamedTextColor.GREEN,
                        "You joined {0}'s party.", "你加入了 {0} 的队伍。", leader);
                for (final UUID member : partyManager.getPartyMembers(id)) {
                    if (member.equals(id)) continue;
                    sendTo(member, NamedTextColor.GREEN,
                            "{0} joined the party.", "{0} 加入了队伍。", player.getName());
                }
            }
            case ALREADY_IN_PARTY -> msg(player, NamedTextColor.RED,
                    "You are already in a party.", "你已经在队伍中了。");
            case NO_INVITE -> msg(player, NamedTextColor.RED,
                    "You have no pending party invite.", "你没有待处理的队伍邀请。");
            case INVITE_EXPIRED -> msg(player, NamedTextColor.RED,
                    "That party invite has expired.", "该队伍邀请已过期。");
            case INVITE_STALE -> msg(player, NamedTextColor.RED,
                    "That invite is no longer valid — the inviter's party changed. Ask them to invite you again.",
                    "该邀请已失效——邀请者的队伍已发生变化。请让对方重新邀请你。");
            case PARTY_GONE -> msg(player, NamedTextColor.RED,
                    "That party no longer exists.", "该队伍已不存在。");
            case PARTY_FULL -> msg(player, NamedTextColor.RED,
                    "That party is now full.", "该队伍现已满员。");
            default -> msg(player, NamedTextColor.RED,
                    "Could not accept the invite.", "无法接受该邀请。");
        }
    }

    private void leave(final Player player, final String[] args) {
        if (args.length != 1) {
            msg(player, NamedTextColor.YELLOW, "Usage: /party leave", "用法：/party leave");
            return;
        }
        final UUID id = player.getUniqueId();
        final List<UUID> before = partyManager.getPartyMembers(id);
        if (before.isEmpty()) {
            msg(player, NamedTextColor.RED, "You are not in a party.", "你不在队伍中。");
            return;
        }
        final boolean wasLeader = before.get(0).equals(id);
        if (partyManager.leave(id) != PartyManager.Result.OK) {
            msg(player, NamedTextColor.RED, "You are not in a party.", "你不在队伍中。");
            return;
        }
        msg(player, NamedTextColor.YELLOW, "You left the party.", "你离开了队伍。");
        final List<UUID> remaining = new ArrayList<>(before);
        remaining.remove(id);
        for (final UUID member : remaining) {
            sendTo(member, NamedTextColor.YELLOW,
                    "{0} left the party.", "{0} 离开了队伍。", player.getName());
        }
        if (remaining.size() < 2) {
            for (final UUID member : remaining) {
                sendTo(member, NamedTextColor.YELLOW,
                        "Your party has been disbanded.", "你的队伍已解散。");
            }
        } else if (wasLeader) {
            sendTo(remaining.get(0), NamedTextColor.GREEN,
                    "You are now the party leader.", "你现在是队长。");
        }
    }

    private void kick(final Player player, final String[] args) {
        if (args.length != 2) {
            msg(player, NamedTextColor.YELLOW,
                    "Usage: /party kick <player>", "用法：/party kick <玩家>");
            return;
        }
        final UUID leader = player.getUniqueId();
        final List<UUID> before = partyManager.getPartyMembers(leader);
        if (before.isEmpty()) {
            msg(player, NamedTextColor.RED, "You are not in a party.", "你不在队伍中。");
            return;
        }
        if (!before.get(0).equals(leader)) {
            msg(player, NamedTextColor.RED,
                    "Only the party leader can kick players.", "只有队长可以踢出玩家。");
            return;
        }
        final Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            msgf(player, NamedTextColor.RED,
                    "Player not online: {0}", "玩家不在线：{0}", args[1]);
            return;
        }
        if (target.getUniqueId().equals(leader)) {
            msg(player, NamedTextColor.RED, "You cannot kick yourself.", "你不能踢出自己。");
            return;
        }
        if (!before.contains(target.getUniqueId())) {
            msgf(player, NamedTextColor.RED,
                    "{0} is not in your party.", "{0} 不在你的队伍中。", target.getName());
            return;
        }
        final PartyManager.Result result = partyManager.kick(leader, target.getUniqueId());
        switch (result) {
            case OK -> {
                msgf(target, NamedTextColor.RED,
                        "You were kicked from the party by {0}.",
                        "你已被 {0} 踢出队伍。", player.getName());
                for (final UUID member : before) {
                    if (member.equals(target.getUniqueId())) continue;
                    sendTo(member, NamedTextColor.YELLOW,
                            "{0} was kicked from the party.",
                            "{0} 已被踢出队伍。", target.getName());
                }
                if (before.size() < 3) {
                    msg(player, NamedTextColor.YELLOW,
                            "Your party has been disbanded.", "你的队伍已解散。");
                }
            }
            case NOT_LEADER -> msg(player, NamedTextColor.RED,
                    "Only the party leader can kick players.", "只有队长可以踢出玩家。");
            case TARGET_NOT_IN_PARTY -> msgf(player, NamedTextColor.RED,
                    "{0} is not in your party.", "{0} 不在你的队伍中。", target.getName());
            default -> msg(player, NamedTextColor.RED,
                    "Could not kick that player.", "无法踢出该玩家。");
        }
    }

    private void list(final Player player, final String[] args) {
        if (args.length != 1) {
            msg(player, NamedTextColor.YELLOW, "Usage: /party list", "用法：/party list");
            return;
        }
        final List<UUID> members = partyManager.getPartyMembers(player.getUniqueId());
        if (members.isEmpty()) {
            msg(player, NamedTextColor.RED, "You are not in a party.", "你不在队伍中。");
            return;
        }
        msgf(player, NamedTextColor.GOLD,
                "Party ({0}/{1}):", "队伍（{0}/{1}）：",
                members.size(), partyManager.getMaxPartySize());
        final UUID leader = members.get(0);
        for (final UUID member : members) {
            final boolean isLeader = member.equals(leader);
            msg(player, NamedTextColor.GRAY,
                    isLeader ? " - [Leader] " + nameOf(member) : " - " + nameOf(member),
                    isLeader ? " - [队长] " + nameOf(member) : " - " + nameOf(member));
        }
    }

    private void disband(final Player player, final String[] args) {
        if (args.length != 1) {
            msg(player, NamedTextColor.YELLOW, "Usage: /party disband", "用法：/party disband");
            return;
        }
        final UUID leader = player.getUniqueId();
        final List<UUID> before = partyManager.getPartyMembers(leader);
        if (before.isEmpty()) {
            msg(player, NamedTextColor.RED, "You are not in a party.", "你不在队伍中。");
            return;
        }
        if (!before.get(0).equals(leader)) {
            msg(player, NamedTextColor.RED,
                    "Only the party leader can disband the party.", "只有队长可以解散队伍。");
            return;
        }
        final PartyManager.Result result = partyManager.disband(leader);
        if (result == PartyManager.Result.OK) {
            msg(player, NamedTextColor.YELLOW, "Your party has been disbanded.", "你的队伍已解散。");
            for (final UUID member : before) {
                if (member.equals(leader)) continue;
                sendTo(member, NamedTextColor.YELLOW,
                        "The party was disbanded by {0}.", "队伍已被 {0} 解散。", player.getName());
            }
        } else {
            msg(player, NamedTextColor.RED, "Could not disband the party.", "无法解散队伍。");
        }
    }

    private void join(final Player player, final String[] args) {
        if (args.length != 2) {
            msg(player, NamedTextColor.YELLOW, "Usage: /party join <map>", "用法：/party join <地图>");
            return;
        }
        final UUID leader = player.getUniqueId();
        final List<UUID> members = partyManager.getPartyMembers(leader);
        if (members.isEmpty()) {
            msg(player, NamedTextColor.RED, "You are not in a party.", "你不在队伍中。");
            return;
        }
        if (!members.get(0).equals(leader)) {
            msg(player, NamedTextColor.RED,
                    "Only the party leader can start a map.", "只有队长可以开始地图。");
            return;
        }
        final String key = args[1].toLowerCase(Locale.ROOT);
        final Location spawn = worldManager.getSpawn(key);
        if (spawn == null) {
            msgf(player, NamedTextColor.RED,
                    "Unknown map key: {0}", "未知地图 key：{0}", args[1]);
            return;
        }
        for (final UUID member : members) {
            final Player online = Bukkit.getPlayer(member);
            if (online == null) {
                msgf(player, NamedTextColor.RED,
                        "A party member is offline: {0}", "队伍成员不在线：{0}", nameOf(member));
                return;
            }
        }
        if (gameManager.isGameMap(key)) {
            gameManager.startGame(player, key, new ArrayList<>(members));
            return;
        }
        if (gameManager.hasActiveSession()
                && members.stream().anyMatch(gameManager::isParticipant)) {
            msg(player, NamedTextColor.RED,
                    "A Zombies game is in progress. Finish it before teleporting to another map.",
                    "当前有 Zombies 对局正在进行。请先结束对局再传送到其他地图。");
            return;
        }
        for (final UUID member : members) {
            final Player online = Bukkit.getPlayer(member);
            online.teleport(spawn.clone());
            sendTo(member, NamedTextColor.GREEN,
                    "Party teleported to {0} ({1}).",
                    "队伍已传送至 {0}（{1}）。", key, spawn.getWorld().getName());
        }
    }

    private void usage(final Player player) {
        msg(player, NamedTextColor.YELLOW,
                "/party <player>  (alias /p) - invite (same as /party invite <player>)",
                "/party <玩家>（别名 /p）- 邀请（等同于 /party invite <玩家>）");
        msg(player, NamedTextColor.YELLOW,
                "/party accept | leave | list | disband",
                "/party accept | leave | list | disband");
        msg(player, NamedTextColor.YELLOW, "/party kick <player>", "/party kick <玩家>");
        msg(player, NamedTextColor.YELLOW,
                "/party join <map>  - start Alien Arcadium with your whole party, or teleport to another map",
                "/party join <地图>  - 与整支队伍开始 Alien Arcadium，或传送到其他地图");
    }

    private static String nameOf(final UUID id) {
        if (id == null) return "?";
        final Player online = Bukkit.getPlayer(id);
        return online != null ? online.getName() : id.toString();
    }

    /** task-49: sends an unformatted bilingual line to one member in their own language. */
    private static void sendTo(final UUID id, final NamedTextColor color,
                               final String en, final String zh) {
        final Player online = Bukkit.getPlayer(id);
        if (online != null) {
            LocalizedText.send(online, lang -> Component.text(TextLang.pick(lang, en, zh), color));
        }
    }

    /** task-49: formatted variant for member broadcasts (placeholders {@code {0}}, {@code {1}}, ...). */
    private static void sendTo(final UUID id, final NamedTextColor color,
                               final String en, final String zh, final Object... args) {
        final Player online = Bukkit.getPlayer(id);
        if (online != null) {
            LocalizedText.send(online, lang -> Component.text(TextLang.fmt(lang, en, zh, args), color));
        }
    }

    /** task-49: unformatted bilingual line to one player in their own language. */
    private static void msg(final Player player, final NamedTextColor color,
                            final String en, final String zh) {
        LocalizedText.send(player, lang -> Component.text(TextLang.pick(lang, en, zh), color));
    }

    /** task-49: formatted bilingual line to one player in their own language. */
    private static void msgf(final Player player, final NamedTextColor color,
                             final String en, final String zh, final Object... args) {
        LocalizedText.send(player, lang -> Component.text(TextLang.fmt(lang, en, zh, args), color));
    }

    @Override
    public List<String> onTabComplete(final CommandSender sender, final Command command,
                                      final String alias, final String[] args) {
        if (args.length == 1) {
            return filter(SUBCOMMANDS, args[0]);
        }
        if (args.length != 2) return List.of();
        final Player player = sender instanceof final Player p ? p : null;
        if (player == null) return List.of();
        return switch (args[0].toLowerCase(Locale.ROOT)) {
            case "invite" -> filter(Bukkit.getOnlinePlayers().stream()
                    .filter(p -> !p.getUniqueId().equals(player.getUniqueId()))
                    .map(Player::getName).toList(), args[1]);
            case "kick" -> {
                final List<UUID> members = partyManager.getPartyMembers(player.getUniqueId());
                if (members.isEmpty() || !members.get(0).equals(player.getUniqueId())) yield List.of();
                yield filter(members.stream().skip(1).map(PartyCommand::nameOf).toList(), args[1]);
            }
            case "join" -> filter(worldManager.loadedWorldKeys().stream()
                    .filter(key -> !"lobby".equalsIgnoreCase(key)).toList(), args[1]);
            default -> List.of();
        };
    }

    private static List<String> filter(final List<String> values, final String prefix) {
        return values.stream().filter(v -> v.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT)))
                .collect(Collectors.toCollection(ArrayList::new));
    }
}
