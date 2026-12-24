package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;

import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.WaveDefinition;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.zombie.CubeSpawnSafety;
import io.github.zombiesaa.zombie.DamageReductionRules;
import io.github.zombiesaa.zombie.EndgameRules;
import io.github.zombiesaa.zombie.ElderGuardianWarningSequence;
import io.github.zombiesaa.zombie.FireballRules;
import io.github.zombiesaa.zombie.GiantWarningSequence;
import io.github.zombiesaa.zombie.HeavyMobRules;
import io.github.zombiesaa.zombie.InstaKillRules;
import io.github.zombiesaa.zombie.RainbowArmorPalette;
import io.github.zombiesaa.zombie.RangedVolleyRules;
import io.github.zombiesaa.zombie.SpecialMobRules;
import io.github.zombiesaa.zombie.SpaceBlasterRules;
import io.github.zombiesaa.zombie.StrengthRules;
import io.github.zombiesaa.zombie.UfoDropRules;
import io.github.zombiesaa.zombie.UfoVisualRules;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.session.WeaponState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import io.github.zombiesaa.game.*;

/**
 * Split from {@code M5RoundSelfTest} during the 2026-12-21 src cleanup;
 * same assertions, same PASS accounting.
 */
public final class ZombieStatsSelfTest {

    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        // Number-aware equality so int/long/Integer literals and double stats
        // can all be compared with one overload without Java overload ambiguity.
        final boolean ok;
        if (expected instanceof Number a && actual instanceof Number b) {
            ok = (expected instanceof Double || expected instanceof Float || actual instanceof Double
                    || actual instanceof Float)
                    ? Double.compare(a.doubleValue(), b.doubleValue()) == 0
                    : a.longValue() == b.longValue();
        } else {
            ok = Objects.equals(expected, actual);
        }
        if (!ok) {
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

    private static int at(final MapDefinition map, final int round, final int waveIndex, final ZombieKind kind) {
        final RoundDefinition rd = map.round(round).orElseThrow();
        return rd.waves().get(waveIndex).zombies().getOrDefault(kind, 0);
    }

    private static Map<String, Object> wave(final int at, final Map<String, Object> zombies) {
        final Map<String, Object> wave = new LinkedHashMap<>();
        wave.put("at", at);
        wave.put("zombies", zombies);
        return wave;
    }

    private static Map<String, Object> round(final int number, final List<Map<String, Object>> waves) {
        final Map<String, Object> round = new LinkedHashMap<>();
        round.put("round", number);
        round.put("waves", waves);
        return round;
    }

    private static void testZombieRoundStats() {
        eq(20.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 1), "Alien R1 hp 20");
        eq(20.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 7), "Alien R7 hp 20");
        eq(22.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 8), "Alien R8 hp 22 (tofix3 anchor)");
        eq(25.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 11), "Alien R11 hp 25");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 15), "Alien R15 hp 30");
        eq(34.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 17), "Alien R17 hp 34");
        eq(34.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 30), "Alien R30 hp 34");
        eq(80.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 50), "Alien R50 hp 80");
        eq(25.0, ZombieKind.SPACE_GRUNT.maxHealth(), "Space Grunt 25 HP (initial, tofix3)");
        eq(20.0, ZombieKind.PIG_ZOMBIE.maxHealth(), "Pig Zombie 20 HP (R4, tofix3)");
        eq(25.0, ZombieRoundStats.maxHealth(ZombieKind.SPACE_GRUNT, 5), "other kinds: kind value");
        eq("WOODEN_AXE", ZombieRoundStats.mainHandForRound(ZombieKind.ALIEN, 1), "Alien R1 wooden axe");
        eq("WOODEN_AXE", ZombieRoundStats.mainHandForRound(ZombieKind.ALIEN, 7), "Alien R7 wooden axe");
        eq("STONE_AXE", ZombieRoundStats.mainHandForRound(ZombieKind.ALIEN, 8), "Alien R8 stone axe");
        eq("IRON_AXE", ZombieRoundStats.mainHandForRound(ZombieKind.ALIEN, 9), "Alien R9 iron axe");
        eq("IRON_AXE", ZombieRoundStats.mainHandForRound(ZombieKind.ALIEN, 30), "Alien R30 iron axe");
        eq("STONE_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.SPACE_GRUNT, 17), "Space Grunt R17 stone sword");
        eq("IRON_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.SPACE_GRUNT, 18), "Space Grunt R18 iron sword");
        eq("IRON_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.SPACE_GRUNT, 28), "Space Grunt R28 iron sword");
        eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.SPACE_GRUNT, 29), "Space Grunt R29 diamond sword");
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.EYE_HUNTER, 10), "Eye Hunter keeps its bow");
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.WORM_ZOMBIE, 10), "Worm Zombie: no round weapon override");
        // 2026-12-20 xAlign authoritative per-round anchors (piecewise linear
        // between anchors; before the first anchor a linear ramp from the
        // kind's round-1 default; after the last anchor held).
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.EYE_HUNTER, 51), "R51 Eye Hunter HP 100");
        eq(130.0, ZombieRoundStats.maxHealth(ZombieKind.EYE_HUNTER, 79), "R79 Eye Hunter HP 130");
        eq(115.0, ZombieRoundStats.maxHealth(ZombieKind.EYE_HUNTER, 65), "R65 Eye Hunter HP 115 (linear 100->130)");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 42), "R42 Pig Zombie HP 30");
        // 2026-12-21 21:3x user CSV (movement speed final.csv): Worm Zombie /
        // Baby Worm HP is a STEP table (value applies from the Effective_Round
        // onward until the next row): 17/28/35/100/100/110/130 and
        // 8/15/18/25/30/35/50 at R5/28/38/64/74/84/94. R74 Worm stays 100
        // (no linear 105).
        eq(17.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 5), "R5 Worm Zombie HP 17 (CSV)");
        eq(17.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 23), "R23 Worm Zombie holds HP 17");
        eq(28.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 28), "R28 Worm Zombie HP 28 (CSV)");
        eq(35.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 38), "R38 Worm Zombie HP 35 (CSV)");
        eq(35.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 42), "R42 Worm Zombie holds HP 35");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 64), "R64 Worm Zombie HP 100");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 74), "R74 Worm Zombie holds HP 100 (step, not 105)");
        eq(110.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 84), "R84 Worm Zombie HP 110");
        eq(130.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 94), "R94 Worm Zombie HP 130");
        eq(8.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 5), "R5 Baby Worm HP 8 (CSV)");
        eq(15.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 28), "R28 Baby Worm HP 15 (CSV)");
        eq(18.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 38), "R38 Baby Worm HP 18 (CSV)");
        eq(25.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 64), "R64 Earthworm HP 25");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 74), "R74 Baby Worm HP 30 (CSV)");
        eq(35.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 84), "R84 Earthworm HP 35");
        eq(50.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 94), "R94 Earthworm HP 50");
        // Strength Power (AA-specific attack-scaling level, CSV 2026-12-21 21:3x):
        // Worm 0/15/25/100/130/150/200; Baby 0/0/30/100/120/140/160 (step).
        eq(0.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 5), "R5 Worm Strength Power 0");
        eq(15.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 28), "R28 Worm Strength Power 15");
        eq(25.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 38), "R38 Worm Strength Power 25");
        eq(100.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 64), "R64 Worm Strength Power 100");
        eq(130.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 74), "R74 Worm Strength Power 130");
        eq(150.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 84), "R84 Worm Strength Power 150");
        eq(200.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 94), "R94 Worm Strength Power 200");
        eq(0.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 5), "R5 Baby Worm Strength Power 0");
        eq(0.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 28), "R28 Baby Worm Strength Power 0");
        eq(30.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 38), "R38 Baby Worm Strength Power 30");
        eq(100.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 64), "R64 Baby Worm Strength Power 100");
        eq(120.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 74), "R74 Baby Worm Strength Power 120");
        eq(140.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 84), "R84 Baby Worm Strength Power 140");
        eq(160.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 94), "R94 Baby Worm Strength Power 160");
        eq(0.0, ZombieRoundStats.wormStrengthPower(ZombieKind.SENTINEL, 94), "non-worm Strength Power accessor = 0");
        eq(50.0, ZombieRoundStats.maxHealth(ZombieKind.SPACE_BLASTER, 49), "R49 Space Blaster HP 50");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.SPACE_BLASTER, 55), "R55 Space Blaster HP 100");
        eq(40.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_ZOMBIE, 49), "R49 Rainbow Zombie HP 40");
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.BLOB, 47), "R47 Slime Blob HP 150");
        eq(40.0, ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 45), "R45 Sentinel HP 40");
        eq(80.0, ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 65), "R65 Sentinel HP 80");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 75), "R75 Sentinel HP 100");
        eq(110.0, ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 85), "R85 Sentinel HP 110");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 95), "R95 Sentinel HP 120");
        eq(75.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 45), "R45 Clown HP 75");
        eq(105.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 69), "R69 Clown HP 105");
        eq(110.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 82), "R82 Clown HP 110");
        eq(115.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 92), "R92 Clown HP 115");
        eq(170.0, ZombieRoundStats.maxHealth(ZombieKind.GHAST, 40), "R40 Ghast HP 170");
        eq(210.0, ZombieRoundStats.maxHealth(ZombieKind.GHAST, 45), "R45 Ghast HP 210");
        eq(40.0, ZombieRoundStats.maxHealth(ZombieKind.CHAGLUGLU, 40), "R40 Chagluglu HP 40");
        eq(50.0, ZombieRoundStats.maxHealth(ZombieKind.CHAGLUGLU, 49), "R49 Chagluglu HP 50");
        // Task-21 authoritative HP sequences (new user data supersedes the old
        // partial R46 250 / R54 300 / R68 400 anchors).
        eq(40.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 13), "R13 Clown HP 40");
        eq(45.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 20), "R20 Clown HP 45");
        eq(55.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 29), "R29 Clown HP 55");
        eq(20.0, ZombieRoundStats.maxHealth(ZombieKind.CHAGLUGLU, 19), "R19 Chagluglu HP 20");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.CHAGLUGLU, 27), "R27 Chagluglu HP 30");
        // 2026-12-21 18:30 user-authoritative Iron Golem per-round / per-wave
        // table (carry-forward, no interpolation): the 2-arg maxHealth is
        // Wave 1, so R31 = R20 W2 row (150) and R41 = R41 W1 (150).
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 31),
                "R31 W1 Iron Golem HP 150 (carries R20 W2 row)");
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 41), "R41 W1 Iron Golem HP 150");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 46), "R46 W1 Iron Golem HP 250");
        eq(300.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 54), "R54 W1 Iron Golem HP 300");
        eq(400.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 68), "R68 W1 Iron Golem HP 400");
        eq(400.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 78), "R78 W1 Iron Golem HP 400");
        // Wave-aware 4-arg maxHealth: R41 W1 150 vs W2/W3 200; R47/R52 W3 200
        // vs W1/W2 250; R31 W2 175 carried to W3 / R32; R68 400.
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 41, 0, 10),
                "R41 W1 golem HP 150 (4-arg)");
        eq(200.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 41, 1, 21),
                "R41 W2 golem HP 200 (4-arg)");
        eq(200.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 41, 2, 32),
                "R41 W3 golem HP 200 (carries W2 row)");
        eq(200.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 47, 2, 30),
                "R47 W3 golem HP 200");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 47, 0, 10),
                "R47 W1 golem HP 250 (carries R46 row)");
        eq(200.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 52, 2, 34),
                "R52 W3 golem HP 200");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 52, 0, 10),
                "R52 W1 golem HP 250 (carries R48 row)");
        eq(175.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 31, 1, 22),
                "R31 W2 golem HP 175");
        eq(175.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 32, 1, 21),
                "R32 W2 golem HP 175 (carries R31 W2 row)");
        eq(400.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 68, 1, 14),
                "R68 W2 golem HP 400");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.MAGMA_BLOB, 47), "R47 Magma Blob HP 250");
        eq(260.0, ZombieRoundStats.maxHealth(ZombieKind.MAGMA_BLOB, 81), "R81 Magma Blob HP 260");
        eq(270.0, ZombieRoundStats.maxHealth(ZombieKind.MAGMA_BLOB, 91), "R91 Magma Blob HP 270");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 40), "R40 The Old One HP 250");
        eq(650.0, ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 64), "R64 The Old One HP 650");
        eq(900.0, ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 102), "R102 (paper) The Old One HP 900");
        eq(90.0, ZombieRoundStats.maxHealth(ZombieKind.CHARGED_CREEPER, 48), "R48 Charged Creeper HP 90");
        eq(110.0, ZombieRoundStats.maxHealth(ZombieKind.CHARGED_CREEPER, 83), "R83 Charged Creeper HP 110");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.CHARGED_CREEPER, 93), "R93 Charged Creeper HP 120");
        eq(200.0, ZombieRoundStats.maxHealth(ZombieKind.ZOMBIE_WOLF, 61), "R61 Zombie Wolf HP 200");
        eq(230.0, ZombieRoundStats.maxHealth(ZombieKind.ZOMBIE_WOLF, 71), "R71 Zombie Wolf HP 230");
        eq(240.0, ZombieRoundStats.maxHealth(ZombieKind.ZOMBIE_WOLF, 81), "R81 Zombie Wolf HP 240");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.ZOMBIE_WOLF, 91), "R91 Zombie Wolf HP 250");
        eq(80.0, ZombieRoundStats.maxHealth(ZombieKind.BLAZE, 64), "R64 Blaze HP 80");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 65), "R65 Molten Zombie HP 120");
        eq(140.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 75), "R75 Molten Zombie HP 140");
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 85), "R85 Molten Zombie HP 150");
        eq(160.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 95), "R95 Molten Zombie HP 160");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.FIRE_LORD, 65), "R65 Fire Lord HP 120");
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.FIRE_LORD, 85), "R85 Fire Lord HP 150");
        eq(160.0, ZombieRoundStats.maxHealth(ZombieKind.FIRE_LORD, 95), "R95 Fire Lord HP 160");
        eq(50.0, ZombieRoundStats.maxHealth(ZombieKind.DA_BOMB, 66), "R66 Da Bomb HP 50");
        eq(75.0, ZombieRoundStats.maxHealth(ZombieKind.DA_BOMB, 86), "R86 Da Bomb HP 75");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.DA_BOMB, 96), "R96 Da Bomb HP 100");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.GUARDIAN_ZOMBIE, 89), "R89 Guardian Zombie HP 100");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.GUARDIAN_ZOMBIE, 99), "R99 Guardian Zombie HP 120");
        eq(900.0, ZombieRoundStats.maxHealth(ZombieKind.MEGA_BLOB, 56), "Mega Blob 900 HP (R56 strengthened)");
        eq(500.0, ZombieRoundStats.maxHealth(ZombieKind.WORLD_ENDER, 101), "R101 World Ender HP 500");
        // Space Grunt is not in the xAlign table -> constant kind value.
        eq(25.0, ZombieRoundStats.maxHealth(ZombieKind.SPACE_GRUNT, 5), "Space Grunt keeps constant 25 HP");
        eq(25.0, ZombieRoundStats.maxHealth(ZombieKind.SPACE_GRUNT, 36), "Space Grunt R36 still 25 HP");
        // R31-R60 additions now use the xAlign anchors above.
        eq(900.0, ZombieRoundStats.maxHealth(ZombieKind.MEGA_MAGMA, 57), "Mega Magma constant 900 HP (stage 1)");
        check(Math.abs(ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 59) - 566.6666666666666) < 1e-9,
                "The Old One R59 linear 250(R40)->650(R64)");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.MINI_SPACE_BLASTER, 60),
                "Mini Space Blaster 250 HP (xAlign R60 anchor, held)");
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.THE_OLD_ONE, 59),
                "The Old One keeps its appearance diamond sword");

        // ---- 2026-12-20 15:2x authoritative Giant spec ----
        // Base health per round: R15/R20 gold 105; R22/R24 iron 130; diamond
        // R30 170 / R36 210 / R38 260 / R42 400 / R47 420; rainbow R54 650,
        // R65–80 700, R85–90 750, R95 700, R100 750.
        eq(105.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT, 15), "R15 gold Giant HP 105");
        eq(105.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT, 20), "R20 gold Giant HP 105");
        eq(130.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_IRON, 22), "R22 iron Giant HP 130");
        eq(130.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_IRON, 24), "R24 iron Giant HP 130");
        eq(170.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 30), "R30 diamond Giant HP 170");
        eq(210.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 36), "R36 diamond Giant HP 210");
        eq(260.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 38), "R38 diamond Giant HP 260");
        eq(400.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 42), "R42 diamond Giant HP 400");
        eq(420.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 47), "R47 diamond Giant HP 420");
        // Unlisted diamond rounds step at the nearest lower anchor.
        eq(170.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 33), "R33 diamond Giant default 170 (R30–35)");
        eq(210.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 37), "R37 diamond Giant 210 (R36 anchor)");
        eq(260.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 40), "R40 diamond Giant 260 (R38 anchor)");
        eq(400.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 45), "R45 diamond Giant 400 (R42 anchor)");
        eq(420.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 53), "R53 diamond Giant 420 (R47 anchor)");
        eq(650.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 54), "R54 rainbow Giant HP 650");
        eq(650.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 55), "R55 rainbow Giant default 650");
        eq(650.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 58), "R58 rainbow Giant default 650");
        eq(700.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 65), "R65 rainbow Giant HP 700");
        eq(700.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 70), "R70 rainbow Giant HP 700");
        eq(700.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 75), "R75 rainbow Giant HP 700");
        eq(700.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 80), "R80 rainbow Giant HP 700");
        eq(750.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 85), "R85 rainbow Giant HP 750");
        eq(750.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 90), "R90 rainbow Giant HP 750");
        eq(700.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 95), "R95 rainbow Giant HP 700");
        eq(750.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 100), "R100 rainbow Giant HP 750");
        // Defence points: gold 9 / iron 15 / diamond 20 / rainbow leather 7 ->
        // flat 1.8 reduction 36% / 60% / 80% / 28%; non-Giants return -1.
        eq(9.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT), "gold Giant defence 9");
        eq(15.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT_IRON), "iron Giant defence 15");
        eq(20.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT_DIAMOND), "diamond Giant defence 20");
        eq(7.0, ZombieRoundStats.defensePoints(ZombieKind.RAINBOW_GIANT), "rainbow Giant defence 7");
        eq(-1.0, ZombieRoundStats.defensePoints(ZombieKind.ALIEN), "non-Giant: no defence table");
        eq(-1.0, ZombieRoundStats.defensePoints(ZombieKind.WORLD_ENDER), "World Ender keeps the ARMOR=20 attribute path");
        eq(-1.0, ZombieRoundStats.defensePoints(ZombieKind.MEGA_MAGMA), "Mega Magma keeps the custom 90-armor path");
        check(Math.abs(DamageReductionRules.armorReductionFactor(9.0, 6.0, 0.0) - 0.36) < 1e-9, "9 defence -> 36%");
        check(Math.abs(DamageReductionRules.armorReductionFactor(15.0, 6.0, 0.0) - 0.60) < 1e-9, "15 defence -> 60%");
        check(Math.abs(DamageReductionRules.armorReductionFactor(20.0, 6.0, 0.0) - 0.80) < 1e-9, "20 defence -> 80%");
        check(Math.abs(DamageReductionRules.armorReductionFactor(7.0, 6.0, 0.0) - 0.28) < 1e-9, "7 defence -> 28%");
        check(ZombieRoundStats.isGiantKind(ZombieKind.GIANT) && ZombieRoundStats.isGiantKind(ZombieKind.GIANT_IRON)
                && ZombieRoundStats.isGiantKind(ZombieKind.GIANT_DIAMOND)
                && ZombieRoundStats.isGiantKind(ZombieKind.RAINBOW_GIANT)
                && !ZombieRoundStats.isGiantKind(ZombieKind.GHAST), "isGiantKind = the four Giant kinds only");
        // Weapons: ordinary Giants are empty-handed; Rainbow Giant golden sword
        // by default, diamond for R85 wave index 5 / 30 s, R95 wave indices 4–5
        // (26 s / 30 s) and all R90 / R100.
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.GIANT, 15), "gold Giant empty-handed");
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.GIANT_IRON, 22), "iron Giant empty-handed");
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.GIANT_DIAMOND, 30), "diamond Giant empty-handed");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 54), "R54 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 55, 0, 10), "R55 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 58, 3, 37), "R58 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 65, 3, 22), "R65 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 75, 4, 26), "R75 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 80, 5, 30), "R80 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 85, 3, 22), "R85 first rainbow Giant (22 s) golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 85, 4, 26), "R85 second rainbow Giant (26 s) golden sword");
        eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 85, 5, 30), "R85 last rainbow Giant (30 s) diamond sword");
        for (final int w : new int[] {3, 4, 5}) {
            eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 90, w, 22 + (w - 3) * 4),
                    "R90 rainbow Giant wave " + w + " diamond sword");
            eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 100, w, 22 + (w - 3) * 4),
                    "R100 rainbow Giant wave " + w + " diamond sword");
        }
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 95, 3, 22), "R95 first rainbow Giant (22 s) golden sword");
        eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 95, 4, 26), "R95 second rainbow Giant (26 s) diamond sword");
        eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 95, 5, 30), "R95 third rainbow Giant (30 s) diamond sword");
    }

    /**
     * 2026-12-20 task-51: xAlign per-round Speed table. Values are held until
     * the next step and never interpolated. Rows with endpoint-only handoff
     * data use documented [remake] transition rounds; unanchored kinds keep
     * their ZombieKind base speed. Also pins the stationary-kind set used by
     * {@code ZombieManager} for Ghast / Blaze / Mega Blob / World Ender.
     */
    private static void testMovementSpeedRules() {
        // Alien: exact R1 / R50 anchors; staircase, not linear interpolation.
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 0),
                "Alien R0 clamps to R1 speed 0.25");
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 1), "Alien R1 speed 0.25");
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 25),
                "Alien R25 still 0.25 (held, NOT interpolated toward 0.38)");
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 49),
                "Alien R49 still 0.25 (before R50 step)");
        eq(0.38, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 50), "Alien R50 steps to 0.38");
        eq(0.38, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 51), "Alien R51 holds 0.38");
        eq(0.38, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 105), "Alien R105 holds 0.38");
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 1, 0, 10),
                "Alien R1 wave context leaves the round staircase at 0.25");
        eq(0.38, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 50, 0, 10),
                "Alien R50 wave context leaves the round staircase at 0.38");

        // Eye Hunter: endpoints 0.33 -> 0.37; step round 50 is [remake].
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 1), "Eye Hunter R1 0.33");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 25), "Eye Hunter R25 holds 0.33");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 49), "Eye Hunter R49 holds 0.33");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 50),
                "Eye Hunter R50 steps to 0.37 [remake step]");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 79), "Eye Hunter R79 0.37");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 105), "Eye Hunter R105 holds 0.37");

        // Pig Zombie: R16 waves alternate 0.32 / 0.33 (even waveIndex -> 0.32).
        for (int wave = 0; wave < 6; wave++) {
            eq((wave & 1) == 0 ? 0.32 : 0.33,
                    ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, wave, -1),
                    "Pig Zombie R16 waveIndex " + wave + " alternates 0.32/0.33");
        }
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16),
                "Pig Zombie R16 without wave context defaults to wave 0 0.32");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 10),
                "Pig R16 waveAt 10s -> 0.32");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 16),
                "Pig R16 waveAt 16s -> 0.33");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 22),
                "Pig R16 waveAt 22s -> 0.32");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 27),
                "Pig R16 waveAt 27s -> 0.33");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 33),
                "Pig R16 waveAt 33s -> 0.32");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 38),
                "Pig R16 waveAt 38s -> 0.33");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 15),
                "Pig Zombie R15 holds R11 CSV speed 0.32");

        // 2026-12-23 user CSV (alien_arcadium_pig_zombie_speeds.csv): Pig Zombie
        // speed is a step table, not the old flat kind base.
        eq(0.31, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 2), "Pig R2 speed 0.31 (CSV)");
        eq(0.31, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 6), "Pig R6 holds 0.31 (CSV step)");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 7), "Pig R7 speed 0.33 (CSV)");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 10), "Pig R10 holds 0.33 (CSV step)");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 11), "Pig R11 speed 0.32 (CSV)");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 13), "Pig R13 holds 0.32 (CSV step)");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 17), "Pig R17 speed 0.32 (CSV)");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 19), "Pig R19 holds 0.32 (CSV step)");
        eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 20), "Pig R20 speed 0.35 (CSV)");
        eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 31), "Pig R31 holds 0.35 (CSV step)");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 32), "Pig R32 speed 0.36 (CSV)");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 34), "Pig R34 speed 0.36 (CSV)");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 38), "Pig R38 speed 0.36 (CSV)");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 42), "Pig R42 speed 0.36 (CSV)");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 105), "Pig R105 holds 0.36 (CSV)");

        // Pig health: CSV step table (18/20/30/20/30 at R2/7/34/38/42).
        eq(18.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 2), "Pig R2 HP 18 (CSV)");
        eq(18.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 6), "Pig R6 holds HP 18");
        eq(20.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 7), "Pig R7 HP 20 (CSV)");
        eq(20.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 33), "Pig R33 holds HP 20");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 34), "Pig R34 HP 30 (CSV)");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 37), "Pig R37 holds HP 30");
        eq(20.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 38), "Pig R38 HP 20 (CSV drop back)");
        eq(20.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 41), "Pig R41 holds HP 20");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 42), "Pig R42 HP 30 (CSV)");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 105), "Pig R105 holds HP 30");

        // Strength_Power is an AA-specific Strength level, not a potion buff:
        // stored as a data accessor; melee damage stays Attack Power 5.0.
        eq(0.0, ZombieRoundStats.pigZombieStrengthPower(ZombieKind.PIG_ZOMBIE, 2), "Pig R2 Strength 0");
        eq(0.0, ZombieRoundStats.pigZombieStrengthPower(ZombieKind.PIG_ZOMBIE, 7), "Pig R7 Strength 0");
        eq(2.0, ZombieRoundStats.pigZombieStrengthPower(ZombieKind.PIG_ZOMBIE, 11), "Pig R11 Strength 2");
        eq(0.0, ZombieRoundStats.pigZombieStrengthPower(ZombieKind.PIG_ZOMBIE, 16), "Pig R16 Strength 0");
        eq(2.0, ZombieRoundStats.pigZombieStrengthPower(ZombieKind.PIG_ZOMBIE, 17), "Pig R17 Strength 2");
        eq(7.0, ZombieRoundStats.pigZombieStrengthPower(ZombieKind.PIG_ZOMBIE, 20), "Pig R20 Strength 7");
        eq(9.0, ZombieRoundStats.pigZombieStrengthPower(ZombieKind.PIG_ZOMBIE, 32), "Pig R32 Strength 9");
        eq(15.0, ZombieRoundStats.pigZombieStrengthPower(ZombieKind.PIG_ZOMBIE, 34), "Pig R34 Strength 15");
        eq(9.0, ZombieRoundStats.pigZombieStrengthPower(ZombieKind.PIG_ZOMBIE, 38), "Pig R38 Strength 9");
        eq(15.0, ZombieRoundStats.pigZombieStrengthPower(ZombieKind.PIG_ZOMBIE, 42), "Pig R42 Strength 15");
        eq(0.0, ZombieRoundStats.pigZombieStrengthPower(ZombieKind.ALIEN, 42), "non-pig Strength accessor = 0");
        eq(5.0, ZombieRoundStats.effectiveAttackDamage(ZombieKind.PIG_ZOMBIE),
                "Pig melee stays Attack Power 5.0 (no vanilla Strength potion level applied)");
        eq(0.05, ZombieRoundStats.PIG_ZOMBIE_RIP_ENRAGE_BASE_SPEED_BONUS,
                "RIP half-health enrage base speed bonus +0.05");
        eq(0.05, ZombieRoundStats.PIG_ZOMBIE_VANILLA_ANGRY_SPEED_MODIFIER,
                "vanilla angry speed modifier is +0.05 (cancelled outside RIP half-health)");

        // 2026-12-22 user: Giants do NOT inherit the zombie movement-speed
        // staircase; all four use their own vanilla Giant base 0.5 at every
        // round (no 0.41 -> 0.46 R50 step).
        for (final ZombieKind giant : new ZombieKind[] {ZombieKind.GIANT, ZombieKind.GIANT_IRON,
                ZombieKind.GIANT_DIAMOND, ZombieKind.RAINBOW_GIANT}) {
            eq(0.5, ZombieRoundStats.movementSpeed(giant, 15), giant.id() + " R15 speed 0.5");
            eq(0.5, ZombieRoundStats.movementSpeed(giant, 49), giant.id() + " R49 speed 0.5");
            eq(0.5, ZombieRoundStats.movementSpeed(giant, 50), giant.id() + " R50 speed 0.5");
            eq(0.5, ZombieRoundStats.movementSpeed(giant, 100), giant.id() + " R100 speed 0.5");
        }

        // Constant speed anchors.
        eq(0.70, ZombieRoundStats.movementSpeed(ZombieKind.GHAST, 1), "Ghast constant 0.70");
        eq(0.70, ZombieRoundStats.movementSpeed(ZombieKind.GHAST, 45), "Ghast R45 still 0.70");
        eq(0.495, ZombieRoundStats.movementSpeed(ZombieKind.THE_OLD_ONE, 40), "The Old One R40 0.495");
        eq(0.495, ZombieRoundStats.movementSpeed(ZombieKind.THE_OLD_ONE, 102),
                "The Old One R102 (paper variant) still 0.495");
        eq(0.70, ZombieRoundStats.movementSpeed(ZombieKind.MEGA_BLOB, 25), "Mega Blob R25 0.70");
        eq(0.70, ZombieRoundStats.movementSpeed(ZombieKind.MEGA_BLOB, 56), "Mega Blob R56 0.70");
        eq(0.42, ZombieRoundStats.movementSpeed(ZombieKind.MEGA_MAGMA, 35), "Mega Magma R35 0.42");
        eq(0.42, ZombieRoundStats.movementSpeed(ZombieKind.MEGA_MAGMA, 57), "Mega Magma R57 0.42");
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.WORLD_ENDER, 101), "World Ender R101 0.25");
        // 2026-12-21 21:2x user exact speed table ("精确的移速表"):
        // Worm Zombie total attr 0.30 / 0.31 / 0.32 / 0.35 / 0.36
        // (R5-27, R28-37, R38-63, R64-73, R74+); Baby Worm (Earthworm) BASE
        // 0.28 (R5-37) / 0.29 (R38-73) / 0.30 (R74-93) / 0.31 (R94+) and with
        // the vanilla baby +50% modifier FINAL 0.42 / 0.435 / 0.45 / 0.465.
        // Step (hold previous), never interpolated; below first row clamps.
        eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 5),
                "Worm Zombie R5 total speed 0.30");
        eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 23),
                "Worm Zombie R23 holds 0.30");
        eq(0.31, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 28),
                "Worm Zombie R28 steps to 0.31");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 38),
                "Worm Zombie R38 steps to 0.32");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 42),
                "Worm Zombie R42 holds 0.32");
        eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 64),
                "Worm Zombie R64 steps to 0.35");
        eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 68),
                "Worm Zombie R68 holds 0.35");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 74),
                "Worm Zombie R74 steps to 0.36");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 98),
                "Worm Zombie R98 holds 0.36");
        eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 1),
                "Worm Zombie R1 clamps to the first table row 0.30");
        eq(0.28, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 1),
                "Baby Worm R1 clamps to the first table row (base 0.28)");
        eq(0.28, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 5),
                "Baby Worm R5 base speed 0.28");
        eq(0.28, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 32),
                "Baby Worm R32 holds base 0.28");
        eq(0.29, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 38),
                "Baby Worm R38 steps to base 0.29");
        eq(0.29, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 64),
                "Baby Worm R64 holds base 0.29 (CSV: final 0.435, not 0.45)");
        eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 74),
                "Baby Worm R74 steps to base 0.30");
        eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 88),
                "Baby Worm R88 holds base 0.30");
        eq(0.31, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 94),
                "Baby Worm R94 steps to base 0.31");
        eq(0.31, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 98),
                "Baby Worm R98 holds base 0.31");
        // Vanilla baby modifier (+50% ADD_MULTIPLIED_BASE, Paper config 0.5):
        // final attribute = base x 1.5 — assert the CSV Final_Movement_Speed.
        final int[] babyFinalRounds = {5, 28, 38, 64, 74, 84, 94, 98};
        final double[] babyFinalValues = {0.42, 0.42, 0.435, 0.435, 0.45, 0.45, 0.465, 0.465};
        for (int i = 0; i < babyFinalRounds.length; i++) {
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, babyFinalRounds[i]) * 1.5
                            - babyFinalValues[i]) < 1e-9,
                    "Baby Worm R" + babyFinalRounds[i] + " final speed = base x 1.5 = "
                            + babyFinalValues[i] + " (CSV Final_Movement_Speed)");
        }
        for (final int r : new int[] {5, 7, 12, 14, 15, 16, 19, 23}) {
            eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.30 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.42) < 1e-9,
                    "Baby Worm R" + r + " final = 0.42 (table)");
        }
        for (final int r : new int[] {28, 30, 32}) {
            eq(0.31, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.31 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.42) < 1e-9,
                    "Baby Worm R" + r + " final = 0.42 (table)");
        }
        for (final int r : new int[] {38, 40, 41, 42}) {
            eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.32 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.435) < 1e-9,
                    "Baby Worm R" + r + " final = 0.435 (table)");
        }
        for (final int r : new int[] {64, 68}) {
            eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.35 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.435) < 1e-9,
                    "Baby Worm R" + r + " final = 0.435 (CSV)");
        }
        for (final int r : new int[] {74, 78, 84, 88}) {
            eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.36 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.45) < 1e-9,
                    "Baby Worm R" + r + " final = 0.45 (CSV)");
        }
        for (final int r : new int[] {94, 98}) {
            eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.36 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.465) < 1e-9,
                    "Baby Worm R" + r + " final = 0.465 (table)");
        }

        // 2026-12-22 user: Da Bomb uses Earthworm's slower movement speed.
        // Both are baby Zombies, so their base attributes and the resulting
        // x1.5 final speed match exactly at every round.
        for (final int r : new int[] {66, 85, 86, 96}) {
            eq(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r),
                    ZombieRoundStats.movementSpeed(ZombieKind.DA_BOMB, r),
                    "Da Bomb R" + r + " base speed equals Earthworm");
        }

        // 2026-12-21 18:30 user-authoritative Iron Golem per-round / per-wave
        // speed table (carry-forward, no interpolation); Chagluglu
        // 0.37→0.38→0.39, Clown 0.35→0.36, Blaze uses vanilla 0.23.
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 31, 1, 22),
                "Iron Golem R31 W2 speed 0.36");
        eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 41, 0, 10),
                "Iron Golem R41 W1 speed 0.35");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 41, 1, 21),
                "Iron Golem R41 W2 speed 0.36 (step, no interpolation)");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 46),
                "Iron Golem R46 speed 0.36");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 54),
                "Iron Golem R54 speed 0.37");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 68),
                "Iron Golem R68 speed 0.37");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 45),
                "Iron Golem R45 speed 0.36 (carries R41 W2 row)");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 47, 2, 30),
                "Iron Golem R47 W3 speed 0.36");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 53),
                "Iron Golem R53 speed 0.36");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 55),
                "Iron Golem R55 speed 0.37 (carries R54 row)");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 70),
                "Iron Golem R70 speed 0.37");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.CHAGLUGLU, 19),
                "Chagluglu R19 speed 0.37");
        eq(0.38, ZombieRoundStats.movementSpeed(ZombieKind.CHAGLUGLU, 40),
                "Chagluglu R40 speed 0.38");
        eq(0.39, ZombieRoundStats.movementSpeed(ZombieKind.CHAGLUGLU, 49),
                "Chagluglu R49 speed 0.39");
        eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.CLOWN, 13),
                "Clown R13 speed 0.35");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.CLOWN, 45),
                "Clown R45 speed 0.36");
        eq(0.23, ZombieRoundStats.movementSpeed(ZombieKind.BLAZE, 64),
                "Blaze speed is the vanilla MOVEMENT_SPEED 0.23 (not 0.70)");

        // Every unanchored kind keeps its current ZombieKind base speed.
        final EnumSet<ZombieKind> tabulated = EnumSet.of(ZombieKind.ALIEN, ZombieKind.EYE_HUNTER,
                ZombieKind.PIG_ZOMBIE, ZombieKind.GHAST, ZombieKind.GIANT, ZombieKind.GIANT_IRON,
                ZombieKind.GIANT_DIAMOND, ZombieKind.RAINBOW_GIANT, ZombieKind.THE_OLD_ONE,
                ZombieKind.DA_BOMB, ZombieKind.MEGA_BLOB, ZombieKind.MEGA_MAGMA,
                ZombieKind.WORLD_ENDER, ZombieKind.IRON_GOLEM, ZombieKind.CHAGLUGLU,
                ZombieKind.CLOWN, ZombieKind.BLAZE, ZombieKind.WORM_ZOMBIE);
        for (final ZombieKind kind : ZombieKind.values()) {
            if (tabulated.contains(kind)) {
                continue;
            }
            // Earthworm is not a "keep base speed" kind: its live spawn speed is
            // the explicit per-round Baby Worm table (base 0.28 / 0.29 / 0.30 /
            // 0.31 + vanilla baby boost, asserted above), not
            // ZombieKind.EARTHWORM.movementSpeed() (the legacy 0.465 fallback).
            if (kind == ZombieKind.EARTHWORM) {
                continue;
            }
            eq(kind.movementSpeed(), ZombieRoundStats.movementSpeed(kind, 1),
                    kind.id() + " R1 keeps base speed [remake/pending]");
            eq(kind.movementSpeed(), ZombieRoundStats.movementSpeed(kind, 99, 1, 16),
                    kind.id() + " R99 keeps base speed [remake/pending]");
        }
        for (final ZombieKind kind : tabulated) {
            eq(kind.movementSpeed(), ZombieRoundStats.movementSpeed(kind, 105),
                    kind.id() + " enum default equals late speed anchor");
        }

        // Stationary classification: task-21 removed Blaze (vanilla AI/movement).
        final EnumSet<ZombieKind> stationary = EnumSet.of(ZombieKind.GHAST,
                ZombieKind.MEGA_BLOB, ZombieKind.WORLD_ENDER);
        for (final ZombieKind kind : ZombieKind.values()) {
            eq(stationary.contains(kind), ZombieRoundStats.isStationaryKind(kind),
                    kind.id() + " stationary classification");
        }
    }

    /**
     * Task-21 authoritative Strength tables and derived skill damage
     * (user 2026-12-21 11:05): Chagluglu / Clown Strength anchors, piecewise
     * linear interpolation + boundary clamping, ink/ball damage formulas,
     * Blaze fireball/ground fire numbers and Iron Golem melee/knockback.
     */
    private static void testTask21Rules() {
        // ---- Chagluglu Strength anchors and ink damage ----
        eq(50.0, StrengthRules.chaglugluStrength(19), "Chagluglu Strength R19 = 50");
        eq(80.0, StrengthRules.chaglugluStrength(27), "Chagluglu Strength R27 = 80");
        eq(110.0, StrengthRules.chaglugluStrength(40), "Chagluglu Strength R40 = 110");
        eq(150.0, StrengthRules.chaglugluStrength(49), "Chagluglu Strength R49 = 150");
        eq(65.0, StrengthRules.chaglugluStrength(23),
                "Chagluglu R23 Strength interpolates linearly (50->80 midpoint 65)");
        eq(50.0, StrengthRules.chaglugluStrength(1), "Chagluglu Strength clamps below R19");
        eq(150.0, StrengthRules.chaglugluStrength(105), "Chagluglu Strength clamps above R49");
        eq(3.0 * (1.0 + 50.0 / 35.0), StrengthRules.chaglugluInkDamage(19),
                "Chagluglu ink damage R19 = 3*(1+50/35) = 7.3");
        eq(3.0 * (1.0 + 80.0 / 35.0), StrengthRules.chaglugluInkDamage(27),
                "Chagluglu ink damage R27 = 9.9");
        eq(3.0 * (1.0 + 110.0 / 35.0), StrengthRules.chaglugluInkDamage(40),
                "Chagluglu ink damage R40 = 12.4");
        eq(3.0 * (1.0 + 150.0 / 35.0), StrengthRules.chaglugluInkDamage(49),
                "Chagluglu ink damage R49 = 15.9");
        check(Math.abs(StrengthRules.chaglugluInkDamage(19) - 7.3) < 0.05
                        && Math.abs(StrengthRules.chaglugluInkDamage(49) - 15.9) < 0.05,
                "Chagluglu ink damage rounds to the documented 7.3 / 15.9 HP");
        eq(6_000L, SpecialMobRules.CHAGLUGLU_INK_INTERVAL_MILLIS, "Chagluglu ink CD 6.0 s");
        eq(8.0, SpecialMobRules.CHAGLUGLU_INK_RANGE, "Chagluglu ink range 8.0 blocks");
        check(SpecialMobRules.isInChaglugluInkRange(8.0)
                        && !SpecialMobRules.isInChaglugluInkRange(8.0001)
                        && !SpecialMobRules.isInChaglugluInkRange(-0.1),
                "Chagluglu ink range inclusive at 8.0 and rejects invalid/negative");
        eq(2.0, ZombieRoundStats.defensePoints(ZombieKind.CHAGLUGLU),
                "Chagluglu defence points 2.0");
        check(Math.abs(DamageReductionRules.armorReductionFactor(2.0, 6.0, 0.0) - 0.08) < 1e-9,
                "Chagluglu defence 2 -> 8% flat 1.8 reduction");

        // ---- Clown Strength anchors and juggling-ball damage ----
        eq(10.0, StrengthRules.clownStrength(13), "Clown Strength R13 = 10");
        eq(20.0, StrengthRules.clownStrength(20), "Clown Strength R20 = 20");
        eq(35.0, StrengthRules.clownStrength(29), "Clown Strength R29 = 35");
        eq(45.0, StrengthRules.clownStrength(45), "Clown Strength R45 = 45");
        eq(47.0, StrengthRules.clownStrength(53), "Clown Strength R53 = 47");
        eq(53.0, StrengthRules.clownStrength(69), "Clown Strength R69 = 53");
        eq(56.0, StrengthRules.clownStrength(82), "Clown Strength R82 = 56");
        eq(60.0, StrengthRules.clownStrength(92), "Clown Strength R92 = 60");
        eq(10.0, StrengthRules.clownStrength(1), "Clown Strength clamps below R13");
        eq(60.0, StrengthRules.clownStrength(105), "Clown Strength clamps above R92");
        eq(3.0, StrengthRules.clownBallMaxDamage(13), "Clown ball max damage R13 = 3.0 after nerf");
        eq(2.0 * (1.0 + 20.0 / 20.0), StrengthRules.clownBallMaxDamage(20),
                "Clown ball max damage R20 = 4.0 after nerf");
        eq(2.0 * (1.0 + 35.0 / 20.0), StrengthRules.clownBallMaxDamage(29),
                "Clown ball max damage R29 = 5.5 after nerf");
        eq(6.7, StrengthRules.clownBallMaxDamage(53), "Clown ball max damage R53 = 6.7 after nerf");
        eq(8.0, StrengthRules.clownBallMaxDamage(92), "Clown ball max damage R92 = 8.0 after nerf");
        eq(6.7, StrengthRules.clownBallDamage(0.0, 53),
                "Clown ball centre damage = max (6.7 at R53)");
        eq(6.7 * 0.5, StrengthRules.clownBallDamage(1.75, 53),
                "Clown ball linear falloff midpoint = 50% of max");
        eq(6.7 * 0.3, StrengthRules.clownBallDamage(3.5, 53),
                "Clown ball edge damage keeps the 30% floor");
        eq(0.0, StrengthRules.clownBallDamage(3.5001, 53),
                "Clown ball deals 0 just outside the 3.5 radius");
        eq(0.0, StrengthRules.clownBallDamage(-0.1, 53), "Clown ball 0 for negative distance");
        eq(0.0, StrengthRules.clownBallDamage(Double.NaN, 53), "Clown ball 0 for NaN distance");
        check(StrengthRules.clownBallDamage(2.0, 53) > StrengthRules.clownBallDamage(3.0, 53),
                "Clown ball damage decreases with distance");
        eq(3.5, StrengthRules.CLOWN_BALL_RADIUS, "Clown ball radius 3.5");
        eq(3_500L, SpecialMobRules.CLOWN_THROW_INTERVAL_MILLIS, "Clown throw CD 3.5 s");
        eq(500L, SpecialMobRules.CLOWN_THROW_WINDUP_MILLIS, "Clown throw wind-up 0.5 s");
        eq(14.0, SpecialMobRules.CLOWN_THROW_RANGE, "Clown throw range 14.0");
        eq(2.0, SpecialMobRules.CLOWN_THROW_MIN_DISTANCE, "Clown minimum throw distance 2.0");
        eq(20, SpecialMobRules.CLOWN_TNT_FUSE_TICKS,
                "Clown thrown TNT item explodes after 1 s (20 ticks)");
        check(SpecialMobRules.isInClownThrowRange(14.0)
                        && !SpecialMobRules.isInClownThrowRange(14.0001),
                "Clown throw range inclusive at 14.0");
        eq(8.0, ZombieRoundStats.defensePoints(ZombieKind.CLOWN),
                "Clown defence points 8.0");
        check(Math.abs(DamageReductionRules.armorReductionFactor(8.0, 6.0, 0.0) - 0.32) < 1e-9,
                "Clown defence 8 -> 32% flat 1.8 reduction");

        // ---- Blaze authoritative fireball / ground fire ----
        eq(250.0, StrengthRules.blazeStrength(), "Blaze fixed Strength 250");
        eq(18.0, StrengthRules.blazeFireballDamage(),
                "Blaze fireball direct hit = 6*(1+250/125) = 18.0");
        eq(18.0, FireballRules.blazeFireballDamage(), "FireballRules exposes the 18.0 direct hit");
        eq(3, FireballRules.BLAZE_VOLLEY_SIZE, "Blaze volley = 3 fireballs");
        eq(300L, FireballRules.BLAZE_SHOT_INTERVAL_MILLIS, "Blaze intra-volley 0.3 s");
        eq(6, FireballRules.BLAZE_SHOT_INTERVAL_TICKS, "Blaze intra-volley 6 ticks");
        eq(5_000L, FireballRules.BLAZE_VOLLEY_INTERVAL_MILLIS, "Blaze volley CD 5.0 s");
        eq(24.0, FireballRules.BLAZE_RANGE, "Blaze range 24.0");
        eq(12.0, FireballRules.BLAZE_SPREAD_DEGREES, "Blaze spread ±12°");
        check(FireballRules.isWithinBlazeSpread(12.0)
                        && FireballRules.isWithinBlazeSpread(-12.0)
                        && !FireballRules.isWithinBlazeSpread(12.0001)
                        && !FireballRules.isWithinBlazeSpread(Double.NaN),
                "Blaze spread helper accepts exactly the ±12° cone");
        eq(-12.0, FireballRules.blazeSpreadYawDegrees(0), "Blaze fan shot 0 = -12°");
        eq(0.0, FireballRules.blazeSpreadYawDegrees(1), "Blaze fan shot 1 = 0°");
        eq(12.0, FireballRules.blazeSpreadYawDegrees(2), "Blaze fan shot 2 = +12°");
        eq(4_000L, FireballRules.BLAZE_GROUND_FIRE_DURATION_MILLIS, "Blaze ground fire lasts 4.0 s");
        eq(500L, FireballRules.BLAZE_GROUND_FIRE_PULSE_MILLIS, "Ground fire pulses every 0.5 s");
        eq(1.0, FireballRules.BLAZE_GROUND_FIRE_DAMAGE, "Ground fire 1.0 HP per 0.5 s = 2.0 HP/s");
        check(FireballRules.isInBlazeGroundFire(1.0)
                        && !FireballRules.isInBlazeGroundFire(1.0001),
                "Ground fire damage footprint is the placed fire block radius");
        check(!ZombieRoundStats.isStationaryKind(ZombieKind.BLAZE),
                "Blaze is not a stationary kind (task-21 vanilla-like behaviour)");
        eq(0.23, ZombieKind.BLAZE.movementSpeed(), "Blaze kind speed 0.23 (vanilla)");

        // ---- Iron Golem authoritative per-round / per-wave Strength / melee /
        // knockback (user 2026-12-21 18:30: 18-row carry-forward table, no
        // interpolation, wave-aware). R41 W1 is 0 (melee 1.0), not the W2 120.
        eq(0.0, StrengthRules.ironGolemStrength(20, 1, 15), "Iron Golem R20 W2 Strength 0");
        eq(0.0, StrengthRules.ironGolemStrength(30, -1, -1),
                "Iron Golem R30 W1 Strength 0 (carries R20 W2 row)");
        eq(0.0, StrengthRules.ironGolemStrength(31, -1, -1),
                "Iron Golem R31 W1 Strength 0 (carries R20 W2 row)");
        eq(80.0, StrengthRules.ironGolemStrength(31, 1, 22), "Iron Golem Strength R31 W2 = 80");
        eq(0.0, StrengthRules.ironGolemStrength(41, 0, 10),
                "Iron Golem R41 W1 Strength 0 (melee 1.0)");
        eq(120.0, StrengthRules.ironGolemStrength(41, 1, 21),
                "Iron Golem Strength R41 W2 = 120");
        eq(120.0, StrengthRules.ironGolemStrength(41, 2, 32),
                "Iron Golem Strength R41 W3 = 120 (carries W2 row)");
        eq(150.0, StrengthRules.ironGolemStrength(46, -1, -1), "Iron Golem Strength R46 = 150");
        eq(150.0, StrengthRules.ironGolemStrength(47, 0, 10),
                "Iron Golem R47 W1 Strength 150 (carries R46 row)");
        eq(120.0, StrengthRules.ironGolemStrength(47, 2, 30), "Iron Golem R47 W3 Strength 120");
        eq(150.0, StrengthRules.ironGolemStrength(52, 0, 10),
                "Iron Golem R52 W1 Strength 150 (carries R48 row)");
        eq(120.0, StrengthRules.ironGolemStrength(52, 2, 34), "Iron Golem R52 W3 Strength 120");
        eq(150.0, StrengthRules.ironGolemStrength(53, -1, -1), "Iron Golem Strength R53 = 150");
        eq(200.0, StrengthRules.ironGolemStrength(54, -1, -1), "Iron Golem Strength R54 = 200");
        eq(200.0, StrengthRules.ironGolemStrength(55, -1, -1), "Iron Golem Strength R55 = 200");
        eq(44.0, StrengthRules.ironGolemStrength(68, -1, -1), "Iron Golem Strength R68 = 44");
        eq(44.0, StrengthRules.ironGolemStrength(70, -1, -1), "Iron Golem Strength R70 = 44");
        eq(144.0, StrengthRules.ironGolemStrength(78, -1, -1), "Iron Golem Strength R78 = 144");
        eq(144.0, StrengthRules.ironGolemStrength(100, -1, -1), "Iron Golem Strength R100 = 144");
        eq(0.0, StrengthRules.ironGolemStrength(1, -1, -1),
                "Iron Golem Strength below R20 W2 clamps to the first row (0)");
        eq(144.0, StrengthRules.ironGolemStrength(105, -1, -1),
                "Iron Golem Strength above R100 holds the last row (144)");
        eq(1.0, StrengthRules.ironGolemMeleeDamage(31, 1, 22),
                "Iron Golem melee R31 W2 = max(1.0, 80/100) = 1.0");
        eq(1.0, StrengthRules.ironGolemMeleeDamage(41, 0, 10),
                "Iron Golem melee R41 W1 = max(1.0, 0/100) = 1.0");
        eq(1.2, StrengthRules.ironGolemMeleeDamage(41, 1, 21),
                "Iron Golem melee R41 W2 = 1.2");
        eq(1.2, StrengthRules.ironGolemMeleeDamage(41, 2, 32),
                "Iron Golem melee R41 W3 = 1.2");
        eq(1.5, StrengthRules.ironGolemMeleeDamage(46, -1, -1), "Iron Golem melee R46 = 1.5");
        eq(1.5, StrengthRules.ironGolemMeleeDamage(47, 0, 10), "Iron Golem melee R47 W1 = 1.5");
        eq(1.2, StrengthRules.ironGolemMeleeDamage(47, 2, 30), "Iron Golem melee R47 W3 = 1.2");
        eq(1.5, StrengthRules.ironGolemMeleeDamage(52, 0, 10), "Iron Golem melee R52 W1 = 1.5");
        eq(1.2, StrengthRules.ironGolemMeleeDamage(52, 2, 34), "Iron Golem melee R52 W3 = 1.2");
        eq(1.5, StrengthRules.ironGolemMeleeDamage(53, -1, -1), "Iron Golem melee R53 = 1.5");
        eq(2.0, StrengthRules.ironGolemMeleeDamage(54, -1, -1), "Iron Golem melee R54 = 2.0");
        eq(2.0, StrengthRules.ironGolemMeleeDamage(55, -1, -1), "Iron Golem melee R55 = 2.0");
        eq(1.0, StrengthRules.ironGolemMeleeDamage(68, -1, -1),
                "Iron Golem melee R68 = max(1.0, 0.44) = 1.0");
        eq(1.0, StrengthRules.ironGolemMeleeDamage(70, -1, -1),
                "Iron Golem melee R70 = max(1.0, 0.44) = 1.0");
        eq(1.44, StrengthRules.ironGolemMeleeDamage(78, -1, -1), "Iron Golem melee R78 = 1.44");
        eq(1.44, StrengthRules.ironGolemMeleeDamage(100, -1, -1), "Iron Golem melee R100 = 1.44");
        eq(0.8, StrengthRules.IRON_GOLEM_KNOCKBACK_Y, "Iron Golem Vy 0.8 blocks/tick");
        eq(0.4, StrengthRules.IRON_GOLEM_KNOCKBACK_XZ, "Iron Golem Vxz 0.4 blocks/tick");
        eq(ZombieRoundStats.NO_GIANT_DEFENSE_TABLE,
                ZombieRoundStats.defensePoints(ZombieKind.IRON_GOLEM),
                "Iron Golem has no custom defence table (ATTACK/defence 0.0, no armour gear)");

        // ---- Charged Creeper: no chain reaction (task-21) ----
        eq(4.0, FireballRules.CREEPER_EXPLOSION_RADIUS, "Charged Creeper blast radius stays 4.0");
        eq(54.0, FireballRules.creeperExplosionDamage(0.0),
                "Charged Creeper centre damage is 18.0 x 3 = 54.0");
        eq(18.0, FireballRules.creeperExplosionDamage(4.0),
                "Charged Creeper edge damage is 6.0 x 3 = 18.0");
        check(UfoDropRules.isFixedSpawnKind(ZombieKind.BLAZE)
                        && UfoDropRules.isFixedSpawnKind(ZombieKind.GHAST)
                        && !UfoDropRules.isFixedSpawnKind(ZombieKind.ALIEN),
                "UFO fixed-spawn exclusion covers Ghast/Blaze/Mega kings/R101 boss only");
    }

    /**
     * 2026-12-21 18:30 user-authoritative Iron Golem per-round / per-wave table:
     * 18 rows (Round, Wave, HP, Speed, Strength) with carry-forward lookup and
     * no interpolation. Wave context: 0-based waveIndex wins; when it is -1,
     * waveAtSeconds maps through the round's aa.yml wave offsets; neither means
     * Wave 1. Each row is asserted through StrengthRules (row number, HP,
     * speed, Strength, melee) and the wave-aware ZombieRoundStats.maxHealth /
     * movementSpeed overloads.
     */
    private static void testIronGolemAuthoritativeTable() {
        // Row order = authoritative table order: (round, wave, HP, speed, Strength).
        final int[][] roundsWaves = {
                {20, 2}, {31, 2}, {41, 1}, {41, 2}, {46, 1}, {47, 3}, {48, 1}, {52, 3},
                {53, 1}, {54, 1}, {68, 1}, {70, 1}, {78, 1}, {80, 1}, {88, 1}, {90, 1},
                {98, 1}, {100, 1}
        };
        final double[][] stats = {
                {150.0, 0.35, 0.0}, {175.0, 0.36, 80.0}, {150.0, 0.35, 0.0}, {200.0, 0.36, 120.0},
                {250.0, 0.36, 150.0}, {200.0, 0.36, 120.0}, {250.0, 0.36, 150.0}, {200.0, 0.36, 120.0},
                {250.0, 0.36, 150.0}, {300.0, 0.37, 200.0}, {400.0, 0.37, 44.0}, {400.0, 0.37, 44.0},
                {400.0, 0.37, 144.0}, {400.0, 0.37, 144.0}, {400.0, 0.37, 144.0}, {400.0, 0.37, 144.0},
                {400.0, 0.37, 144.0}, {400.0, 0.37, 144.0}
        };
        eq(18, roundsWaves.length, "Iron Golem authoritative table has 18 rows");
        eq(roundsWaves.length, stats.length, "Iron Golem table columns align");
        for (int i = 0; i < roundsWaves.length; i++) {
            final int round = roundsWaves[i][0];
            // 1+ rows are stored as Wave 1 → waveIndex 0.
            final int waveIndex = roundsWaves[i][1] - 1;
            final String label = "Iron Golem row " + (i + 1) + " (R" + round + " W"
                    + roundsWaves[i][1] + ")";
            golemRow(label, round, waveIndex, -1, i + 1,
                    stats[i][0], stats[i][1], stats[i][2]);
        }

        // Carry-forward between rows: unlisted rounds / waves hold the previous
        // row's values (no interpolation). Fields: round, waveIndex, waveAtSeconds,
        // expected row #, HP, speed, Strength.
        final double[][] carry = {
                {32, 1, 21, 2, 175.0, 0.36, 80.0},    // R32 W2 → R31 W2
                {34, 2, -1, 2, 175.0, 0.36, 80.0},    // R34 W3 → R31 W2
                {42, 0, -1, 4, 200.0, 0.36, 120.0},   // R42 W1 → R41 W2
                {45, 1, -1, 4, 200.0, 0.36, 120.0},   // R45 W2 → R41 W2
                {47, 0, 10, 5, 250.0, 0.36, 150.0},   // R47 W1 → R46
                {47, 1, 20, 5, 250.0, 0.36, 150.0},   // R47 W2 → R46
                {55, 0, -1, 10, 300.0, 0.37, 200.0},  // R55 W1 → R54
                {56, 2, -1, 10, 300.0, 0.37, 200.0},  // R56 W3 → R54
                {58, 2, -1, 10, 300.0, 0.37, 200.0},  // R58 W3 → R54
                {70, 1, -1, 12, 400.0, 0.37, 44.0},   // R70 W2 → R70 (own row, same values as R68)
                {88, 1, -1, 15, 400.0, 0.37, 144.0},  // R88 W2 → R88 (own row)
                {98, 4, -1, 17, 400.0, 0.37, 144.0},  // R98 W5 → R98 (own row)
                {1, -1, -1, 1, 150.0, 0.35, 0.0},     // below first row → row 1
                {105, -1, -1, 18, 400.0, 0.37, 144.0} // above last row → row 18
        };
        for (final double[] c : carry) {
            golemRow("Iron Golem carry-forward R" + (int) c[0] + " w" + (int) c[1]
                            + " @" + (int) c[2] + "s",
                    (int) c[0], (int) c[1], (int) c[2], (int) c[3],
                    c[4], c[5], c[6]);
        }

        // waveAtSeconds fallback (waveIndex < 0) using each round's aa.yml wave
        // offsets: R20 10/15/21/26/31/36, R31 22/34, R41 10/21/32, R47 10/20/30,
        // R52 10/22/34.
        golemRow("R41 fallback @10s", 41, -1, 10, 3, 150.0, 0.35, 0.0);
        golemRow("R41 fallback @21s", 41, -1, 21, 4, 200.0, 0.36, 120.0);
        golemRow("R41 fallback @32s", 41, -1, 32, 4, 200.0, 0.36, 120.0);
        golemRow("R47 fallback @30s", 47, -1, 30, 6, 200.0, 0.36, 120.0);
        golemRow("R52 fallback @34s", 52, -1, 34, 8, 200.0, 0.36, 120.0);
        golemRow("R31 fallback @34s", 31, -1, 34, 2, 175.0, 0.36, 80.0);
        golemRow("R20 fallback @15s", 20, -1, 15, 1, 150.0, 0.35, 0.0);
        golemRow("R20 fallback @36s", 20, -1, 36, 1, 150.0, 0.35, 0.0);
        // A real waveIndex wins over waveAtSeconds.
        golemRow("R41 waveIndex 0 wins over @32s", 41, 0, 32, 3, 150.0, 0.35, 0.0);
        // No wave context at all → Wave 1.
        golemRow("R41 no wave context → Wave 1", 41, -1, -1, 3, 150.0, 0.35, 0.0);
        golemRow("R31 no wave context → Wave 1", 31, -1, -1, 1, 150.0, 0.35, 0.0);
        golemRow("R47 no wave context → Wave 1", 47, -1, -1, 5, 250.0, 0.36, 150.0);
        golemRow("R52 no wave context → Wave 1", 52, -1, -1, 7, 250.0, 0.36, 150.0);

        // The 2-arg StrengthRules / ZombieRoundStats helpers are Wave 1.
        for (final int round : new int[] {20, 31, 41, 46, 47, 48, 52, 53, 54, 68, 70, 78, 100}) {
            eq(StrengthRules.ironGolemHealth(round, -1, -1), StrengthRules.ironGolemHealth(round),
                    "ironGolemHealth(" + round + ") == Wave 1");
            eq(StrengthRules.ironGolemSpeed(round, -1, -1), StrengthRules.ironGolemSpeed(round),
                    "ironGolemSpeed(" + round + ") == Wave 1");
            eq(StrengthRules.ironGolemHealth(round, -1, -1),
                    ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, round),
                    "ZombieRoundStats.maxHealth(2-arg) R" + round + " == Wave 1");
        }

        // Other kinds ignore the wave parameters: 4-arg == 2-arg.
        for (final ZombieKind kind : new ZombieKind[] {ZombieKind.ALIEN, ZombieKind.PIG_ZOMBIE,
                ZombieKind.CLOWN, ZombieKind.CHAGLUGLU, ZombieKind.BLAZE, ZombieKind.GIANT,
                ZombieKind.THE_OLD_ONE}) {
            eq(ZombieRoundStats.maxHealth(kind, 45), ZombieRoundStats.maxHealth(kind, 45, 2, 30),
                    kind.id() + " maxHealth ignores wave context");
            eq(ZombieRoundStats.movementSpeed(kind, 45),
                    ZombieRoundStats.movementSpeed(kind, 45, 2, 30),
                    kind.id() + " movementSpeed ignores wave context (R45)");
        }
    }

    /**
     * Asserts one Iron Golem (round, wave context) lookup against the expected
     * authoritative row: row number, HP, speed, Strength, melee damage and the
     * wave-aware ZombieRoundStats.maxHealth / movementSpeed results.
     */
    private static void golemRow(final String label, final int round, final int waveIndex,
                                 final int waveAtSeconds, final int row, final double hp,
                                 final double speed, final double strength) {
        eq(row, StrengthRules.ironGolemRow(round, waveIndex, waveAtSeconds),
                label + ": effective row #" + row);
        eq(hp, StrengthRules.ironGolemHealth(round, waveIndex, waveAtSeconds), label + ": HP " + hp);
        eq(speed, StrengthRules.ironGolemSpeed(round, waveIndex, waveAtSeconds),
                label + ": speed " + speed);
        eq(strength, StrengthRules.ironGolemStrength(round, waveIndex, waveAtSeconds),
                label + ": Strength " + strength);
        eq(Math.max(1.0, strength / 100.0),
                StrengthRules.ironGolemMeleeDamage(round, waveIndex, waveAtSeconds),
                label + ": melee max(1.0, Strength/100)");
        eq(hp, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, round, waveIndex, waveAtSeconds),
                label + ": ZombieRoundStats.maxHealth (4-arg)");
        eq(speed, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, round, waveIndex,
                        waveAtSeconds),
                label + ": ZombieRoundStats.movementSpeed");
    }

    /**
     * 2026-12-20 task-36: Pig Zombie + ordinary Magma Blob fire immunity
     * classification; ordinary Magma Blob defense 3–30 mapped through the flat
     * 1.8 armor rule; Molten Zombie existing attack/HP anchors confirmed.
     * Mega Magma's defense table belongs to task-40 and is deliberately not
     * reimplemented here.
     */
    private static void testTask36Rules() {
        check(ZombieRoundStats.isFireImmune(ZombieKind.PIG_ZOMBIE),
                "Pig Zombie is permanently fire-immune");
        check(ZombieRoundStats.isFireImmune(ZombieKind.MAGMA_BLOB),
                "ordinary Magma Blob kind is fire-immune (covers fixed Magma Cube and chain children sharing this kind)");
        check(!ZombieRoundStats.isFireImmune(ZombieKind.ALIEN), "Alien is not fire-immune");
        check(!ZombieRoundStats.isFireImmune(ZombieKind.BLOB), "Slime Blob is not fire-immune");
        check(!ZombieRoundStats.isFireImmune(ZombieKind.MEGA_BLOB), "Mega Blob is not fire-immune");
        check(!ZombieRoundStats.isFireImmune(ZombieKind.MEGA_MAGMA),
                "MEGA_MAGMA king is outside task-36's ordinary Magma scope");
        check(!ZombieRoundStats.isFireImmune(null), "null kind is not fire-immune");
        for (final ZombieKind kind : ZombieKind.values()) {
            eq(kind == ZombieKind.PIG_ZOMBIE || kind == ZombieKind.MAGMA_BLOB,
                    ZombieRoundStats.isFireImmune(kind),
                    kind.id() + " fire-immunity classification");
        }

        // Ordinary Magma Blob defense 3–30 per growth Size (task-37 apply /
        // task-36 authority): Slime stays 0; Magma = 3 + 3×Size.
        for (final ZombieKind kind : new ZombieKind[] {ZombieKind.BLOB, ZombieKind.MAGMA_BLOB}) {
            final int cap = CubeSplitRules.maxGrowthSize(kind);
            double prevDefense = -1.0;
            double prevFactor = -1.0;
            for (int size = 0; size <= cap; size++) {
                final double defense = CubeSplitRules.growthDefensePoints(kind, size);
                final double factor = DamageReductionRules.armorReductionFactor(defense, 6.0, 0.0);
                if (kind == ZombieKind.BLOB) {
                    eq(0.0, defense, "Slime Size " + size + " defense 0");
                    eq(0.0, factor, "Slime Size " + size + " takes no flat armor reduction");
                } else {
                    eq(3.0 + 3.0 * size, defense, "Magma Size " + size + " defense = 3 + 3×Size");
                    check(defense > prevDefense, "Magma Size " + size + " defense rises");
                    check(factor >= prevFactor, "Magma Size " + size + " armor factor non-decreasing");
                }
                prevDefense = defense;
                prevFactor = factor;
            }
        }
        check(Math.abs(DamageReductionRules.armorReductionFactor(
                CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 0), 6.0, 0.0) - 0.12) < 1e-9,
                "ordinary Magma Size 0 defense 3 -> 12% flat reduction");
        check(Math.abs(DamageReductionRules.armorReductionFactor(
                CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 5), 6.0, 0.0) - 0.72) < 1e-9,
                "ordinary Magma Size 5 defense 18 -> 72% flat reduction");
        check(Math.abs(DamageReductionRules.armorReductionFactor(
                CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 6), 6.0, 0.0) - 0.80) < 1e-9,
                "ordinary Magma Size 6 defense 21 -> capped 80% flat reduction");
        check(Math.abs(DamageReductionRules.armorReductionFactor(
                CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 9), 6.0, 0.0) - 0.80) < 1e-9,
                "ordinary Magma Size 9 defense 30 -> capped 80% flat reduction");
        check(Math.abs(DamageReductionRules.applyArmor(
                CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 9), 10.0, 0.0) - 2.0) < 1e-9,
                "ordinary Magma Size 9: 10 raw -> 2.0 after flat 80% armor");

        // Molten Zombie existing implementation verification: xAlign attack/HP
        // anchors stay untouched; its 3 fixed Magma Cubes are task-37 sibling
        // behavior covered by M5/SpecialMobRulesSelfTest.
        eq(3.0, ZombieKind.MOLTEN_ZOMBIE.attackDamage(), "Molten Zombie attack stays xAlign 3.0");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 65), "Molten Zombie R65 HP 120");
        eq(160.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 95), "Molten Zombie R95 HP 160");
    }

    private static void testAddRemainingZombies() {
        final GamePlayer alice = new GamePlayer(new UUID(0L, 1L), "Alice");
        final GameSession s = new GameSession("aa", List.of(alice));
        check(!s.addRemainingZombies(1), "addRemainingZombies refused before RUNNING");
        check(s.markRunning(), "session enters RUNNING for split test");
        eq(0, s.getRemainingZombies(), "fresh RUNNING session has 0 remaining");
        check(!s.addRemainingZombies(0), "count 0 refused");
        check(!s.addRemainingZombies(-3), "negative count refused");
        eq(0, s.getRemainingZombies(), "refused adds leave remaining at 0");
        check(s.beginRound(1, 12), "beginRound(1, 12)");
        check(s.addRemainingZombies(3), "a split adds 3 children");
        eq(15, s.getRemainingZombies(), "remaining 12 -> 15");
        check(s.addRemainingZombies(4), "a second split adds 4");
        eq(19, s.getRemainingZombies(), "remaining 15 -> 19");
        // Killing the 12 original zombies is not enough: the 7 split children remain.
        for (int i = 0; i < 12; i++) {
            eq(0L, s.recordZombieKill(alice.getUuid(), 0L), "kill " + i + " records with zero base gold");
        }
        eq(7, s.getRemainingZombies(), "12 kills leave the 7 split children");
        check(!s.isRoundClear(), "round is NOT clear while split children are alive");
        // Killing the children (which are ordinary tracked zombies) finishes the round.
        for (int i = 0; i < 7; i++) {
            s.recordZombieKill(alice.getUuid(), 0L);
        }
        eq(0, s.getRemainingZombies(), "after the children die remaining is 0");
        check(s.isRoundClear(), "round clear only after the children are killed");
        eq(19L, alice.getKills(), "kills counter includes the 19 tracked zombies");
        // A discarded child (e.g. removed without a kill) also decrements.
        check(s.beginRound(2, 1), "beginRound(2, 1)");
        check(s.addRemainingZombies(2), "two children added in round 2");
        check(s.discardRemainingZombie(), "discard one child");
        eq(2, s.getRemainingZombies(), "1 parent + 2 children - 1 discarded = 2");
        check(s.markGameOver(false), "session ends");
        check(!s.addRemainingZombies(1), "addRemainingZombies refused after GAME_OVER");
        eq(2, s.getRemainingZombies(), "GAME_OVER keeps the remaining counter unchanged");
    }

    public static void main(final String[] args) throws Exception {
        testZombieRoundStats();
        testMovementSpeedRules();
        testTask21Rules();
        testIronGolemAuthoritativeTable();
        testTask36Rules();
        testAddRemainingZombies();
        System.out.println("ZOMBIE_STATS_SELFTEST_PASS=" + passed);
    }
}
