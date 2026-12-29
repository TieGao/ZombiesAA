package io.github.zombiesaa.arcade;

import io.github.arcadecore.api.ArcadeApi;
import io.github.arcadecore.api.LeaseAcquireResult;
import io.github.arcadecore.api.LeaseAdvanceResult;
import io.github.arcadecore.api.LeaseDenial;
import io.github.arcadecore.api.LeaseDenialCode;
import io.github.arcadecore.api.LeaseState;
import io.github.arcadecore.api.PartySnapshot;
import io.github.arcadecore.api.PlayerLease;
import io.github.arcadecore.api.PlayerLeaseService;
import io.github.zombiesaa.i18n.TextLang;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * ZombiesAA's single match-lease boundary with ArcadeCore.
 *
 * <p>One ZombiesAA session owns one ticket and (once round 1 starts) one
 * match id. Every player that enters the session is leased atomically before
 * ZombiesAA changes their inventory or teleports them; every exit goes through
 * the same lease service so Core can restore the lobby baseline and return the
 * player to the lobby they came from. ZombiesAA never captures or restores its
 * own lobby {@code PlayerSnapshot}.</p>
 */
public final class ArcadeLeaseService {
    public static final String GAME_ID = "zombies";

    private final ArcadeApi api;
    private final PlayerLeaseService leases;
    private UUID currentTicketId;
    private UUID currentMatchId;

    public ArcadeLeaseService(final ArcadeApi api) {
        this.api = Objects.requireNonNull(api, "api");
        this.leases = api.leases();
    }

    public ArcadeApi api() {
        return api;
    }

    public UUID currentTicketId() {
        return currentTicketId;
    }

    public UUID currentMatchId() {
        return currentMatchId;
    }

    public boolean hasActiveTicket() {
        return currentTicketId != null;
    }

    public Optional<PlayerLease> leaseOf(final UUID playerId) {
        if (playerId == null) {
            return Optional.empty();
        }
        return leases.leaseOf(playerId).filter(lease -> GAME_ID.equalsIgnoreCase(lease.gameId()));
    }

    public boolean isLeased(final UUID playerId) {
        return leaseOf(playerId).isPresent();
    }

    /**
     * Releases any stale ticket and starts a new ticket for a brand-new or
     * resumed match. Callers must only use this when no ZombiesAA session is
     * active.
     */
    public void beginNewTicket() {
        releaseAll();
        currentTicketId = UUID.randomUUID();
        currentMatchId = null;
    }

    /**
     * Atomically leases every participant under the current ticket.
     *
     * <p>Participants are passed as one explicit group snapshot: this includes
     * party members and any companion players spawned by the optional companion
     * plugin, and prevents Core from silently pulling in a different party
     * membership than the one this start request validated.</p>
     */
    public LeaseAcquireResult acquireParticipants(final Collection<UUID> participantIds,
                                                  final LeaseState initialState) {
        if (currentTicketId == null) {
            return LeaseAcquireResult.rejected(
                    LeaseDenial.requestError(null, LeaseDenialCode.INVALID_REQUEST));
        }
        final List<UUID> members = participantIds == null ? List.of()
                : participantIds.stream().filter(Objects::nonNull).distinct().toList();
        if (members.isEmpty()) {
            return LeaseAcquireResult.rejected(
                    LeaseDenial.requestError(null, LeaseDenialCode.EMPTY_PARTY));
        }
        final PartySnapshot group = members.size() == 1
                ? PartySnapshot.solo(members.get(0))
                : new PartySnapshot(UUID.randomUUID(), members.get(0), members);
        return leases.tryAcquireAll(group, GAME_ID, currentTicketId, initialState);
    }

    public LeaseAcquireResult acquireSolo(final UUID playerId, final LeaseState initialState) {
        return acquireParticipants(playerId == null ? List.of() : List.of(playerId), initialState);
    }

    /**
     * Advances the whole current ticket to PLAYING and binds a match id.
     * ZombiesAA keeps every participant (including downed players) in PLAYING
     * at the Core level; downed/quit state is game-owned. This makes the same
     * ticket-wide advance safe for later rejoin/forcejoin acquisitions.
     *
     * @return {@code true} when the advance succeeded
     */
    public boolean markPlaying() {
        if (currentTicketId == null) {
            return false;
        }
        final UUID matchId = currentMatchId != null ? currentMatchId : UUID.randomUUID();
        final LeaseAdvanceResult result = leases.advanceTicket(
                GAME_ID, currentTicketId, matchId, LeaseState.PLAYING);
        if (result.success()) {
            currentMatchId = matchId;
            return true;
        }
        return false;
    }

    /**
     * Releases one player's lease under the current ticket (online countdown
     * leave, game quit, rejoin rollback). Core performs the lobby restore.
     */
    public boolean releasePlayer(final UUID playerId) {
        if (playerId == null || currentTicketId == null) {
            return false;
        }
        return !leases.releasePlayer(playerId, GAME_ID, currentTicketId).isEmpty();
    }

    /**
     * Releases every lease of the current ticket/match and clears the local
     * ticket. Safe to call repeatedly and from cleanup/abort/shutdown paths.
     */
    public void releaseAll() {
        final UUID ticket = currentTicketId;
        final UUID match = currentMatchId;
        currentTicketId = null;
        currentMatchId = null;
        if (ticket != null) {
            leases.releaseTicket(GAME_ID, ticket);
        }
        if (match != null) {
            // Defensive: normally releaseTicket already removed every lease,
            // including any rejoin lease that reused the same ticket.
            leases.releaseMatch(GAME_ID, match);
        }
    }

    public int leasedPlayerCount() {
        if (currentTicketId == null) {
            return 0;
        }
        return leases.leasesOfTicket(GAME_ID, currentTicketId).size();
    }

    public boolean hasLeases() {
        return leasedPlayerCount() > 0;
    }

    /**
     * Player-facing reason for a failed atomic acquisition, localized to the
     * requester's client language.
     */
    public String describeFailure(final LeaseAcquireResult result, final String lang) {
        if (result == null || result.success() || result.denials().isEmpty()) {
            return TextLang.pick(lang,
                    "Could not reserve a player session; please try again.",
                    "无法预留玩家会话，请重试。");
        }
        final LeaseDenial denial = result.denials().get(0);
        final String name = denial.playerId() == null ? "?" : playerName(denial.playerId());
        return switch (denial.code()) {
            case OFFLINE -> TextLang.fmt(lang,
                    "Party member is offline: {0}", "队伍成员不在线：{0}", name);
            case ALREADY_LEASED -> {
                final PlayerLease existing = denial.existingLease();
                final String game = existing == null ? "?" : existing.gameId();
                if (GAME_ID.equalsIgnoreCase(game)) {
                    yield TextLang.fmt(lang,
                            "{0} is already in a Zombies game.",
                            "{0} 已经在 Zombies 对局中。", name);
                }
                yield TextLang.fmt(lang,
                        "{0} is busy in another game ({1}).",
                        "{0} 正在其他游戏中（{1}）。", name, game);
            }
            case EMPTY_PARTY -> TextLang.pick(lang,
                    "No players to start the game with.",
                    "没有可用于开局的玩家。");
            default -> TextLang.pick(lang,
                    "Could not reserve a player session; please try again.",
                    "无法预留玩家会话，请重试。");
        };
    }

    private static String playerName(final UUID id) {
        final Player online = Bukkit.getPlayer(id);
        return online == null ? id.toString() : online.getName();
    }
}
