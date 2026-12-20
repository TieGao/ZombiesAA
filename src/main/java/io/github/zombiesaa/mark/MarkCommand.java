package io.github.zombiesaa.mark;

import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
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
                replyf(sender, NamedTextColor.GREEN,
                        "Marks reloaded from {0} ({1} marks).",
                        "已从 {0} 重载标记（共 {1} 条）。",
                        marks.file().getName(), marks.list("all").size());
            }
            default -> help(sender);
        }
        return true;
    }

    private void add(final CommandSender sender, final String[] args, final boolean targetedBlock) {
        if (!(sender instanceof final Player player)) {
            reply(sender, NamedTextColor.RED,
                    "Only players can add marks (the mark uses your location).",
                    "只有玩家可以添加标记（标记使用你的位置）。");
            return;
        }
        if (args.length < 3) {
            replyf(sender, NamedTextColor.YELLOW,
                    "Usage: /zm " + (targetedBlock ? "block" : "add")
                            + " <category> <label...>  (categories: " + MarkManager.categoriesText() + ")",
                    "用法：/zm " + (targetedBlock ? "block" : "add")
                            + " <分类> <标签…>（分类：" + MarkManager.categoriesText() + "）");
            return;
        }
        final String category = args[1].toLowerCase(Locale.ROOT);
        if (!MarkManager.CATEGORIES.contains(category)) {
            replyf(sender, NamedTextColor.RED,
                    "Unknown category '" + category + "'. Valid: " + MarkManager.categoriesText(),
                    "未知分类“" + category + "”。有效分类：" + MarkManager.categoriesText());
            return;
        }
        final String label = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        final MarkManager.Mark mark = marks.add(category, label, player, targetedBlock);
        replyf(sender, NamedTextColor.GREEN,
                "Marked [{0}] {1} \"{2}\" at {3} in {4}{5}",
                "已标记 [{0}] {1} “{2}” 位于 {3}（世界 {4}）{5}",
                mark.id(), mark.category(), mark.label(), mark.locText(), mark.world(),
                mark.hasBlock() ? (TextLang.isChinese(LocalizedText.lang(sender))
                        ? "（方块 " + mark.blockText() + "）"
                        : " (block " + mark.blockText() + ")") : "");
        if (targetedBlock && !mark.hasBlock()) {
            reply(sender, NamedTextColor.GRAY,
                    "  Note: no block was targeted within 8 blocks; only the standing location was saved.",
                    "  注意：8 格内未选中方块；仅保存了站立位置。");
        }
    }

    private void list(final CommandSender sender, final String[] args) {
        final String query = args.length >= 2 ? args[1] : "all";
        final List<MarkManager.Mark> found = marks.list(query);
        if (found.isEmpty()) {
            if ("all".equalsIgnoreCase(query)) {
                reply(sender, NamedTextColor.YELLOW, "No marks.", "没有标记。");
            } else {
                replyf(sender, NamedTextColor.YELLOW,
                        "No marks in category '" + query + "'.",
                        "分类“" + query + "”中没有标记。");
            }
            return;
        }
        final Map<String, List<MarkManager.Mark>> grouped = new LinkedHashMap<>();
        for (final MarkManager.Mark m : found) {
            grouped.computeIfAbsent(m.category(), k -> new ArrayList<>()).add(m);
        }
        replyf(sender, NamedTextColor.GOLD,
                "Marks ({0}) — file: {1}", "标记（{0}）— 文件：{1}",
                found.size(), marks.file().getName());
        for (final Map.Entry<String, List<MarkManager.Mark>> entry : grouped.entrySet()) {
            sender.sendMessage(Component.text(" " + entry.getKey() + ":", NamedTextColor.AQUA));
            for (final MarkManager.Mark m : entry.getValue()) {
                final boolean zh = TextLang.isChinese(LocalizedText.lang(sender));
                sender.sendMessage(Component.text("  - " + m.id() + " | " + m.label()
                        + " | " + m.world() + " " + m.locText()
                        + (m.hasBlock() ? (zh ? " | 方块=" : " | block=") + m.blockText() : "")
                        + (zh ? " | 创建者 " : " | by ") + m.createdBy() + " @ " + m.createdAt(),
                        NamedTextColor.GRAY));
            }
        }
    }

    private void remove(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            reply(sender, NamedTextColor.YELLOW, "Usage: /zm remove <id>", "用法：/zm remove <id>");
            return;
        }
        if (marks.remove(args[1])) {
            replyf(sender, NamedTextColor.GREEN, "Removed mark {0}.", "已移除标记 {0}。", args[1]);
        } else {
            replyf(sender, NamedTextColor.RED,
                    "No mark with id '{0}'.", "找不到 id 为“{0}”的标记。", args[1]);
        }
    }

    private void teleport(final CommandSender sender, final String[] args) {
        if (!(sender instanceof final Player player)) {
            reply(sender, NamedTextColor.RED,
                    "Only players can teleport to marks.", "只有玩家可以传送到标记。");
            return;
        }
        if (args.length < 2) {
            reply(sender, NamedTextColor.YELLOW, "Usage: /zm tp <id>", "用法：/zm tp <id>");
            return;
        }
        final MarkManager.Mark mark = marks.find(args[1]).orElse(null);
        if (mark == null) {
            replyf(sender, NamedTextColor.RED,
                    "No mark with id '{0}'.", "找不到 id 为“{0}”的标记。", args[1]);
            return;
        }
        final Location target = marks.toLocation(mark);
        if (target == null) {
            replyf(sender, NamedTextColor.RED,
                    "World '{0}' is not loaded.", "世界“{0}”未加载。", mark.world());
            return;
        }
        player.teleport(target);
        replyf(sender, NamedTextColor.GREEN,
                "Teleported to [{0}] {1}.", "已传送至 [{0}] {1}。", mark.id(), mark.label());
    }

    private void clear(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            reply(sender, NamedTextColor.YELLOW,
                    "Usage: /zm clear <category|all>", "用法：/zm clear <分类|all>");
            return;
        }
        final int removed = marks.clear(args[1]);
        replyf(sender, NamedTextColor.GREEN,
                "Cleared {0} mark(s) from '{1}'.", "已清除 {0} 条标记（来源：{1}）。",
                removed, args[1]);
    }

    private void doorMark(final CommandSender sender, final String[] args) {
        if (args.length < 2) {
            reply(sender, NamedTextColor.YELLOW,
                    "Usage: /zm doormark <doorId> | stop | list | clear <doorId>",
                    "用法：/zm doormark <门id> | stop | list | clear <门id>");
            replyf(sender, NamedTextColor.GRAY, "  doors: {0}", "  门：{0}",
                    String.join(", ", marks.doorIds()));
            return;
        }
        final Player player = sender instanceof final Player p ? p : null;
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "stop" -> {
                if (player == null) {
                    reply(sender, NamedTextColor.RED,
                            "Only players can stop a door-marking session.",
                            "只有玩家可以停止门标记会话。");
                    return;
                }
                final String summary = marks.stopDoorCapture(player);
                if (summary == null) {
                    reply(sender, NamedTextColor.YELLOW,
                            "You are not in a door-marking session.", "你不在门标记会话中。");
                } else {
                    replyf(sender, NamedTextColor.GREEN,
                            "Door capture finished: {0}. Saved to door_marks.yml — tell the dev to merge into aa.yml.",
                            "门捕获完成：{0}。已保存至 door_marks.yml——请告知开发者合并进 aa.yml。", summary);
                }
            }
            case "list" -> {
                final Map<String, Integer> counts = marks.doorMarkCounts();
                if (counts.isEmpty()) {
                    reply(sender, NamedTextColor.YELLOW, "No door marks yet.", "还没有门标记。");
                } else {
                    reply(sender, NamedTextColor.GOLD,
                            "Door marks (door_marks.yml):", "门标记（door_marks.yml）：");
                    counts.forEach((d, n) -> replyf(sender, NamedTextColor.GRAY,
                            "  {0} = {1} blocks", "  {0} = {1} 个方块", d, n));
                }
            }
            case "clear" -> {
                if (args.length < 3) {
                    reply(sender, NamedTextColor.YELLOW,
                            "Usage: /zm doormark clear <doorId>", "用法：/zm doormark clear <门id>");
                    return;
                }
                marks.clearDoorMarks(args[2]);
                replyf(sender, NamedTextColor.GREEN,
                        "Cleared door marks for {0}.", "已清除门 {0} 的标记。", args[2]);
            }
            default -> {
                if (player == null) {
                    reply(sender, NamedTextColor.RED,
                            "Only players can start a door-marking session.",
                            "只有玩家可以开始门标记会话。");
                    return;
                }
                final String doorId = args[1].toLowerCase(Locale.ROOT);
                marks.beginDoorCapture(player, doorId);
                replyf(sender, NamedTextColor.GREEN,
                        "Door-marking STARTED for [{0}].", "已开始门标记 [{0}]。", doorId);
                reply(sender, NamedTextColor.GRAY,
                        "Break each door body block one by one — they will NOT actually break, just be recorded. "
                                + "Run /zm doormark stop when done.",
                        "请逐个破坏门的每个主体方块——它们不会被真正破坏，只会被记录。完成后运行 /zm doormark stop。");
            }
        }
    }

    private void help(final CommandSender sender) {
        reply(sender, NamedTextColor.GOLD, "ZombiesAA marks — /zm :", "ZombiesAA 标记 — /zm ：");
        reply(sender, NamedTextColor.GRAY,
                "  /zm add <category> <label...>    mark your standing location",
                "  /zm add <分类> <标签…>    标记你站立的位置");
        reply(sender, NamedTextColor.GRAY,
                "  /zm block <category> <label...>  same, plus the block you look at (door/window/machine triggers)",
                "  /zm block <分类> <标签…>  同上，并包含你注视的方块（门/窗/机器触发器）");
        reply(sender, NamedTextColor.GRAY,
                "  /zm list [category|all]          list saved marks",
                "  /zm list [分类|all]          列出已保存的标记");
        reply(sender, NamedTextColor.GRAY,
                "  /zm tp <id>                      teleport to a mark",
                "  /zm tp <id>                      传送到标记");
        reply(sender, NamedTextColor.GRAY,
                "  /zm remove <id>                  delete one mark",
                "  /zm remove <id>                  删除一条标记");
        reply(sender, NamedTextColor.GRAY,
                "  /zm clear <category|all>         delete a category (or everything)",
                "  /zm clear <分类|all>         删除某个分类（或全部）");
        reply(sender, NamedTextColor.GRAY,
                "  /zm doormark <doorId>            capture door body blocks by breaking them (no real break); stop/list/clear",
                "  /zm doormark <门id>            通过破坏方块捕获门主体（不会真破坏）；stop/list/clear");
        reply(sender, NamedTextColor.GRAY,
                "  /zm reload                       reload marks.yml",
                "  /zm reload                       重载 marks.yml");
        replyf(sender, NamedTextColor.AQUA,
                "  Categories: {0}", "  分类：{0}", MarkManager.categoriesText());
        reply(sender, NamedTextColor.DARK_GRAY,
                "  Saved to: plugins/ZombiesAA/marks.yml",
                "  保存位置：plugins/ZombiesAA/marks.yml");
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
