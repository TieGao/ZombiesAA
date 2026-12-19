package io.github.zombiesaa.party;

import java.util.List;
import java.util.UUID;

/** Dependency-free self-test for PartyManager; run with scripts/test-party.ps1. */
public final class PartyManagerSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) throw new AssertionError("FAIL: " + name);
        passed++;
    }

    private static UUID id(final int n) {
        return new UUID(0, n);
    }

    public static void main(final String[] args) throws Exception {
        final PartyManager m = new PartyManager(4, 60_000L);
        final UUID a = id(1), b = id(2), c = id(3), d = id(4), e = id(5);
        check(m.invite(a, b) == PartyManager.Result.OK, "solo invite");
        check(m.invite(a, a) == PartyManager.Result.SELF, "self invite");
        check(m.getPartyMembers(a).isEmpty(), "no party before accept");
        check(m.accept(b) == PartyManager.Result.OK, "accept");
        check(m.getPartyMembers(a).equals(List.of(a, b)), "party a,b leader a");
        check(m.invite(b, c) == PartyManager.Result.NOT_LEADER, "member cannot invite");
        check(m.invite(a, c) == PartyManager.Result.OK, "leader invites c");
        check(m.accept(c) == PartyManager.Result.OK, "c accepts");
        check(m.getPartyMembers(c).size() == 3, "party size 3");
        check(m.invite(a, d) == PartyManager.Result.OK, "invite d");
        check(m.accept(d) == PartyManager.Result.OK, "d accepts");
        check(m.invite(a, e) == PartyManager.Result.PARTY_FULL, "full party");
        check(m.kick(b, d) == PartyManager.Result.NOT_LEADER, "non-leader kick");
        check(m.kick(a, d) == PartyManager.Result.OK, "leader kick d");
        check(m.getPartyMembers(a).size() == 3, "after kick size 3");
        check(m.leave(a) == PartyManager.Result.OK, "leader leaves");
        check(m.getLeader(b).equals(b), "new leader b");
        check(m.getPartyMembers(c).equals(List.of(b, c)), "remaining b,c");
        final PartyManager.QuitOutcome q = m.onQuit(b);
        check(q.wasInParty() && q.dissolved(), "leader quit dissolves 2-person party");
        check(m.getPartyMembers(c).isEmpty(), "party gone");

        final PartyManager m2 = new PartyManager(4, 10L);
        check(m2.invite(a, b) == PartyManager.Result.OK, "exp invite sent");
        Thread.sleep(30);
        check(m2.accept(b) == PartyManager.Result.INVITE_EXPIRED, "expired invite");
        check(m2.invite(a, b) == PartyManager.Result.OK, "invite again");
        check(m2.accept(b) == PartyManager.Result.OK, "accept again");
        check(m2.disband(b) == PartyManager.Result.NOT_LEADER, "non-leader disband");
        check(m2.disband(a) == PartyManager.Result.OK, "leader disband");
        check(m2.getPartyMembers(a).isEmpty(), "disbanded");

        // 2026-12-20 audit regression: invites are non-drifting tickets.
        testSoloInviteDoesNotDriftIntoInviterNewParty();
        testSoloInviteDoesNotDriftIntoAnotherSoloPair();
        testNormalSoloInviteAccept();
        testSoloInviterMultipleTicketsBoundToOwnParty();
        testLeaderInviteAfterLeaderGone();
        testQuitCancelsOwnTickets();
        testTargetAlreadyInParty();
        System.out.println("PARTY_SELFTEST_PASS=" + passed);
    }

    /**
     * Audit regression: a solo invite must be a non-drifting ticket.
     * A (solo) invites B; before B accepts, A joins C's team (C leads [C,D]).
     * The old accept() re-resolved "the party A is in now" and dropped B into
     * C's party without C's consent. B's accept must now be refused, change
     * nothing, and B may only join C's party through a fresh invite from C.
     */
    private static void testSoloInviteDoesNotDriftIntoInviterNewParty() {
        final PartyManager m = new PartyManager(4, 60_000L);
        final UUID a = id(11), b = id(12), c = id(13), d = id(14);
        check(m.invite(c, d) == PartyManager.Result.OK, "drift setup: C invites D");
        check(m.accept(d) == PartyManager.Result.OK, "drift setup: D accepts, C leads [C,D]");
        check(m.getPartyMembers(c).equals(List.of(c, d)), "drift setup: party is [C,D]");
        check(m.invite(a, b) == PartyManager.Result.OK, "solo A invites B");
        check(m.invite(c, a) == PartyManager.Result.OK, "C invites A into C's team");
        check(m.accept(a) == PartyManager.Result.OK, "A joins C's team before B accepts");
        check(m.getPartyMembers(c).equals(List.of(c, d, a)), "drift setup: C's party is [C,D,A]");
        check(m.getLeader(a).equals(c), "A is only a member of C's team, not its leader");
        check(m.accept(b) == PartyManager.Result.INVITE_STALE,
                "B's accept of A's old solo invite is refused as stale");
        check(!m.inParty(b), "B is not pulled into C's party by A's stale invite");
        check(m.getPartyMembers(c).equals(List.of(c, d, a)),
                "C's party is unchanged by the refused accept");
        check(m.accept(b) == PartyManager.Result.NO_INVITE, "the stale ticket is consumed by the refusal");
        check(!m.inParty(b), "B is still in no party after the second refusal");
        check(m.invite(a, b) == PartyManager.Result.NOT_LEADER,
                "A (plain member of C's team) cannot re-invite B");
        check(m.invite(c, b) == PartyManager.Result.OK, "C (the real leader) invites B");
        check(m.accept(b) == PartyManager.Result.OK, "B accepts C's own invite");
        check(m.getPartyMembers(c).equals(List.of(c, d, a, b)),
                "B joins C's party only through C's own invite");
    }

    /** Solo A invites B, then A joins a party formed by solo C's invite to A. */
    private static void testSoloInviteDoesNotDriftIntoAnotherSoloPair() {
        final PartyManager m = new PartyManager(4, 60_000L);
        final UUID a = id(21), b = id(22), c = id(23);
        check(m.invite(a, b) == PartyManager.Result.OK, "solo A invites B");
        check(m.invite(c, a) == PartyManager.Result.OK, "solo C invites A");
        check(m.accept(a) == PartyManager.Result.OK, "A accepts solo C's invite");
        check(m.getPartyMembers(c).equals(List.of(c, a)), "C's solo accept forms [C,A] with C leader");
        check(m.accept(b) == PartyManager.Result.INVITE_STALE,
                "B's old solo invite from A is stale once A is in C's party");
        check(!m.inParty(b), "B is not pulled into [C,A]");
        check(m.getPartyMembers(c).equals(List.of(c, a)), "[C,A] is unchanged");
        check(m.getLeader(a).equals(c), "A is not the leader of [C,A]");
    }

    /** Normal control: solo A invites B, B accepts -> fresh party [A,B] led by A. */
    private static void testNormalSoloInviteAccept() {
        final PartyManager m = new PartyManager(4, 60_000L);
        final UUID a = id(31), b = id(32);
        check(m.invite(a, b) == PartyManager.Result.OK, "normal solo invite A->B");
        check(!m.inParty(a) && !m.inParty(b), "no party exists before B accepts");
        check(m.accept(b) == PartyManager.Result.OK, "B accepts A's solo invite");
        check(m.getPartyMembers(a).equals(List.of(a, b)), "accepting a solo invite forms [A,B]");
        check(m.getPartyMembers(b).equals(List.of(a, b)), "B sees the same [A,B] party");
        check(m.getLeader(b).equals(a), "A is the leader of the new party");
        check(m.accept(b) == PartyManager.Result.ALREADY_IN_PARTY, "B accepting again is ALREADY_IN_PARTY");
        check(m.invite(b, a) == PartyManager.Result.NOT_LEADER, "B (member) cannot invite");
    }

    /**
     * A solo inviter may invite several players while still alone. The first
     * accept creates A's own party; the remaining ticket(s) are bound to that
     * same party and keep working while A still leads it. If A's party is
     * dissolved the bound ticket dies (PARTY_GONE) instead of drifting.
     */
    private static void testSoloInviterMultipleTicketsBoundToOwnParty() {
        final PartyManager m = new PartyManager(4, 60_000L);
        final UUID a = id(41), b = id(42), d = id(43);
        check(m.invite(a, b) == PartyManager.Result.OK, "solo A invites B");
        check(m.invite(a, d) == PartyManager.Result.OK, "solo A also invites D before anyone accepts");
        check(m.accept(b) == PartyManager.Result.OK, "B accepts first");
        check(m.getPartyMembers(a).equals(List.of(a, b)), "B's accept forms A's own party [A,B]");
        check(m.accept(d) == PartyManager.Result.OK,
                "D's pending solo ticket was bound to A's own party and still works");
        check(m.getPartyMembers(a).equals(List.of(a, b, d)), "D joins A's party: [A,B,D]");
        check(m.getLeader(d).equals(a), "A still leads [A,B,D]");

        final PartyManager m2 = new PartyManager(4, 60_000L);
        check(m2.invite(a, b) == PartyManager.Result.OK, "solo A invites B");
        check(m2.invite(a, d) == PartyManager.Result.OK, "solo A also invites D");
        check(m2.accept(b) == PartyManager.Result.OK, "B accepts first");
        check(m2.leave(a) == PartyManager.Result.OK, "leader A leaves [A,B]");
        check(m2.getPartyMembers(b).isEmpty(), "[A,B] dissolves");
        check(m2.accept(d) == PartyManager.Result.PARTY_GONE,
                "D's ticket was bound to A's dissolved party -> PARTY_GONE");
        check(!m2.inParty(d), "D is not placed into any party");
    }

    /**
     * A leads a party and invites B. Once A is no longer that party's leader
     * the ticket is stale; when the party is dissolved it is dead
     * (PARTY_GONE); while the party survives under A's leadership it stays
     * valid.
     */
    private static void testLeaderInviteAfterLeaderGone() {
        final UUID a = id(51), b = id(52), d = id(53), e = id(54);

        // (a) 3-person party [A,D,E]: A invites B, then A leaves; [D,E] survives under D.
        final PartyManager m = new PartyManager(4, 60_000L);
        check(m.invite(a, d) == PartyManager.Result.OK && m.accept(d) == PartyManager.Result.OK,
                "leader-gone(a) setup: [A,D]");
        check(m.invite(a, e) == PartyManager.Result.OK && m.accept(e) == PartyManager.Result.OK,
                "leader-gone(a) setup: [A,D,E]");
        check(m.invite(a, b) == PartyManager.Result.OK, "leader-gone(a): leader A invites B");
        check(m.leave(a) == PartyManager.Result.OK, "leader-gone(a): leader A leaves [A,D,E]");
        check(m.getPartyMembers(d).equals(List.of(d, e)),
                "leader-gone(a): party survives as [D,E]");
        check(m.getLeader(e).equals(d), "leader-gone(a): D is the new leader");
        check(m.accept(b) == PartyManager.Result.INVITE_STALE,
                "leader-gone(a): B's invite from A is stale once A is no longer leader");
        check(!m.inParty(b), "leader-gone(a): B is not added to [D,E] without D's consent");
        check(m.getPartyMembers(d).equals(List.of(d, e)),
                "leader-gone(a): [D,E] is unchanged by the refused accept");

        // (b) 2-person party [A,D]: A invites B, then A leaves -> party dissolves.
        final PartyManager m2 = new PartyManager(4, 60_000L);
        check(m2.invite(a, d) == PartyManager.Result.OK && m2.accept(d) == PartyManager.Result.OK,
                "leader-gone(b) setup: [A,D]");
        check(m2.invite(a, b) == PartyManager.Result.OK, "leader-gone(b): leader A invites B");
        check(m2.leave(a) == PartyManager.Result.OK, "leader-gone(b): leader A leaves [A,D]");
        check(m2.getPartyMembers(d).isEmpty(), "leader-gone(b): [A,D] dissolves when A leaves");
        check(m2.accept(b) == PartyManager.Result.PARTY_GONE,
                "leader-gone(b): B's invite is dead (PARTY_GONE) once A's party dissolved");
        check(!m2.inParty(b), "leader-gone(b): B is not added anywhere");

        // (c) 2-person party [A,D]: A invites B, then A kicks D -> party dissolves.
        final PartyManager m3 = new PartyManager(4, 60_000L);
        check(m3.invite(a, d) == PartyManager.Result.OK && m3.accept(d) == PartyManager.Result.OK,
                "leader-gone(c) setup: [A,D]");
        check(m3.invite(a, b) == PartyManager.Result.OK, "leader-gone(c): leader A invites B");
        check(m3.kick(a, d) == PartyManager.Result.OK, "leader-gone(c): A kicks D, the only other member");
        check(m3.getPartyMembers(a).isEmpty(), "leader-gone(c): [A,D] dissolves after the kick");
        check(m3.accept(b) == PartyManager.Result.PARTY_GONE,
                "leader-gone(c): B's invite is dead after A's party dissolved by the kick");
        check(!m3.inParty(b), "leader-gone(c): B is not added anywhere after the kick");

        // (d) 3-person party [A,D,E]: A invites B, then A disbands.
        final PartyManager m4 = new PartyManager(4, 60_000L);
        check(m4.invite(a, d) == PartyManager.Result.OK && m4.accept(d) == PartyManager.Result.OK,
                "leader-gone(d) setup: [A,D]");
        check(m4.invite(a, e) == PartyManager.Result.OK && m4.accept(e) == PartyManager.Result.OK,
                "leader-gone(d) setup: [A,D,E]");
        check(m4.invite(a, b) == PartyManager.Result.OK, "leader-gone(d): leader A invites B");
        check(m4.disband(a) == PartyManager.Result.OK, "leader-gone(d): A disbands [A,D,E]");
        check(m4.getPartyMembers(d).isEmpty(), "leader-gone(d): party is gone after disband");
        check(m4.accept(b) == PartyManager.Result.PARTY_GONE,
                "leader-gone(d): B's invite is dead after disband");
        check(!m4.inParty(b), "leader-gone(d): B is not added anywhere after disband");

        // (e) Positive control: [A,D,E], A invites B, A kicks E (not B).
        // The party [A,D] survives under the same leader A, so B can still join.
        final PartyManager m5 = new PartyManager(4, 60_000L);
        check(m5.invite(a, d) == PartyManager.Result.OK && m5.accept(d) == PartyManager.Result.OK,
                "leader-gone(e) setup: [A,D]");
        check(m5.invite(a, e) == PartyManager.Result.OK && m5.accept(e) == PartyManager.Result.OK,
                "leader-gone(e) setup: [A,D,E]");
        check(m5.invite(a, b) == PartyManager.Result.OK, "leader-gone(e): leader A invites B");
        check(m5.kick(a, e) == PartyManager.Result.OK, "leader-gone(e): A kicks E ([A,D,E] -> [A,D])");
        check(m5.accept(b) == PartyManager.Result.OK,
                "leader-gone(e): B's invite stays valid (same leader A, party [A,D])");
        check(m5.getPartyMembers(a).equals(List.of(a, d, b)),
                "leader-gone(e): B joins the surviving [A,D] -> [A,D,B]");

        // (f) Positive control: [A,D,E], A invites B, non-leader D leaves.
        final PartyManager m6 = new PartyManager(4, 60_000L);
        check(m6.invite(a, d) == PartyManager.Result.OK && m6.accept(d) == PartyManager.Result.OK,
                "leader-gone(f) setup: [A,D]");
        check(m6.invite(a, e) == PartyManager.Result.OK && m6.accept(e) == PartyManager.Result.OK,
                "leader-gone(f) setup: [A,D,E]");
        check(m6.invite(a, b) == PartyManager.Result.OK, "leader-gone(f): leader A invites B");
        check(m6.leave(d) == PartyManager.Result.OK, "leader-gone(f): member D leaves");
        check(m6.getPartyMembers(a).equals(List.of(a, e)), "leader-gone(f): party [A,E] survives");
        check(m6.accept(b) == PartyManager.Result.OK, "leader-gone(f): B can still accept A's invite");
        check(m6.getPartyMembers(a).equals(List.of(a, e, b)),
                "leader-gone(f): B joins [A,E] -> [A,E,B]");

        // (g) Capacity: the party fills up between invite and accept.
        final PartyManager m7 = new PartyManager(3, 60_000L);
        check(m7.invite(a, d) == PartyManager.Result.OK && m7.accept(d) == PartyManager.Result.OK,
                "leader-gone(g) setup: [A,D]");
        check(m7.invite(a, b) == PartyManager.Result.OK, "leader-gone(g): A invites B while size 2 < max 3");
        check(m7.invite(a, e) == PartyManager.Result.OK, "leader-gone(g): A invites E while size 2 < max 3");
        check(m7.accept(e) == PartyManager.Result.OK, "leader-gone(g): E accepts -> [A,D,E] is full");
        check(m7.accept(b) == PartyManager.Result.PARTY_FULL,
                "leader-gone(g): B's accept is refused while the party is full");
        check(!m7.inParty(b), "leader-gone(g): B is not added to the full party");
        check(m7.leave(d) == PartyManager.Result.OK, "leader-gone(g): D leaves -> [A,E]");
        check(m7.accept(b) == PartyManager.Result.OK,
                "leader-gone(g): B can accept its still-valid ticket once a slot is free");
        check(m7.getPartyMembers(a).equals(List.of(a, e, b)),
                "leader-gone(g): B joins [A,E] -> [A,E,B]");
    }

    /** Quitting still cancels the quitter's own tickets (explicit disconnect cleanup). */
    private static void testQuitCancelsOwnTickets() {
        final PartyManager m = new PartyManager(4, 60_000L);
        final UUID a = id(61), b = id(62);
        check(m.invite(a, b) == PartyManager.Result.OK, "quit(a): solo A invites B");
        final PartyManager.QuitOutcome qa = m.onQuit(a);
        check(!qa.wasInParty(), "quit(a): solo A quitting was not in a party");
        check(m.accept(b) == PartyManager.Result.NO_INVITE,
                "quit(a): B cannot accept after the solo inviter quit");

        final PartyManager m2 = new PartyManager(4, 60_000L);
        check(m2.invite(a, b) == PartyManager.Result.OK, "quit(b): solo A invites B");
        m2.onQuit(b);
        check(m2.accept(b) == PartyManager.Result.NO_INVITE,
                "quit(b): B's own pending invite is dropped when B quits");

        final PartyManager m3 = new PartyManager(4, 60_000L);
        final UUID d = id(63), e = id(64);
        check(m3.invite(a, d) == PartyManager.Result.OK && m3.accept(d) == PartyManager.Result.OK,
                "quit(leader) setup: [A,D]");
        check(m3.invite(a, e) == PartyManager.Result.OK && m3.accept(e) == PartyManager.Result.OK,
                "quit(leader) setup: [A,D,E]");
        check(m3.invite(a, b) == PartyManager.Result.OK, "quit(leader): leader A invites B");
        final PartyManager.QuitOutcome q = m3.onQuit(a);
        check(q.wasInParty() && !q.dissolved() && d.equals(q.newLeader()),
                "quit(leader): A quitting leaves [D,E] under new leader D");
        check(m3.accept(b) == PartyManager.Result.NO_INVITE,
                "quit(leader): leader A's pending invites are cancelled when A quits");
        check(!m3.inParty(b), "quit(leader): B is not added after A quit");
    }

    /** A ticket never overrides the target's current party membership. */
    private static void testTargetAlreadyInParty() {
        final PartyManager m = new PartyManager(4, 60_000L);
        final UUID a = id(71), b = id(72), c = id(73);
        check(m.invite(a, b) == PartyManager.Result.OK, "target-in-party: solo A invites B");
        check(m.invite(c, b) == PartyManager.Result.OK,
                "target-in-party: solo C also invites B (the newest invite replaces the older one)");
        check(m.accept(b) == PartyManager.Result.OK, "target-in-party: B accepts C's invite");
        check(m.getPartyMembers(c).equals(List.of(c, b)), "target-in-party: B is in C's party");
        check(m.accept(b) == PartyManager.Result.ALREADY_IN_PARTY,
                "target-in-party: B cannot accept another invite while in a party");
        check(m.invite(a, b) == PartyManager.Result.TARGET_IN_PARTY,
                "target-in-party: A cannot invite B while B is in a party");
    }
}
