package io.github.zombiesaa.components;

import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.AmmoRefillRules;
import io.github.zombiesaa.components.ComponentHologramText;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.LuckyChestClaimRules;
import io.github.zombiesaa.components.LuckyReward;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpPickupFeedback;
import io.github.zombiesaa.components.PowerUpScheduleRules;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.components.TeamService;
import io.github.zombiesaa.components.WeaponShopRules;
import io.github.zombiesaa.map.AARegions;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.ComponentDisplayRules;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.VendingInteractionRules;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.i18n.TextLang;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import io.github.zombiesaa.game.*;

/**
 * Split from {@code M4ComponentSelfTest} during the 2026-12-21 src cleanup;
 * same assertions, same PASS accounting.
 */
public final class TeamServiceSelfTest {

    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final long expected, final long actual, final String name) {
        if (expected != actual) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 0.0001) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static <T extends Throwable> void expectThrows(final Class<T> expected, final Runnable action,
                                                           final String name) {
        try {
            action.run();
        } catch (final Throwable thrown) {
            if (expected.isInstance(thrown)) {
                passed++;
                return;
            }
            throw new AssertionError("FAIL: " + name + " threw " + thrown.getClass().getName(), thrown);
        }
        throw new AssertionError("FAIL: " + name + " did not throw " + expected.getName());
    }

    private static UUID id(final int n) {
        return new UUID(0L, 10_000L + n);
    }

    private static GameSession running(final GamePlayer... players) {
        final GameSession session = new GameSession("aa", players);
        check(session.markRunning(), "session enters RUNNING for test");
        return session;
    }

    private static void testTeamServices() {
        final GamePlayer p = new GamePlayer(id(11), "Kim");
        final GamePlayer q = new GamePlayer(id(12), "Lee");
        final GameSession countdown = new GameSession("aa", new GamePlayer(id(13), "Max"));
        eq(GameSession.TeamServiceOutcome.NOT_RUNNING,
                countdown.tryUseTeamService(id(13), TeamService.AMMO_SUPPLY).outcome(),
                "team service needs RUNNING");
        eq(GameSession.TeamServiceOutcome.INVALID,
                countdown.tryUseTeamService(id(13), null).outcome(), "null team service invalid");

        final GameSession s = running(p, q);
        eq(GameSession.TeamServiceOutcome.UNKNOWN_PLAYER,
                s.tryUseTeamService(id(999), TeamService.AMMO_SUPPLY).outcome(), "unknown payer");
        eq(GameSession.TeamServiceOutcome.INSUFFICIENT_GOLD,
                s.tryUseTeamService(p.getUuid(), TeamService.AMMO_SUPPLY).outcome(),
                "team service insufficient gold");
        p.addGold(20_000L);
        q.getPistol().tryFire(0L);
        final long beforeAmmo = p.getGold();
        final GameSession.TeamServiceResult ammo = s.tryUseTeamService(p.getUuid(), TeamService.AMMO_SUPPLY);
        eq(GameSession.TeamServiceOutcome.SUCCESS, ammo.outcome(), "Ammo Supply succeeds");
        eq(1_000L, ammo.cost(), "Ammo Supply costs 1000");
        eq(beforeAmmo - 1_000L, p.getGold(), "Ammo Supply charged to payer");
        eq(WeaponType.PISTOL.getMagazineSize(), q.getPistol().getAmmoInMagazine(),
                "Ammo Supply refills teammate's pistol");
        check(ammo.revivedPlayers().isEmpty(), "Ammo Supply revives nobody");

        final long beforeNoop = p.getGold();
        final GameSession.TeamServiceResult noop = s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE);
        eq(GameSession.TeamServiceOutcome.NOTHING_TO_DO, noop.outcome(),
                "Full Revive with nobody downed is rejected");
        eq(beforeNoop, p.getGold(), "rejected Full Revive charges nothing");

        check(s.markPlayerDowned(q.getUuid()).justDowned(), "down second player");
        check(q.isDowned(), "second player downed");
        check(!s.isAllDown(), "one alive player keeps the session RUNNING");
        final GameSession.TeamServiceResult revive = s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE);
        eq(GameSession.TeamServiceOutcome.SUCCESS, revive.outcome(), "Full Revive succeeds");
        eq(2_000L, revive.cost(), "Full Revive costs 2000");
        eq(List.of(q.getUuid()), revive.revivedPlayers(), "Full Revive reports revived teammate");
        check(!q.isDowned(), "Full Revive makes teammate alive");
        eq(beforeNoop - 2_000L, p.getGold(), "Full Revive charged to payer");
        eq(GameSession.TeamServiceOutcome.NOTHING_TO_DO,
                s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE).outcome(),
                "second Full Revive has nobody to revive");

        final long beforeWrath = p.getGold();
        final GameSession.TeamServiceResult wrath1 = s.tryUseTeamService(p.getUuid(), TeamService.DRAGONS_WRATH);
        eq(GameSession.TeamServiceOutcome.SUCCESS, wrath1.outcome(), "first Dragon's Wrath succeeds");
        eq(3_000L, wrath1.cost(), "first Dragon's Wrath costs 3000");
        eq(1, s.getDragonsWrathUses(), "Dragon's Wrath use count 1");
        eq(4_000L, s.getDragonsWrathCost(), "next Dragon's Wrath costs 4000");
        final GameSession.TeamServiceResult wrath2 = s.tryUseTeamService(p.getUuid(), TeamService.DRAGONS_WRATH);
        eq(GameSession.TeamServiceOutcome.SUCCESS, wrath2.outcome(), "second Dragon's Wrath succeeds");
        eq(4_000L, wrath2.cost(), "second Dragon's Wrath costs 4000");
        eq(beforeWrath - 7_000L, p.getGold(), "Dragon's Wrath charges 3000 then 4000");
        eq(5_000L, s.getDragonsWrathCost(), "third Dragon's Wrath would cost 5000");

        final GamePlayer poor = new GamePlayer(id(14), "Ned");
        final GameSession s2 = running(poor);
        final GameSession.TeamServiceResult poorWrath = s2.tryUseTeamService(poor.getUuid(), TeamService.DRAGONS_WRATH);
        eq(GameSession.TeamServiceOutcome.INSUFFICIENT_GOLD, poorWrath.outcome(),
                "unaffordable Dragon's Wrath rejected");
        eq(0, s2.getDragonsWrathUses(), "unaffordable Dragon's Wrath does not increment uses");

        final GamePlayer solo = new GamePlayer(id(15), "Oli");
        final GameSession soloSession = running(solo);
        soloSession.markPlayerDowned(solo.getUuid());
        eq(GamePhase.GAME_OVER, soloSession.getPhase(), "solo down ends the game");
        check(!soloSession.revivePlayer(solo.getUuid()), "a GAME_OVER session refuses revive");
    }

    /**
     * 2026-12-19 §26.3-A: DEAD (25 s revive window expired) teammates are a
     * sub-state of downed. They are not counted as alive, cannot be revived by
     * the single-player revive or the Team Machine Full Revive, must not make
     * the Team Machine charge anything, and only come back at the next round.
     */
    private static void testDeadTeammatesAndTeamMachine() {
        final GamePlayer p = new GamePlayer(id(20), "Pam");
        final GamePlayer q = new GamePlayer(id(21), "Quin");
        final GamePlayer r = new GamePlayer(id(22), "Rae");
        final GameSession s = running(p, q, r);
        check(s.beginRound(1, 3), "dead-team session starts round 1");
        p.addGold(10_000L);
        final long pGold = p.getGold();

        // q goes down and its 25 s revive window expires -> DEAD.
        check(s.markPlayerDowned(q.getUuid()).justDowned(), "down q");
        check(s.markPlayerDead(q.getUuid()), "q becomes DEAD when its revive window expires");
        check(q.isDead() && q.isDowned(), "DEAD q stays downed (still a corpse / sidebar row)");
        eq(GamePhase.RUNNING, s.getPhase(), "two alive teammates keep the session RUNNING");
        check(!s.isAllDown(), "DEAD + alive teammates is not all-down");
        eq(2L, s.aliveCount(), "DEAD q is not counted alive");

        // Only DEAD downed teammates: Full Revive is NOTHING_TO_DO and free.
        final GameSession.TeamServiceResult deadOnly =
                s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE);
        eq(GameSession.TeamServiceOutcome.NOTHING_TO_DO, deadOnly.outcome(),
                "Full Revive with only DEAD teammates returns NOTHING_TO_DO");
        eq(pGold, p.getGold(), "rejected Full Revive with only DEAD teammates charges nothing");
        check(deadOnly.revivedPlayers().isEmpty(), "NOTHING_TO_DO Full Revive revives nobody");
        check(q.isDead() && q.isDowned(), "DEAD q stays DEAD after the rejected Full Revive");

        // The single-player revive path refuses DEAD as well and changes nothing.
        check(!s.revivePlayer(q.getUuid()), "revivePlayer refuses a DEAD player");
        check(q.isDead() && q.isDowned() && q.getGold() == 0L && q.getKills() == 0,
                "refused revive leaves DEAD q's state untouched");
        check(!s.markPlayerDead(q.getUuid()), "second markPlayerDead on DEAD q is a no-op");
        check(!q.revive(), "GamePlayer.revive() returns false for DEAD q");

        // A revivable teammate alongside the DEAD one: Full Revive only brings
        // back the revivable teammate, still charges its 2000 G once, and
        // leaves the DEAD teammate dead.
        check(s.markPlayerDowned(r.getUuid()).justDowned(), "down r (still revivable)");
        final long beforeFullRevive = p.getGold();
        final GameSession.TeamServiceResult revive =
                s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE);
        eq(GameSession.TeamServiceOutcome.SUCCESS, revive.outcome(),
                "Full Revive succeeds with one revivable teammate");
        eq(2_000L, revive.cost(), "Full Revive costs 2000 G");
        eq(List.of(r.getUuid()), revive.revivedPlayers(),
                "Full Revive reports only the revivable teammate, never DEAD q");
        check(!r.isDowned() && !r.isDead(), "r is alive after Full Revive");
        check(q.isDead() && q.isDowned(), "DEAD q is not revived by Full Revive");
        eq(beforeFullRevive - 2_000L, p.getGold(), "Full Revive charged the payer exactly 2000 G");

        // Now only DEAD q remains downed: another Full Revive is free and rejected.
        final long afterFullRevive = p.getGold();
        eq(GameSession.TeamServiceOutcome.NOTHING_TO_DO,
                s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE).outcome(),
                "Full Revive with only DEAD q left returns NOTHING_TO_DO");
        eq(afterFullRevive, p.getGold(), "the second rejected Full Revive charges nothing");
        check(q.isDead() && q.isDowned(), "DEAD q is still DEAD after the second rejection");

        // Next round start brings DEAD q back; nothing is left for Full Revive.
        final List<UUID> roundStart = s.reviveAllAtRoundStart();
        eq(List.of(q.getUuid()), roundStart, "reviveAllAtRoundStart returns DEAD q");
        check(!q.isDead() && !q.isDowned(), "round-start revive clears q's DEAD + downed flags");
        eq(3L, s.aliveCount(), "all three teammates are alive after the round-start revive");
        check(s.reviveAllAtRoundStart().isEmpty(), "second reviveAllAtRoundStart is a no-op");
        eq(GameSession.TeamServiceOutcome.NOTHING_TO_DO,
                s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE).outcome(),
                "Full Revive after the round-start revive has nobody to revive");
        eq(afterFullRevive, p.getGold(), "Full Revive after the round-start revive charges nothing");

        // After the round-start revive the teammate is a normal revivable player.
        check(s.markPlayerDowned(q.getUuid()).justDowned(), "q can be downed again next round");
        check(!q.isDead(), "re-downed q is not DEAD");
        check(s.revivePlayer(q.getUuid()), "revivePlayer works again for re-downed q");
        check(!q.isDowned() && !q.isDead(), "q is alive after the normal revivePlayer");

        // GAME_OVER never accepts DEAD and never revives at round start.
        final GamePlayer solo = new GamePlayer(id(24), "Sol");
        final GameSession gone = running(solo);
        gone.markPlayerDowned(solo.getUuid());
        eq(GamePhase.GAME_OVER, gone.getPhase(), "solo down flips to GAME_OVER");
        check(!gone.markPlayerDead(solo.getUuid()), "GAME_OVER refuses markPlayerDead");
        check(!solo.isDead() && solo.isDowned(), "the solely downed player stays non-DEAD in GAME_OVER");
        check(gone.reviveAllAtRoundStart().isEmpty(), "GAME_OVER refuses reviveAllAtRoundStart");
    }

    /** 2026-12-19 feedback: the sidebar's area line follows the four AA rooms. */
    private static void testAreaRegions() {
        eq(4, AARegions.names().size(), "AA has four named rooms");
        eq(AARegions.PARK_ENTRANCE, AARegions.names().get(0), "Park Entrance listed first");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(10.5, 27.5), "spawn is Park Entrance");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(6.5, 27.5), "armor shop is Park Entrance");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(-5.5, 27.5), "ammo refill is Park Entrance");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(-13.5, 12.5), "rifle shop is Park Entrance");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(0.5, -14.5), "north end of Park Entrance");
        eq(AARegions.BUMPER_CARS, AARegions.areaAt(20.5, 0.5), "Bumper Cars centre");
        eq(AARegions.BUMPER_CARS, AARegions.areaAt(15.5, -8.5), "Bumper Cars north-west corner");
        eq(AARegions.FERRIS_WHEEL, AARegions.areaAt(21.5, 31.5), "Ferris Wheel ultimate machine");
        eq(AARegions.FERRIS_WHEEL, AARegions.areaAt(15.5, 20.5), "Ferris Wheel west edge");
        eq(AARegions.ROLLER_COASTER, AARegions.areaAt(-23.5, 32.5), "Roller Coaster lucky chest");
        eq(AARegions.ROLLER_COASTER, AARegions.areaAt(-23.5, 24.5), "Roller Coaster window");
        // Door thresholds stay Park Entrance until the player is inside the room.
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(12.5, 22.5), "Ferris door threshold is Park Entrance");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(-13.5, 22.5), "Roller door threshold is Park Entrance");
    }

    /** 2026-12-19 feedback: sidebar "Time:" row counts from the RUNNING start. */
    private static void testSessionClock() {
        final GamePlayer timed = new GamePlayer(id(60), "Tick");
        final GameSession timedSession = new GameSession("aa", timed);
        eq(0L, timedSession.getElapsedMillis(12_345L), "countdown session has no elapsed time");
        eq(0L, timedSession.getStartedAtMillis(), "countdown session has no start timestamp");
        check(timedSession.markRunning(), "session enters RUNNING for the clock test");
        final long start = timedSession.getStartedAtMillis();
        check(start > 0L, "RUNNING records the start timestamp");
        eq(5_000L, timedSession.getElapsedMillis(start + 5_000L), "elapsed time counts from RUNNING");
        eq(0L, timedSession.getElapsedMillis(start - 1_000L), "elapsed time never goes negative");
    }

    public static void main(final String[] args) throws Exception {
        testTeamServices();
        testDeadTeammatesAndTeamMachine();
        testAreaRegions();
        testSessionClock();
        System.out.println("TEAM_SERVICE_SELFTEST_PASS=" + passed);
    }
}
