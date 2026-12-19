package io.github.zombiesaa.party;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure party state: only UUIDs are stored, so it can be reused when the
 * Zombies and TowerWars codebases are merged later. A party exists only while
 * it has at least two members; the leader is always the first member.
 */
public final class PartyManager {
    public enum Result {
        OK, INVALID, NOT_IN_PARTY, NOT_LEADER, ALREADY_IN_PARTY,
        TARGET_IN_PARTY, TARGET_NOT_IN_PARTY, SELF, PARTY_FULL,
        NO_INVITE, INVITE_EXPIRED, PARTY_GONE,
        /**
         * The invite is on file but the state it was issued from no longer
         * holds: a solo invite whose inviter has meanwhile joined a party, or
         * a party invite whose inviter is no longer that party's leader.
         */
        INVITE_STALE
    }

    public record QuitOutcome(boolean wasInParty, List<UUID> before, List<UUID> remaining,
                              UUID newLeader, boolean dissolved) { }

    private static final class Party {
        private final UUID id;
        private final List<UUID> members = new ArrayList<>();

        private Party(final UUID id, final UUID leader) {
            this.id = id;
            members.add(leader);
        }
    }

    /**
     * Non-drifting invite ticket. It snapshots the inviter's state at the time
     * the invite was issued:
     * <ul>
     *   <li>{@code partyId == null}: the inviter was <b>solo</b> and invited
     *       {@code target} to form a new party together;</li>
     *   <li>{@code partyId != null}: the inviter was the <b>leader of that
     *       party</b> and invited {@code target} to join it.</li>
     * </ul>
     * {@link #accept(UUID)} only ever honours those recorded terms. It never
     * re-resolves "whichever party the inviter happens to be in now", so an
     * invite cannot drift into a party the inviter joined after inviting.
     */
    private record Invite(UUID inviter, UUID partyId, long expiresAt) { }

    private final int maxPartySize;
    private final long inviteTimeoutMillis;
    private final Map<UUID, Party> partiesById = new HashMap<>();
    private final Map<UUID, UUID> partyIdByMember = new HashMap<>();
    private final Map<UUID, Invite> invitesByTarget = new HashMap<>();

    public PartyManager(final int maxPartySize, final long inviteTimeoutMillis) {
        this.maxPartySize = Math.max(2, maxPartySize);
        this.inviteTimeoutMillis = Math.max(1L, inviteTimeoutMillis);
    }

    public int getMaxPartySize() {
        return maxPartySize;
    }

    public long getInviteTimeoutMillis() {
        return inviteTimeoutMillis;
    }

    public Result invite(final UUID inviter, final UUID target) {
        if (inviter == null || target == null) return Result.INVALID;
        if (inviter.equals(target)) return Result.SELF;
        final Party party = partyOf(inviter);
        if (party != null && !party.members.get(0).equals(inviter)) return Result.NOT_LEADER;
        if (inParty(target)) return Result.TARGET_IN_PARTY;
        final int currentSize = party == null ? 0 : party.members.size();
        if (currentSize >= maxPartySize) return Result.PARTY_FULL;
        invitesByTarget.put(target, new Invite(inviter, party == null ? null : party.id,
                System.currentTimeMillis() + inviteTimeoutMillis));
        return Result.OK;
    }

    public Result accept(final UUID target) {
        if (target == null) return Result.INVALID;
        if (inParty(target)) return Result.ALREADY_IN_PARTY;
        final Invite invite = invitesByTarget.get(target);
        if (invite == null) return Result.NO_INVITE;
        if (invite.expiresAt() <= System.currentTimeMillis()) {
            invitesByTarget.remove(target);
            return Result.INVITE_EXPIRED;
        }
        if (invite.partyId() == null) {
            return acceptSoloTicket(invite, target);
        }
        return acceptPartyTicket(invite, target);
    }

    /**
     * Solo ticket ("the inviter was alone when they invited you"): the only
     * thing it can ever produce is a brand-new party of inviter + target, and
     * only while the inviter is still solo. If the inviter has meanwhile
     * joined another party (as its leader or as a member), the ticket is
     * stale: accepting must never drop the target into that other party
     * without its leader's consent.
     */
    private Result acceptSoloTicket(final Invite invite, final UUID target) {
        if (partyOf(invite.inviter()) != null) {
            invitesByTarget.remove(target);
            return Result.INVITE_STALE;
        }
        final Party party = new Party(UUID.randomUUID(), invite.inviter());
        party.members.add(target);
        partiesById.put(party.id, party);
        partyIdByMember.put(invite.inviter(), party.id);
        partyIdByMember.put(target, party.id);
        invitesByTarget.remove(target);
        // Any other invitations the same inviter sent while solo are bound to
        // the party that just formed from their own invitation. They can then
        // only ever bring players into this party (while the inviter still
        // leads it) and never into some other party the inviter joins later.
        bindOutstandingSoloInvites(invite.inviter(), party.id);
        return Result.OK;
    }

    /**
     * Party ticket ("the inviter led party X when they invited you"): the only
     * thing it can ever produce is joining that recorded party X. If X has
     * been dissolved the ticket is dead ({@link Result#PARTY_GONE}); if the
     * inviter is no longer X's leader (they left and leadership moved on), the
     * new leader never invited the target, so the ticket is stale.
     */
    private Result acceptPartyTicket(final Invite invite, final UUID target) {
        final Party party = partiesById.get(invite.partyId());
        if (party == null) {
            invitesByTarget.remove(target);
            return Result.PARTY_GONE;
        }
        if (party.members.isEmpty() || !party.members.get(0).equals(invite.inviter())) {
            invitesByTarget.remove(target);
            return Result.INVITE_STALE;
        }
        return addToParty(party, target);
    }

    private Result addToParty(final Party party, final UUID target) {
        if (party.members.size() >= maxPartySize) return Result.PARTY_FULL;
        party.members.add(target);
        partyIdByMember.put(target, party.id);
        invitesByTarget.remove(target);
        return Result.OK;
    }

    /**
     * Rebinds every still-pending solo ticket sent by {@code inviter} to
     * {@code newPartyId}, the party formed from that inviter's own invitation.
     * Only tickets recorded as party-less (solo) for this exact inviter are
     * touched.
     */
    private void bindOutstandingSoloInvites(final UUID inviter, final UUID newPartyId) {
        for (final Map.Entry<UUID, Invite> entry : invitesByTarget.entrySet()) {
            final Invite pending = entry.getValue();
            if (pending.partyId() == null && inviter.equals(pending.inviter())) {
                entry.setValue(new Invite(inviter, newPartyId, pending.expiresAt()));
            }
        }
    }

    public Result leave(final UUID player) {
        if (player == null) return Result.INVALID;
        final Party party = partyOf(player);
        if (party == null) {
            partyIdByMember.remove(player);
            return Result.NOT_IN_PARTY;
        }
        party.members.remove(player);
        partyIdByMember.remove(player);
        // Invitations this player sent are NOT wiped here: accept() validates
        // each ticket against the snapshot it recorded. A party ticket of a
        // former leader turns into INVITE_STALE (party survived under a new
        // leader) or PARTY_GONE (party dissolved), a solo ticket only works
        // again once its inviter is genuinely solo again.
        if (party.members.size() < 2) dissolve(party);
        return Result.OK;
    }

    public Result kick(final UUID leader, final UUID target) {
        if (leader == null || target == null) return Result.INVALID;
        final Party party = partyOf(leader);
        if (party == null) return Result.NOT_IN_PARTY;
        if (!party.members.get(0).equals(leader)) return Result.NOT_LEADER;
        if (leader.equals(target)) return Result.SELF;
        if (!party.members.contains(target)) return Result.TARGET_NOT_IN_PARTY;
        party.members.remove(target);
        partyIdByMember.remove(target);
        // Same snapshot rule as leave(): the kicked member's outgoing tickets
        // are validated at accept time instead of being silently wiped.
        if (party.members.size() < 2) dissolve(party);
        return Result.OK;
    }

    public Result disband(final UUID leader) {
        if (leader == null) return Result.INVALID;
        final Party party = partyOf(leader);
        if (party == null) return Result.NOT_IN_PARTY;
        if (!party.members.get(0).equals(leader)) return Result.NOT_LEADER;
        dissolve(party);
        return Result.OK;
    }

    private void dissolve(final Party party) {
        partiesById.remove(party.id);
        for (final UUID member : party.members) {
            partyIdByMember.remove(member);
        }
        party.members.clear();
        // Tickets bound to this party stay in the ledger as tombstones: when
        // the target finally accepts one, acceptPartyTicket() finds no party
        // here and answers PARTY_GONE (and drops the ticket) instead of
        // silently letting the invite drift to some other party.
    }

    public List<UUID> getPartyMembers(final UUID anyMember) {
        if (anyMember == null) return List.of();
        final Party party = partyOf(anyMember);
        if (party == null || party.members.size() < 2) return List.of();
        return List.copyOf(party.members);
    }

    public UUID getLeader(final UUID member) {
        final List<UUID> members = getPartyMembers(member);
        return members.isEmpty() ? null : members.get(0);
    }

    public boolean inParty(final UUID member) {
        return member != null && !getPartyMembers(member).isEmpty();
    }

    public String partyIdOf(final UUID member) {
        if (member == null) return null;
        final Party party = partyOf(member);
        if (party == null || party.members.size() < 2) return null;
        return party.id.toString();
    }

    /**
     * Removes a quitting player from their party and returns enough context for
     * the listener to notify the remaining members.
     */
    public QuitOutcome onQuit(final UUID player) {
        invitesByTarget.remove(player);
        clearInvitesFrom(player);
        final List<UUID> before = getPartyMembers(player);
        if (before.isEmpty()) {
            partyIdByMember.remove(player);
            return new QuitOutcome(false, List.of(), List.of(), null, false);
        }
        final boolean wasLeader = before.get(0).equals(player);
        leave(player);
        final List<UUID> remaining = new ArrayList<>(before);
        remaining.remove(player);
        final boolean dissolved = remaining.size() < 2;
        final UUID newLeader = (!dissolved && wasLeader) ? remaining.get(0) : null;
        return new QuitOutcome(true, List.copyOf(before), List.copyOf(remaining), newLeader, dissolved);
    }

    private Party partyOf(final UUID member) {
        if (member == null) return null;
        final UUID partyId = partyIdByMember.get(member);
        return partyId == null ? null : partiesById.get(partyId);
    }

    private void clearInvitesFrom(final UUID inviter) {
        invitesByTarget.entrySet().removeIf(e -> inviter.equals(e.getValue().inviter()));
    }
}
