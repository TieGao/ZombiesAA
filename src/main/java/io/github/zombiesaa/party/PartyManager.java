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
        NO_INVITE, INVITE_EXPIRED, PARTY_GONE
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
        if (invite.partyId() != null) {
            final Party party = partiesById.get(invite.partyId());
            if (party == null) {
                invitesByTarget.remove(target);
                return Result.PARTY_GONE;
            }
            return addToParty(party, target);
        }
        final UUID inviterPartyId = partyIdByMember.get(invite.inviter());
        if (inviterPartyId != null) {
            final Party inviterParty = partiesById.get(inviterPartyId);
            if (inviterParty != null) return addToParty(inviterParty, target);
            partyIdByMember.remove(invite.inviter());
        }
        final Party party = new Party(UUID.randomUUID(), invite.inviter());
        party.members.add(target);
        partiesById.put(party.id, party);
        partyIdByMember.put(invite.inviter(), party.id);
        partyIdByMember.put(target, party.id);
        invitesByTarget.remove(target);
        clearInvitesFrom(target);
        return Result.OK;
    }

    private Result addToParty(final Party party, final UUID target) {
        if (party.members.size() >= maxPartySize) return Result.PARTY_FULL;
        party.members.add(target);
        partyIdByMember.put(target, party.id);
        invitesByTarget.remove(target);
        clearInvitesFrom(target);
        return Result.OK;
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
        clearInvitesFrom(player);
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
        clearInvitesFrom(target);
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
            clearInvitesFrom(member);
        }
        party.members.clear();
        invitesByTarget.entrySet().removeIf(e -> party.id.equals(e.getValue().partyId()));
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
