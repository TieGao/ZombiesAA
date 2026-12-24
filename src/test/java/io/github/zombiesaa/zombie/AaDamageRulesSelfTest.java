package io.github.zombiesaa.zombie;

import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;

import java.util.UUID;

import static io.github.zombiesaa.core.content.ZombieKind.*;
import static io.github.zombiesaa.core.session.GameDifficulty.*;

public final class AaDamageRulesSelfTest {
    private static int checks;

    private static void check(final boolean ok, final String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    private static void eq(final double expected, final double actual) {
        check(Math.abs(expected - actual) < 1e-8, "expected " + expected + " got " + actual);
    }

    private static double attack(final ZombieKind kind, final int round) {
        return AaDamageRules.attack(kind, round, ZombieRoundStats.mainHandForRound(kind, round));
    }

    public static void main(final String[] args) {
        for (final String id : new String[]{"aa", "alien_arcadium", "de", "bb", "pr", "custom"}) {
            final var game = new GameSession(id, new GamePlayer(UUID.randomUUID(), "Test"));
            check(game.isAlienArcadium() == (id.equals("aa") || id.equals("alien_arcadium")), id);
        }
        for (final ZombieKind kind : ZombieKind.values()) {
            for (int r = 1; r <= 105; r++) {
                final double value = attack(kind, r);
                check(Double.isFinite(value) && value >= 0 && value <= 26, kind + " r" + r);
                if (SpecialMobRules.isMeleeDisabled(kind)) eq(0, value);
            }
        }
        eq(5, attack(ALIEN, 1));
        eq(7, attack(ALIEN, 9));
        eq(16, attack(ALIEN, 50));
        eq(6, attack(SPACE_GRUNT, 3));
        eq(7, attack(SPACE_GRUNT, 18));
        eq(8, attack(SPACE_GRUNT, 29));
        eq(6, attack(PIG_ZOMBIE, 16));
        eq(9, attack(PIG_ZOMBIE, 34));
        eq(7.8, attack(PIG_ZOMBIE, 38));
        eq(3, attack(WORM_ZOMBIE, 5));
        eq(13, attack(WORM_ZOMBIE, 94));
        eq(9.4, attack(EARTHWORM, 94));
        eq(12, attack(SENTINEL, 95));
        eq(12, attack(GIANT, 15));
        eq(14, attack(GIANT_IRON, 22));
        eq(16, attack(GIANT_DIAMOND, 30));
        eq(21, attack(GIANT_DIAMOND, 38));
        eq(18, attack(GIANT_DIAMOND, 42));
        eq(23, AaDamageRules.attack(RAINBOW_GIANT, 85, ZombieRoundStats.mainHandForRound(RAINBOW_GIANT, 85, 4, 26)));
        eq(26, AaDamageRules.attack(RAINBOW_GIANT, 85, ZombieRoundStats.mainHandForRound(RAINBOW_GIANT, 85, 5, 30)));
        eq(18, attack(THE_OLD_ONE, 40));
        eq(20, AaDamageRules.attack(THE_OLD_ONE, 60, "DIAMOND_AXE"));
        eq(3, AaDamageRules.attack(THE_OLD_ONE, 102, "PAPER"));
        eq(12, attack(ZOMBIE_WOLF, 91));
        eq(21, attack(FIRE_LORD, 95));
        eq(19, attack(MOLTEN_ZOMBIE, 95));
        eq(11, attack(DA_BOMB, 96));
        eq(13, attack(GUARDIAN_ZOMBIE, 99));
        eq(0, attack(WORLD_ENDER, 101));
        eq(1, StrengthRules.ironGolemMeleeDamage(20, 1, 15));
        eq(2, StrengthRules.ironGolemMeleeDamage(54, 0, 0));
        eq(5, AaDamageRules.bolt(SPACE_BLASTER, 6));
        eq(10, AaDamageRules.bolt(SPACE_BLASTER, 55));
        eq(12, AaDamageRules.bolt(MINI_SPACE_BLASTER, 60));
        eq(4.25, AaDamageRules.bolt(RAINBOW_ZOMBIE, 38));
        eq(10, AaDamageRules.bolt(GUARDIAN_ZOMBIE, 99));
        eq(1.2, AaDamageRules.arrowCoefficient(1, 0));
        eq(3, AaDamageRules.arrowCoefficient(79, 15));
        eq(18, AaDamageRules.blazeImpact(NORMAL));
        eq(27, AaDamageRules.blazeImpact(RIP));
        eq(10, AaDamageRules.blazeImpact(EZ));
        eq(8, AaDamageRules.ghast(0));
        eq(0, AaDamageRules.ghast(3));
        eq(4, AaDamageRules.cube(BLOB, 47, 8, false, false));
        eq(6, AaDamageRules.cube(MAGMA_BLOB, 91, 9, false, false));
        eq(3, AaDamageRules.cube(MAGMA_BLOB, 91, 15, true, false));
        eq(2.0 / 3, AaDamageRules.cube(MAGMA_BLOB, 91, 2, false, true));
        eq(2, AaDamageRules.cube(MEGA_BLOB, 25, 23, false, false));
        eq(4, AaDamageRules.cube(MEGA_MAGMA, 57, 23, false, false));
        eq(42, AaDamageRules.creeper(48, NORMAL, 0));
        eq(54, AaDamageRules.creeper(93, NORMAL, 0));
        eq(200, AaDamageRules.creeper(48, RIP, 0));
        for (final GameDifficulty difficulty : GameDifficulty.values()) {
            double last = Double.POSITIVE_INFINITY;
            for (int i = 0; i <= 40; i++) {
                final double current = AaDamageRules.creeper(48, difficulty, i / 10.0);
                check(current > 0 && current < last, "falloff " + i);
                last = current;
            }
            eq(6, last);
            eq(0, AaDamageRules.creeper(48, difficulty, 4.01));
            eq(0, AaDamageRules.creeper(48, difficulty, Double.NaN));
        }
        System.out.println("AA_DAMAGE_RULES_SELFTEST_PASS=" + checks);
    }
}
