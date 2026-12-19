package io.github.zombiesaa.party;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.game.GameManager;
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

/** /party (not /zombies party): shared-command-ready party management. */
public final class PartyCommand implements CommandExecutor, TabCompleter {
    private static final List<String> SUBCOMMANDS = List.of(
            "invite", "accept", "leave", "kick", "list", "disband", "join", "help");

    private final WorldManager worldManager;
    private final PartyManager partyManager;
    private final GameManager gameManager;

    public PartyCommand(final WorldManager worldManager, final PartyManager partyManager,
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
                    player.sendMessage(Component.text("Unknown party subcommand: " + args[0], NamedTextColor.RED));
                    usage(player);
                }
            }
        }
        return true;
    }

    private void invite(final Player player, final String[] args) {
        if (args.length != 2) {
            player.sendMessage(Component.text("Usage: /party invite <player>", NamedTextColor.YELLOW));
            return;
        }
        final Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            player.sendMessage(Component.text("Player not online: " + args[1], NamedTextColor.RED));
            return;
        }
        final PartyManager.Result result = partyManager.invite(player.getUniqueId(), target.getUniqueId());
        final long seconds = partyManager.getInviteTimeoutMillis() / 1000L;
        switch (result) {
            case OK -> {
                player.sendMessage(Component.text("Invite sent to " + target.getName() + " (expires in " + seconds + "s).", NamedTextColor.GREEN));
                target.sendMessage(Component.text(player.getName() + " invited you to their party. Use /party accept within " + seconds + "s.", NamedTextColor.GREEN));
            }
            case SELF -> player.sendMessage(Component.text("You cannot invite yourself.", NamedTextColor.RED));
            case NOT_LEADER -> player.sendMessage(Component.text("Only the party leader can invite players.", NamedTextColor.RED));
            case TARGET_IN_PARTY -> player.sendMessage(Component.text(target.getName() + " is already in a party.", NamedTextColor.RED));
            case PARTY_FULL -> player.sendMessage(Component.text("Your party is full (max " + partyManager.getMaxPartySize() + ").", NamedTextColor.RED));
            default -> player.sendMessage(Component.text("Could not invite that player.", NamedTextColor.RED));
        }
    }

    private void accept(final Player player, final String[] args) {
        if (args.length != 1) {
            player.sendMessage(Component.text("Usage: /party accept", NamedTextColor.YELLOW));
            return;
        }
        final UUID id = player.getUniqueId();
        final PartyManager.Result result = partyManager.accept(id);
        switch (result) {
            case OK -> {
                final String leader = nameOf(partyManager.getLeader(id));
                player.sendMessage(Component.text("You joined " + leader + "'s party.", NamedTextColor.GREEN));
                for (final UUID member : partyManager.getPartyMembers(id)) {
                    if (member.equals(id)) continue;
                    send(member, player.getName() + " joined the party.", NamedTextColor.GREEN);
                }
            }
            case ALREADY_IN_PARTY -> player.sendMessage(Component.text("You are already in a party.", NamedTextColor.RED));
            case NO_INVITE -> player.sendMessage(Component.text("You have no pending party invite.", NamedTextColor.RED));
            case INVITE_EXPIRED -> player.sendMessage(Component.text("That party invite has expired.", NamedTextColor.RED));
            case INVITE_STALE -> player.sendMessage(Component.text(
                    "That invite is no longer valid — the inviter's party changed. Ask them to invite you again.",
                    NamedTextColor.RED));
            case PARTY_GONE -> player.sendMessage(Component.text("That party no longer exists.", NamedTextColor.RED));
            case PARTY_FULL -> player.sendMessage(Component.text("That party is now full.", NamedTextColor.RED));
            default -> player.sendMessage(Component.text("Could not accept the invite.", NamedTextColor.RED));
        }
    }

    private void leave(final Player player, final String[] args) {
        if (args.length != 1) {
            player.sendMessage(Component.text("Usage: /party leave", NamedTextColor.YELLOW));
            return;
        }
        final UUID id = player.getUniqueId();
        final List<UUID> before = partyManager.getPartyMembers(id);
        if (before.isEmpty()) {
            player.sendMessage(Component.text("You are not in a party.", NamedTextColor.RED));
            return;
        }
        final boolean wasLeader = before.get(0).equals(id);
        if (partyManager.leave(id) != PartyManager.Result.OK) {
            player.sendMessage(Component.text("You are not in a party.", NamedTextColor.RED));
            return;
        }
        player.sendMessage(Component.text("You left the party.", NamedTextColor.YELLOW));
        final List<UUID> remaining = new ArrayList<>(before);
        remaining.remove(id);
        for (final UUID member : remaining) {
            send(member, player.getName() + " left the party.", NamedTextColor.YELLOW);
        }
        if (remaining.size() < 2) {
            for (final UUID member : remaining) {
                send(member, "Your party has been disbanded.", NamedTextColor.YELLOW);
            }
        } else if (wasLeader) {
            send(remaining.get(0), "You are now the party leader.", NamedTextColor.GREEN);
        }
    }

    private void kick(final Player player, final String[] args) {
        if (args.length != 2) {
            player.sendMessage(Component.text("Usage: /party kick <player>", NamedTextColor.YELLOW));
            return;
        }
        final UUID leader = player.getUniqueId();
        final List<UUID> before = partyManager.getPartyMembers(leader);
        if (before.isEmpty()) {
            player.sendMessage(Component.text("You are not in a party.", NamedTextColor.RED));
            return;
        }
        if (!before.get(0).equals(leader)) {
            player.sendMessage(Component.text("Only the party leader can kick players.", NamedTextColor.RED));
            return;
        }
        final Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            player.sendMessage(Component.text("Player not online: " + args[1], NamedTextColor.RED));
            return;
        }
        if (target.getUniqueId().equals(leader)) {
            player.sendMessage(Component.text("You cannot kick yourself.", NamedTextColor.RED));
            return;
        }
        if (!before.contains(target.getUniqueId())) {
            player.sendMessage(Component.text(target.getName() + " is not in your party.", NamedTextColor.RED));
            return;
        }
        final PartyManager.Result result = partyManager.kick(leader, target.getUniqueId());
        switch (result) {
            case OK -> {
                target.sendMessage(Component.text("You were kicked from the party by " + player.getName() + ".", NamedTextColor.RED));
                for (final UUID member : before) {
                    if (member.equals(target.getUniqueId())) continue;
                    send(member, target.getName() + " was kicked from the party.", NamedTextColor.YELLOW);
                }
                if (before.size() < 3) {
                    player.sendMessage(Component.text("Your party has been disbanded.", NamedTextColor.YELLOW));
                }
            }
            case NOT_LEADER -> player.sendMessage(Component.text("Only the party leader can kick players.", NamedTextColor.RED));
            case TARGET_NOT_IN_PARTY -> player.sendMessage(Component.text(target.getName() + " is not in your party.", NamedTextColor.RED));
            default -> player.sendMessage(Component.text("Could not kick that player.", NamedTextColor.RED));
        }
    }

    private void list(final Player player, final String[] args) {
        if (args.length != 1) {
            player.sendMessage(Component.text("Usage: /party list", NamedTextColor.YELLOW));
            return;
        }
        final List<UUID> members = partyManager.getPartyMembers(player.getUniqueId());
        if (members.isEmpty()) {
            player.sendMessage(Component.text("You are not in a party.", NamedTextColor.RED));
            return;
        }
        player.sendMessage(Component.text("Party (" + members.size() + "/" + partyManager.getMaxPartySize() + "):", NamedTextColor.GOLD));
        final UUID leader = members.get(0);
        for (final UUID member : members) {
            player.sendMessage(Component.text((member.equals(leader) ? " - [Leader] " : " - ") + nameOf(member), NamedTextColor.GRAY));
        }
    }

    private void disband(final Player player, final String[] args) {
        if (args.length != 1) {
            player.sendMessage(Component.text("Usage: /party disband", NamedTextColor.YELLOW));
            return;
        }
        final UUID leader = player.getUniqueId();
        final List<UUID> before = partyManager.getPartyMembers(leader);
        if (before.isEmpty()) {
            player.sendMessage(Component.text("You are not in a party.", NamedTextColor.RED));
            return;
        }
        if (!before.get(0).equals(leader)) {
            player.sendMessage(Component.text("Only the party leader can disband the party.", NamedTextColor.RED));
            return;
        }
        final PartyManager.Result result = partyManager.disband(leader);
        if (result == PartyManager.Result.OK) {
            player.sendMessage(Component.text("Your party has been disbanded.", NamedTextColor.YELLOW));
            for (final UUID member : before) {
                if (member.equals(leader)) continue;
                send(member, "The party was disbanded by " + player.getName() + ".", NamedTextColor.YELLOW);
            }
        } else {
            player.sendMessage(Component.text("Could not disband the party.", NamedTextColor.RED));
        }
    }

    private void join(final Player player, final String[] args) {
        if (args.length != 2) {
            player.sendMessage(Component.text("Usage: /party join <map>", NamedTextColor.YELLOW));
            return;
        }
        final UUID leader = player.getUniqueId();
        final List<UUID> members = partyManager.getPartyMembers(leader);
        if (members.isEmpty()) {
            player.sendMessage(Component.text("You are not in a party.", NamedTextColor.RED));
            return;
        }
        if (!members.get(0).equals(leader)) {
            player.sendMessage(Component.text("Only the party leader can start a map.", NamedTextColor.RED));
            return;
        }
        final String key = args[1].toLowerCase(Locale.ROOT);
        final Location spawn = worldManager.getSpawn(key);
        if (spawn == null) {
            player.sendMessage(Component.text("Unknown map key: " + args[1], NamedTextColor.RED));
            return;
        }
        for (final UUID member : members) {
            final Player online = Bukkit.getPlayer(member);
            if (online == null) {
                player.sendMessage(Component.text("A party member is offline: " + nameOf(member), NamedTextColor.RED));
                return;
            }
        }
        if (gameManager.isGameMap(key)) {
            gameManager.startGame(player, key, new ArrayList<>(members));
            return;
        }
        if (gameManager.hasActiveSession()
                && members.stream().anyMatch(gameManager::isParticipant)) {
            player.sendMessage(Component.text(
                    "A Zombies game is in progress. Finish it before teleporting to another map.",
                    NamedTextColor.RED));
            return;
        }
        for (final UUID member : members) {
            final Player online = Bukkit.getPlayer(member);
            online.teleport(spawn.clone());
            online.sendMessage(Component.text("Party teleported to " + key + " (" + spawn.getWorld().getName() + ").", NamedTextColor.GREEN));
        }
    }

    private void usage(final Player player) {
        player.sendMessage(Component.text("/party <player>  (alias /p) - invite (same as /party invite <player>)", NamedTextColor.YELLOW));
        player.sendMessage(Component.text("/party accept | leave | list | disband", NamedTextColor.YELLOW));
        player.sendMessage(Component.text("/party kick <player>", NamedTextColor.YELLOW));
        player.sendMessage(Component.text("/party join <map>  - start Alien Arcadium with your whole party, or teleport to another map", NamedTextColor.YELLOW));
    }

    private static String nameOf(final UUID id) {
        if (id == null) return "?";
        final Player online = Bukkit.getPlayer(id);
        return online != null ? online.getName() : id.toString();
    }

    private static void send(final UUID id, final String message, final NamedTextColor color) {
        final Player online = Bukkit.getPlayer(id);
        if (online != null) online.sendMessage(Component.text(message, color));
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
