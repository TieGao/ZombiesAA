package io.github.zombiesaa.api;

import org.bukkit.command.CommandSender;

import java.util.List;

/**
 * Companion subcommand handler. The main {@code /zombies} command forwards
 * {@code /zombies companion ...} here so the companion plugin owns all of its
 * command text and argument validation.
 */
public interface CompanionCommandHandler {

    boolean handle(final CommandSender sender, final String[] args);

    default List<String> tabComplete(final CommandSender sender, final String[] args) {
        return List.of();
    }
}
