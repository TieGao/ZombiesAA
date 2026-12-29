package io.github.zombiesaa.api;

import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable context passed to a {@link CompanionProvider} immediately before
 * the authoritative {@code GameSession} is constructed.
 *
 * <p>The companion plugin may spawn its server-side fake players here and
 * return them. The main plugin treats every returned player exactly like a
 * normal participant: it gets a {@code GamePlayer}, a snapshot, the normal
 * COUNTDOWN loadout and the normal round-one loadout. This is deliberately a
 * pre-start hook rather than a post-start "add player" call, because the
 * original participant list is captured by the {@code GameSession}
 * constructor.</p>
 */
public record CompanionStartRequest(CommandSender sender, String mapId, int maxPlayers,
                                    Location spawn, List<Player> humanPlayers,
                                    List<String> requestedCompanionNames,
                                    boolean explicitCompanionRestore) {
    public CompanionStartRequest {
        Objects.requireNonNull(mapId, "mapId");
        Objects.requireNonNull(spawn, "spawn");
        humanPlayers = humanPlayers == null ? List.of() : List.copyOf(humanPlayers);
        requestedCompanionNames = requestedCompanionNames == null ? List.of() : List.copyOf(requestedCompanionNames);
    }

    public CompanionStartRequest(final CommandSender sender, final String mapId, final int maxPlayers,
                                 final Location spawn, final List<Player> humanPlayers) {
        this(sender, mapId, maxPlayers, spawn, humanPlayers, List.of(), false);
    }

    public CompanionStartRequest(final CommandSender sender, final String mapId, final int maxPlayers,
                                 final Location spawn, final List<Player> humanPlayers,
                                 final List<String> requestedCompanionNames) {
        this(sender, mapId, maxPlayers, spawn, humanPlayers, requestedCompanionNames, false);
    }

    /** UUIDs of the human participants, in their original order. */
    public List<UUID> humanPlayerIds() {
        return humanPlayers.stream().map(Player::getUniqueId).toList();
    }

    /** First human participant, used as the default party leader/owner. */
    public UUID ownerId() {
        return humanPlayers.isEmpty() ? null : humanPlayers.get(0).getUniqueId();
    }
}
