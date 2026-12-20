package io.github.zombiesaa.i18n;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Collection;

/**
 * Runtime (Paper/Adventure) delivery helpers for per-player localisation
 * (task-49). Pure text selection lives in {@link TextLang} / the domain text
 * catalogs; this class only resolves the receiver's language and sends the
 * matching {@link Component} to that receiver.
 *
 * <p><b>Team broadcasts:</b> never send one pre-rendered Component to the
 * whole team. Use {@link #broadcast(Collection, LocalizedLine)} or
 * {@link #broadcast(Collection, LocalizedLine, NamedTextColor)} with a
 * renderer; it is invoked once per online player with that player's own
 * client language.</p>
 *
 * <p>Console / RCON / other non-player senders have no client locale and
 * always receive English.</p>
 */
public final class LocalizedText {
    private LocalizedText() {
    }

    /** Renders one player-visible line for the given language key ({@code en}/{@code zh}). */
    @FunctionalInterface
    public interface LocalizedLine {
        Component at(String lang);
    }

    /** Language for a player: {@code zh*} locale → Chinese, otherwise English. */
    public static String lang(final Player player) {
        return player == null ? TextLang.EN : TextLang.languageFor(player.locale());
    }

    /** Language for any sender: players use their client locale, console/RCON fall back to English. */
    public static String lang(final CommandSender sender) {
        return sender instanceof Player player ? lang(player) : TextLang.EN;
    }

    /** Sends one localised Component to a player (no-op for null/offline players). */
    public static void send(final Player player, final LocalizedLine line) {
        if (player != null && player.isOnline() && line != null) {
            player.sendMessage(line.at(lang(player)));
        }
    }

    /** Sends one localised Component to a sender (console/RCON receive English). */
    public static void send(final CommandSender sender, final LocalizedLine line) {
        if (sender != null && line != null) {
            sender.sendMessage(line.at(lang(sender)));
        }
    }

    /** Sends a plain coloured line rendered for the player's own language. */
    public static void send(final Player player, final LocalizedLine line, final NamedTextColor color) {
        if (player != null && player.isOnline() && line != null) {
            player.sendMessage(line.at(lang(player)).colorIfAbsent(color));
        }
    }

    /** Sends a plain coloured line rendered for the sender's language. */
    public static void send(final CommandSender sender, final LocalizedLine line, final NamedTextColor color) {
        if (sender != null && line != null) {
            sender.sendMessage(line.at(lang(sender)).colorIfAbsent(color));
        }
    }

    /** Sets one player's actionbar from a per-language renderer. */
    public static void actionBar(final Player player, final LocalizedLine line) {
        if (player != null && player.isOnline() && line != null) {
            player.sendActionBar(line.at(lang(player)));
        }
    }

    /**
     * Broadcasts a localised plain coloured line to {@code audience}, rendering
     * it once per online player with that player's own language.
     */
    public static void broadcast(final Collection<? extends Player> audience,
                                 final LocalizedLine line, final NamedTextColor color) {
        broadcast(audience, lang -> line.at(lang).colorIfAbsent(color));
    }

    /** Broadcasts a renderer to {@code audience}, per online player language. */
    public static void broadcast(final Collection<? extends Player> audience, final LocalizedLine line) {
        if (audience == null || line == null) {
            return;
        }
        for (final Player player : audience) {
            if (player != null && player.isOnline()) {
                player.sendMessage(line.at(lang(player)));
            }
        }
    }
}
