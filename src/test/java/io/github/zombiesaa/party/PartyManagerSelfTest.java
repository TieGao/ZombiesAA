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
        System.out.println("PARTY_SELFTEST_PASS=" + passed);
    }
}
