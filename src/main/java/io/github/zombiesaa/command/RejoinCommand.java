package io.github.zombiesaa.command;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Player-facing commands for getting back into the active Zombies game:
 *
 * <ul>
 *   <li>{@code /forcejoin [player]} — join the active game mid-session
 *       (COUNTDOWN or RUNNING), or restore a participant who quit earlier
 *       (see {@link GameManager#forceJoin}).</li>
 *   <li>{@code /rejoin} is now owned by ArcadeCore: Core's unified command
 *       calls {@code ZombiesArcadeGame.requestRejoin}, which delegates to
 *       {@link GameManager#rejoin}. The branch below is kept only for
 *       direct/legacy invocation of an executor bound to a rejoin command.</li>
 * </ul>
 *
 * <p>{@code /forcejoin} is registered in {@code plugin.yml} with permission
 * {@code zombies.play}, so Bukkit refuses players without it before the
 * executor runs. Targeting another online player with {@code /forcejoin
 * <player>} additionally requires {@code zombies.admin} for player senders;
 * the console may always name a player.</p>
 */
public final class RejoinCommand implements CommandExecutor, TabCompleter {
    private final GameManager gameManager;

    public RejoinCommand(final GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public boolean onCommand(final CommandSender sender, final Command command,
                             final String label, final String[] args) {
        if ("rejoin".equalsIgnoreCase(command.getName())) {
            if (args.length > 0) {
                sender.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(sender),
                        "Usage: /rejoin", "用法：/rejoin"), NamedTextColor.YELLOW));
                return true;
            }
            gameManager.rejoin(sender);
            return true;
        }
        // /forcejoin [player]
        if (args.length > 1) {
            sender.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(sender),
                    "Usage: /forcejoin [player]", "用法：/forcejoin [玩家]"), NamedTextColor.YELLOW));
            return true;
        }
        gameManager.forceJoin(sender, args.length == 1 ? args[0] : null);
        return true;
    }

    @Override
    public List<String> onTabComplete(final CommandSender sender, final Command command,
                                      final String alias, final String[] args) {
        if ("forcejoin".equalsIgnoreCase(command.getName()) && args.length == 1
                && sender.hasPermission("zombies.admin")) {
            final String prefix = args[0].toLowerCase();
            final List<String> names = new ArrayList<>();
            for (final Player online : Bukkit.getOnlinePlayers()) {
                if (online.getName().toLowerCase().startsWith(prefix)) {
                    names.add(online.getName());
                }
            }
            return names;
        }
        return List.of();
    }
}
