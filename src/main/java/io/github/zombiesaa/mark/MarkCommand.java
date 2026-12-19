package io.github.zombiesaa.mark;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * {@code /zombiesmark} (aliases {@code /zm}, {@code /zmark}): quickly tag
 * buildings, points and unlock points while walking the map.
 *
 * <pre>
 * /zm add   &lt;category&gt; &lt;label...&gt;   mark where you are standing
 * /zm block &lt;category&gt; &lt;label...&gt;   mark where you are standing + the block you look at
 * /zm list  [category|all]
 * /zm remove &lt;id&gt;
 * /zm tp    &lt;id&gt;
 * /zm clear &lt;category|all&gt;
 * /zm reload
 * /zm help
 * </pre>
 */
public final class MarkCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of(
            "add", "block", "list", "remove", "tp", "clear", "doormark", "reload", "help");

    private final MarkManager marks;

    public MarkCommand(final MarkManager marks) {
        this.marks = marks;
    }

    @Override
    public boolean onCommand(final CommandSender sender, final Command command,
                             final String label, final String[] args) {
        if (args.length == 0) {
            help(sender);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "add" -> add(sender, args, false);
            case "block" -> add(sender, args, true);
            case "list", "ls" -> list(sender, args);
            case "remove", "del", "delete", "rm" -> remove(sender, args);
            case "tp", "teleport", "goto" -> teleport(sender, args);
            case "clear" -> clear(sender, args);
            case "doormark" -> doorMark(sender, args);
            case "reload" -> {
                marks.load();
                sender.sendMessage(Component.text("Marks reloaded from " + marks.file().getName()
                        + " (" + marks.list("all").size() + " marks).", NamedTextColor.GREEN));
            }
            default -> help(sender);
        }
        return true;
    }

    private void add(final CommandSender sender, final String[] args, final boolean targetedBlock) {
        if (!(sender instanceof final Player player)) {
            sender.sendMessage(Component.text("Only players can add marks (the mark uses your location).", NamedTextColor.RED));
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(Component.text("Usage: /zm " + (targetedBlock ? "block" : "add")
                    + " <category> <label...>  (categories: " + MarkManager.categoriesText() + ")", NamedTextColor.YELLOW));
            return;
        }
        final String category = args[1].toLowerCase(Locale.ROOT);
        if (!MarkManager.CATEGORIES.contains(category)) {
            sender.sendMessage(Component.text("Unknown category '" + category + "'. Valid: " + MarkManager.categoriesText(), NamedTextColor.RED));
            return;
        }
        final String label = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        final MarkManager.Mark mark = marks.add(category, label, player, targetedBlock);
        sender.sendMessage(Component.text("Marked [" + mark.id() + "] " + mark.category() + " \"" + mark.label()
                + "\" at " + mark.locText() + " in " + mark.world()
                + (mark.hasBlock() ? " (block " + mark.blockText() + ")" : ""), NamedTextColor.GREEN));
        if (targetedBlock && !mark.hasBlock()) {
            sender.sendMessage(Component.text("  Note: no block was targeted within 8 blocks; only the standing location was saved.", NamedTextColor.GRAY));
        }
    }

    private void list(final CommandSender sender, final String[] args) {
        final String query = args.length >= 2 ? args[1] : "all";
        final List<MarkManager.Mark> found = marks.list(query);
        if (found.isEmpty()) {
            sender.sendMessage(Component.text("No marks" + ("all".equalsIgnoreCase(query) ? "" : " in category '" + query + "'") + ".", NamedTextColor.YELLOW));
            return;
        }
        final Map<String, List<MarkManager.Mark>> grouped = new LinkedHashMap<>();
        for (final MarkManager.Mark m : found) {
            grouped.computeIfAbsent(m.category(), k -> new ArrayList<>()).add(m);
        }
        sender.sendMessage(Component.text("Marks (" + found.size() + ") — file: " + marks.file().getName(), NamedTextColor.GOLD));
        for (final Map.Entry<String, List<MarkManager.Mark>> entry : grouped.entrySet()) {
            sender.sendMessage(Component.text(" " + entry.getKey() + ":", NamedTextColor.AQUA));
            for (final MarkManager.Mark m : entry.getValue()) {
                sender.sendMessage(Component.text("  - " + m.id() + " | " + m.label()
                        + " | " + m.world() + " " + m.locText()
                        + (m.hasBlock() ? " | block=" + m.blockText() : "")
                        + " | by " + m.createdBy() + " @ " + m.createdAt(), NamedTextColor.GRAY));
            }
        }
    }

    private void remove(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /zm remove <id>", NamedTextColor.YELLOW));
            return;
        }
        if (marks.remove(args[1])) {
            sender.sendMessage(Component.text("Removed mark " + args[1] + ".", NamedTextColor.GREEN));
        } else {
            sender.sendMessage(Component.text("No mark with id '" + args[1] + "'.", NamedTextColor.RED));
        }
    }

    private void teleport(final CommandSender sender, final String[] args) {
        if (!(sender instanceof final Player player)) {
            sender.sendMessage(Component.text("Only players can teleport to marks.", NamedTextColor.RED));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /zm tp <id>", NamedTextColor.YELLOW));
            return;
        }
        final MarkManager.Mark mark = marks.find(args[1]).orElse(null);
        if (mark == null) {
            sender.sendMessage(Component.text("No mark with id '" + args[1] + "'.", NamedTextColor.RED));
            return;
        }
        final Location target = marks.toLocation(mark);
        if (target == null) {
            sender.sendMessage(Component.text("World '" + mark.world() + "' is not loaded.", NamedTextColor.RED));
            return;
        }
        player.teleport(target);
        sender.sendMessage(Component.text("Teleported to [" + mark.id() + "] " + mark.label() + ".", NamedTextColor.GREEN));
    }

    private void clear(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /zm clear <category|all>", NamedTextColor.YELLOW));
            return;
        }
        final int removed = marks.clear(args[1]);
        sender.sendMessage(Component.text("Cleared " + removed + " mark(s) from '" + args[1] + "'.", NamedTextColor.GREEN));
    }

    private void doorMark(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /zm doormark <doorId> | stop | list | clear <doorId>", NamedTextColor.YELLOW));
            sender.sendMessage(Component.text("  doors: " + String.join(", ", marks.doorIds()), NamedTextColor.GRAY));
            return;
        }
        final Player player = sender instanceof final Player p ? p : null;
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "stop" -> {
                if (player == null) {
                    sender.sendMessage(Component.text("Only players can stop a door-marking session.", NamedTextColor.RED));
                    return;
                }
                final String summary = marks.stopDoorCapture(player);
                if (summary == null) {
                    sender.sendMessage(Component.text("You are not in a door-marking session.", NamedTextColor.YELLOW));
                } else {
                    sender.sendMessage(Component.text("Door capture finished: " + summary
                            + ". Saved to door_marks.yml — tell the dev to merge into aa.yml.", NamedTextColor.GREEN));
                }
            }
            case "list" -> {
                final Map<String, Integer> counts = marks.doorMarkCounts();
                if (counts.isEmpty()) {
                    sender.sendMessage(Component.text("No door marks yet.", NamedTextColor.YELLOW));
                } else {
                    sender.sendMessage(Component.text("Door marks (door_marks.yml):", NamedTextColor.GOLD));
                    counts.forEach((d, n) -> sender.sendMessage(Component.text("  " + d + " = " + n + " blocks", NamedTextColor.GRAY)));
                }
            }
            case "clear" -> {
                if (args.length < 3) {
                    sender.sendMessage(Component.text("Usage: /zm doormark clear <doorId>", NamedTextColor.YELLOW));
                    return;
                }
                marks.clearDoorMarks(args[2]);
                sender.sendMessage(Component.text("Cleared door marks for " + args[2] + ".", NamedTextColor.GREEN));
            }
            default -> {
                if (player == null) {
                    sender.sendMessage(Component.text("Only players can start a door-marking session.", NamedTextColor.RED));
                    return;
                }
                final String doorId = args[1].toLowerCase(Locale.ROOT);
                marks.beginDoorCapture(player, doorId);
                sender.sendMessage(Component.text("Door-marking STARTED for [" + doorId + "].", NamedTextColor.GREEN));
                sender.sendMessage(Component.text("Break each door body block one by one — they will NOT actually break, just be recorded. "
                        + "Run /zm doormark stop when done.", NamedTextColor.GRAY));
            }
        }
    }

    private void help(final CommandSender sender) {
        sender.sendMessage(Component.text("ZombiesAA marks — /zm :", NamedTextColor.GOLD));
        sender.sendMessage(Component.text("  /zm add <category> <label...>    mark your standing location", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /zm block <category> <label...>  same, plus the block you look at (door/window/machine triggers)", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /zm list [category|all]          list saved marks", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /zm tp <id>                      teleport to a mark", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /zm remove <id>                  delete one mark", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /zm clear <category|all>         delete a category (or everything)", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /zm doormark <doorId>            capture door body blocks by breaking them (no real break); stop/list/clear", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /zm reload                       reload marks.yml", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  Categories: " + MarkManager.categoriesText(), NamedTextColor.AQUA));
        sender.sendMessage(Component.text("  Saved to: plugins/ZombiesAA/marks.yml", NamedTextColor.DARK_GRAY));
    }

    @Override
    public List<String> onTabComplete(final CommandSender sender, final Command command,
                                      final String alias, final String[] args) {
        if (args.length == 1) {
            return filter(SUBCOMMANDS, args[0]);
        }
        if (args.length == 2) {
            return switch (args[0].toLowerCase(Locale.ROOT)) {
                case "add", "block" -> filter(MarkManager.CATEGORIES, args[1]);
                case "list", "ls", "clear" -> filter(withAll(), args[1]);
                case "doormark" -> {
                    final List<String> vals = new ArrayList<>(List.of("stop", "list", "clear"));
                    vals.addAll(marks.doorIds());
                    yield filter(vals, args[1]);
                }
                case "remove", "del", "delete", "rm", "tp", "teleport", "goto" -> filter(markIds(), args[1]);
                default -> List.of();
            };
        }
        return List.of();
    }

    private List<String> markIds() {
        return marks.list("all").stream().map(MarkManager.Mark::id).collect(Collectors.toList());
    }

    private static List<String> withAll() {
        final List<String> values = new ArrayList<>(MarkManager.CATEGORIES);
        values.add("all");
        return values;
    }

    private static List<String> filter(final List<String> values, final String prefix) {
        return values.stream()
                .filter(v -> v.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT)))
                .collect(Collectors.toCollection(ArrayList::new));
    }
}
