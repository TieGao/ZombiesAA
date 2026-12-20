package io.github.zombiesaa.zombie;

/**
 * Dependency-free self-test for {@link SpecialMobRules} (gap G-02, 2026-12-20:
 * Molten Zombie death split, Da Bomb death explosion, Fire Lord burning aura,
 * Guardian Zombie periodic laser).
 *
 * <p>Pure JDK only: compile against {@code plugin/target/classes} without the
 * Paper API jar. Run with {@code scripts/test-specialmobs.ps1}.</p>
 */
public final class SpecialMobRulesSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 1.0e-9) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final long expected, final long actual, final String name) {
        if (expected != actual) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    public static void main(final String[] args) {
        final double pi = Math.PI;

        // --- Molten Zombie death split: 3 fixed small Magma Cubes (task-37) ---
        eq(3L, SpecialMobRules.MOLTEN_SPLIT_COUNT, "Molten Zombie splits into 3 magma blobs (archive)");
        eq(2L, SpecialMobRules.MOLTEN_SPLIT_SIZE, "Molten split child Size 2 [remake]");
        check(SpecialMobRules.MOLTEN_SPLIT_SIZE > 0
                        && SpecialMobRules.MOLTEN_SPLIT_SIZE < CubeSplitRules.FULL_SIZE,
                "Molten children are a small stage below full Size 9");
        check(SpecialMobRules.MOLTEN_SPLIT_MIN_OFFSET > 0.0
                        && SpecialMobRules.MOLTEN_SPLIT_MIN_OFFSET < SpecialMobRules.MOLTEN_SPLIT_MAX_OFFSET,
                "Molten scatter min/max are ordered");
        eq(0.4, SpecialMobRules.MOLTEN_SPLIT_MIN_OFFSET, "Molten scatter min 0.4 [remake]");
        eq(0.8, SpecialMobRules.MOLTEN_SPLIT_MAX_OFFSET, "Molten scatter max 0.8 [remake]");
        eq(0.0, SpecialMobRules.moltenSplitAngleRadians(0), "Molten child 0 angle 0");
        eq(2.0 * pi / 3.0, SpecialMobRules.moltenSplitAngleRadians(1), "Molten child 1 angle 120 deg");
        eq(4.0 * pi / 3.0, SpecialMobRules.moltenSplitAngleRadians(2), "Molten child 2 angle 240 deg");
        eq(0.0, SpecialMobRules.moltenSplitAngleRadians(3), "Molten angle wraps around every 3 children");
        eq(2.0 * pi / 3.0, SpecialMobRules.moltenSplitAngleRadians(-2), "Molten angle handles negative index");
        eq(0.4, SpecialMobRules.moltenSplitOffset(0.0), "offset unit 0 -> min 0.4");
        eq(0.8, SpecialMobRules.moltenSplitOffset(1.0), "offset unit 1 -> max 0.8");
        eq(0.6, SpecialMobRules.moltenSplitOffset(0.5), "offset unit 0.5 -> midpoint 0.6");
        eq(0.4, SpecialMobRules.moltenSplitOffset(-3.0), "offset clamps low");
        eq(0.8, SpecialMobRules.moltenSplitOffset(9.0), "offset clamps high");
        eq(0.4, SpecialMobRules.moltenSplitOffset(Double.NaN), "offset NaN -> min");
        // Task-37: Molten summons fixed small Magma Cubes (MAGMA_BLOB kind
        // flagged fixedMagmaCubes at runtime), 60 HP / defense 6 / fast / no
        // growth, not ordinary growing magma blobs.
        eq(60.0, CubeSplitRules.MAGMA_CUBE_HEALTH, "Molten child fixed Magma Cube HP 60 (task-37)");
        eq(6.0, CubeSplitRules.MAGMA_CUBE_DEFENSE, "Molten child fixed Magma Cube defense 6 (task-37)");
        check(CubeSplitRules.MAGMA_CUBE_SPEED > CubeSplitRules.MAGMA_BLOB_FULL_SPEED,
                "Molten child fixed Magma Cube is fast (0.42 > 0.30) [remake]");
        eq(2.0 / 3.0, CubeSplitRules.MAGMA_CUBE_MELEE_DAMAGE,
                "Molten child fixed Magma Cube melee 2/3 [remake]");
        check(SpecialMobRules.MOLTEN_SPLIT_SIZE
                        < CubeSplitRules.maxGrowthSize(ZombieKind.MAGMA_BLOB),
                "Molten fixed Magma Cube stays a small Size below the Size-9 growth cap");

        // --- Da Bomb death explosion: radius 4, linear 14 -> 8, players only ---
        eq(4.0, SpecialMobRules.DA_BOMB_EXPLOSION_RADIUS, "Da Bomb radius 4.0 [remake]");
        eq(14.0, SpecialMobRules.DA_BOMB_MAX_DAMAGE, "Da Bomb centre damage 14.0 [remake]");
        eq(8.0, SpecialMobRules.DA_BOMB_MIN_DAMAGE, "Da Bomb edge damage 8.0 [remake]");
        eq(14.0, SpecialMobRules.daBombExplosionDamage(0.0), "Da Bomb damage at centre 14");
        eq(11.0, SpecialMobRules.daBombExplosionDamage(2.0), "Da Bomb damage is linear (midpoint 11)");
        eq(8.0, SpecialMobRules.daBombExplosionDamage(SpecialMobRules.DA_BOMB_EXPLOSION_RADIUS),
                "Da Bomb damage at radius edge 8");
        eq(0.0, SpecialMobRules.daBombExplosionDamage(SpecialMobRules.DA_BOMB_EXPLOSION_RADIUS + 0.0001),
                "Da Bomb deals 0 just outside radius");
        eq(0.0, SpecialMobRules.daBombExplosionDamage(-0.1), "Da Bomb deals 0 for negative distance");
        eq(0.0, SpecialMobRules.daBombExplosionDamage(Double.NaN), "Da Bomb deals 0 for NaN");
        check(SpecialMobRules.daBombExplosionDamage(1.0) > SpecialMobRules.daBombExplosionDamage(3.0),
                "Da Bomb damage decreases with distance");
        check(SpecialMobRules.DA_BOMB_MAX_DAMAGE < 20.0,
                "a full-health player survives a centre Da Bomb blast (14 < 20) [remake]");
        check(SpecialMobRules.DA_BOMB_MIN_DAMAGE >= 8.0 && SpecialMobRules.DA_BOMB_MAX_DAMAGE <= 14.0,
                "Da Bomb damage is inside the requested 8-14 range");
        check(SpecialMobRules.DA_BOMB_SOUND_VOLUME > 0.0f && SpecialMobRules.DA_BOMB_SOUND_PITCH > 0.0f,
                "Da Bomb explosion sound volume/pitch are positive");

        // --- task-36: Da Bomb death blast scales with round ---
        // [remake] scale = maxHealth(DA_BOMB, round) / 50 clamped [1x, 2x],
        // following xAlign HP anchors R66 50 / R86 75 / R96 100.
        eq(50.0, SpecialMobRules.DA_BOMB_SCALE_REFERENCE_HEALTH,
                "Da Bomb round scale reference HP = R66 anchor 50");
        eq(2.0, SpecialMobRules.DA_BOMB_MAX_SCALE, "Da Bomb round damage cap 2x");
        eq(1.0, SpecialMobRules.daBombRoundScale(1), "Da Bomb below R66 clamps to 1x");
        eq(1.0, SpecialMobRules.daBombRoundScale(66), "Da Bomb R66 is 1x baseline");
        eq(1.25, SpecialMobRules.daBombRoundScale(76), "Da Bomb R76 (62.5/50) = 1.25x");
        eq(1.5, SpecialMobRules.daBombRoundScale(86), "Da Bomb R86 (75/50) = 1.5x");
        eq(2.0, SpecialMobRules.daBombRoundScale(96), "Da Bomb R96 (100/50) = 2x");
        eq(2.0, SpecialMobRules.daBombRoundScale(105), "Da Bomb after R96 holds the 2x cap");
        eq(14.0, SpecialMobRules.daBombMaxDamage(66), "Da Bomb R66 centre 14");
        eq(8.0, SpecialMobRules.daBombMinDamage(66), "Da Bomb R66 edge 8");
        eq(21.0, SpecialMobRules.daBombMaxDamage(86), "Da Bomb R86 centre 21");
        eq(12.0, SpecialMobRules.daBombMinDamage(86), "Da Bomb R86 edge 12");
        eq(28.0, SpecialMobRules.daBombMaxDamage(96), "Da Bomb R96 centre 28");
        eq(16.0, SpecialMobRules.daBombMinDamage(96), "Da Bomb R96 edge 16");
        eq(14.0, SpecialMobRules.daBombExplosionDamage(0.0, 66), "Da Bomb R66 API centre 14");
        eq(11.0, SpecialMobRules.daBombExplosionDamage(2.0, 66), "Da Bomb R66 API midpoint 11");
        eq(21.0, SpecialMobRules.daBombExplosionDamage(0.0, 86), "Da Bomb R86 API centre 21");
        eq(16.5, SpecialMobRules.daBombExplosionDamage(2.0, 86), "Da Bomb R86 API midpoint 16.5");
        eq(28.0, SpecialMobRules.daBombExplosionDamage(0.0, 96), "Da Bomb R96 API centre 28");
        eq(22.0, SpecialMobRules.daBombExplosionDamage(2.0, 96), "Da Bomb R96 API midpoint 22");
        eq(0.0, SpecialMobRules.daBombExplosionDamage(
                        SpecialMobRules.DA_BOMB_EXPLOSION_RADIUS + 0.0001, 96),
                "Da Bomb round API still deals 0 outside radius");
        eq(0.0, SpecialMobRules.daBombExplosionDamage(-0.1, 86),
                "Da Bomb round API still deals 0 for negative distance");
        eq(0.0, SpecialMobRules.daBombExplosionDamage(Double.NaN, 86),
                "Da Bomb round API still deals 0 for NaN distance");
        check(SpecialMobRules.daBombRoundScale(66) < SpecialMobRules.daBombRoundScale(86)
                        && SpecialMobRules.daBombRoundScale(86) < SpecialMobRules.daBombRoundScale(96),
                "Da Bomb explosion grows monotonically across R66/R86/R96");

        // --- Fire Lord aura: 1 s, radius 3.5, 60 fire ticks, 1.0 damage ---
        eq(1_000L, SpecialMobRules.FIRE_LORD_AURA_INTERVAL_MILLIS, "Fire Lord aura ticks every 1 s [remake]");
        eq(3.5, SpecialMobRules.FIRE_LORD_AURA_RADIUS, "Fire Lord aura radius 3.5 [remake]");
        eq(60L, (long) SpecialMobRules.FIRE_LORD_AURA_FIRE_TICKS, "Fire Lord sets 60 fire ticks = 3 s [remake]");
        eq(1.0, SpecialMobRules.FIRE_LORD_AURA_DAMAGE, "Fire Lord aura damage 1.0 per second [remake]");
        check(SpecialMobRules.FIRE_LORD_AURA_DAMAGE >= 1.0 && SpecialMobRules.FIRE_LORD_AURA_DAMAGE <= 1.5,
                "Fire Lord aura damage is inside the requested 1.0-1.5 per second range");
        check(SpecialMobRules.FIRE_LORD_AURA_PARTICLE_POINTS >= 8,
                "Fire Lord aura draws a visible ring of particles");
        check(SpecialMobRules.isInFireLordAura(0.0), "Fire Lord aura includes the centre");
        check(SpecialMobRules.isInFireLordAura(3.5), "Fire Lord aura includes exactly radius 3.5");
        check(!SpecialMobRules.isInFireLordAura(3.5001), "Fire Lord aura excludes just outside radius");
        check(!SpecialMobRules.isInFireLordAura(-0.5), "Fire Lord aura excludes negative distance");
        check(!SpecialMobRules.isInFireLordAura(Double.NaN), "Fire Lord aura excludes NaN");
        check(SpecialMobRules.FIRE_LORD_AURA_DAMAGE < 20.0,
                "one aura pulse does not one-shot a full-health player [remake]");

        // --- Guardian Zombie laser: 3.5 s, range 12, damage 5, LOS margin ---
        eq(3_500L, SpecialMobRules.GUARDIAN_LASER_INTERVAL_MILLIS, "Guardian laser every 3.5 s [remake]");
        eq(12.0, SpecialMobRules.GUARDIAN_LASER_RANGE, "Guardian laser range 12 [remake]");
        eq(5.0, SpecialMobRules.GUARDIAN_LASER_DAMAGE, "Guardian laser damage 5.0 [remake]");
        check(SpecialMobRules.GUARDIAN_LASER_DAMAGE >= 4.0 && SpecialMobRules.GUARDIAN_LASER_DAMAGE <= 6.0,
                "Guardian laser damage is inside the requested 4-6 range");
        check(SpecialMobRules.GUARDIAN_LASER_RETRY_MILLIS > 0L
                        && SpecialMobRules.GUARDIAN_LASER_RETRY_MILLIS < SpecialMobRules.GUARDIAN_LASER_INTERVAL_MILLIS,
                "Guardian retry delay is short and below the 3.5 s cadence");
        check(SpecialMobRules.GUARDIAN_LASER_BLOCK_MARGIN >= 0.0
                        && SpecialMobRules.GUARDIAN_LASER_BLOCK_MARGIN < 1.0,
                "Guardian LOS block margin is a small positive tolerance");
        check(SpecialMobRules.GUARDIAN_BEAM_SPACING > 0.0, "Guardian beam particle spacing is positive");
        check(SpecialMobRules.isInGuardianRange(0.0), "Guardian range includes centre");
        check(SpecialMobRules.isInGuardianRange(12.0), "Guardian range includes exactly 12");
        check(!SpecialMobRules.isInGuardianRange(12.0001), "Guardian range excludes just outside 12");
        check(!SpecialMobRules.isInGuardianRange(-1.0), "Guardian range excludes negative distance");
        check(!SpecialMobRules.isInGuardianRange(Double.NaN), "Guardian range excludes NaN");
        eq(0L, SpecialMobRules.guardianBeamSteps(0.0), "beam steps 0 for zero distance");
        eq(0L, SpecialMobRules.guardianBeamSteps(-2.0), "beam steps 0 for negative distance");
        eq(0L, SpecialMobRules.guardianBeamSteps(Double.NaN), "beam steps 0 for NaN");
        eq(2L, SpecialMobRules.guardianBeamSteps(0.1), "beam steps have a minimum of 2");
        eq(12L, SpecialMobRules.guardianBeamSteps(4.0), "beam steps for 4 blocks = ceil(4/0.35)");
        eq(35L, SpecialMobRules.guardianBeamSteps(12.0), "beam steps for max range 12 = ceil(12/0.35)");
        check(SpecialMobRules.guardianBeamSteps(12.0) > SpecialMobRules.guardianBeamSteps(6.0),
                "longer beams use more particles");
        check(SpecialMobRules.GUARDIAN_LASER_DAMAGE < 20.0,
                "one Guardian laser does not one-shot a full-health player [remake]");

        // --- task-35 REAL source: Chagluglu blindness window 0.4-0.7 s ---
        // Source: E:\下载\tofix3.txt line 73 ("about 0.4 to 0.7 seconds").
        eq(400L, SpecialMobRules.CHAGLUGLU_INK_BLINDNESS_MIN_MILLIS,
                "Chagluglu blind lower bound 400 ms (real tofix3 0.4-0.7 s range)");
        eq(700L, SpecialMobRules.CHAGLUGLU_INK_BLINDNESS_MAX_MILLIS,
                "Chagluglu blind upper bound 700 ms (real tofix3 0.4-0.7 s range)");
        eq(8L, (long) SpecialMobRules.CHAGLUGLU_INK_BLINDNESS_MIN_TICKS,
                "400 ms / 50 ms = 8 ticks");
        eq(14L, (long) SpecialMobRules.CHAGLUGLU_INK_BLINDNESS_MAX_TICKS,
                "700 ms / 50 ms = 14 ticks");
        eq(SpecialMobRules.CHAGLUGLU_INK_BLINDNESS_MIN_MILLIS,
                SpecialMobRules.CHAGLUGLU_INK_BLINDNESS_MIN_TICKS * 50L,
                "min tick conversion matches source lower bound");
        eq(SpecialMobRules.CHAGLUGLU_INK_BLINDNESS_MAX_MILLIS,
                SpecialMobRules.CHAGLUGLU_INK_BLINDNESS_MAX_TICKS * 50L,
                "max tick conversion matches source upper bound");
        final java.util.Random blindRandom = new java.util.Random(12345L);
        int blindMinSeen = Integer.MAX_VALUE;
        int blindMaxSeen = Integer.MIN_VALUE;
        boolean blindAllInWindow = true;
        for (int i = 0; i < 200; i++) {
            final int ticks = SpecialMobRules.chaglugluInkBlindnessTicks(blindRandom);
            blindMinSeen = Math.min(blindMinSeen, ticks);
            blindMaxSeen = Math.max(blindMaxSeen, ticks);
            if (ticks < 8 || ticks > 14 || ticks * 50L < 400L || ticks * 50L > 700L) {
                blindAllInWindow = false;
            }
        }
        check(blindAllInWindow, "rolled Chagluglu blindness always stays in real 0.4-0.7 s (8..14 ticks)");
        check(blindMinSeen >= 8 && blindMaxSeen <= 14 && blindMinSeen < blindMaxSeen,
                "Chagluglu blindness roll covers a range inside 8..14 ticks");
        check(SpecialMobRules.chaglugluInkBlindnessTicks(null)
                        == SpecialMobRules.CHAGLUGLU_INK_BLINDNESS_MIN_TICKS,
                "null random safely uses the real lower bound 8 ticks");

        // --- task-35 PENDING_AUTHORITY placeholders (NOT real data; OFF) ---
        // These assertions only pin placeholder mechanics/falloff; none of the
        // numbers below is authoritative AA data. All attack paths are disabled
        // by default and must not run until the user supplies real values.
        check(!SpecialMobRules.PENDING_AUTHORITY_CHAGLUGLU_INK_ENABLED,
                "PENDING_AUTHORITY: Chagluglu ink attack is disabled by default");
        check(!SpecialMobRules.PENDING_AUTHORITY_CLOWN_THROW_ENABLED,
                "PENDING_AUTHORITY: Clown juggling-ball throw is disabled by default");
        check(SpecialMobRules.PENDING_AUTHORITY_CHAGLUGLU_INK_RANGE > 0.0
                        && SpecialMobRules.PENDING_AUTHORITY_CHAGLUGLU_INK_DAMAGE > 0.0,
                "PENDING_AUTHORITY placeholders exist for ink damage/range only");
        check(SpecialMobRules.isInChaglugluInkRange(0.0)
                        && SpecialMobRules.isInChaglugluInkRange(
                                SpecialMobRules.PENDING_AUTHORITY_CHAGLUGLU_INK_RANGE)
                        && !SpecialMobRules.isInChaglugluInkRange(
                                SpecialMobRules.PENDING_AUTHORITY_CHAGLUGLU_INK_RANGE + 0.0001)
                        && !SpecialMobRules.isInChaglugluInkRange(-0.1)
                        && !SpecialMobRules.isInChaglugluInkRange(Double.NaN),
                "PENDING_AUTHORITY ink range helper handles edges/invalid input");

        check(SpecialMobRules.PENDING_AUTHORITY_CLOWN_THROW_RANGE > 0.0
                        && SpecialMobRules.PENDING_AUTHORITY_CLOWN_BALL_EXPLOSION_RADIUS > 0.0
                        && SpecialMobRules.PENDING_AUTHORITY_CLOWN_BALL_SPEED > 0.0,
                "PENDING_AUTHORITY placeholders exist for Clown throw geometry only");
        eq(SpecialMobRules.PENDING_AUTHORITY_CLOWN_BALL_MAX_DAMAGE,
                SpecialMobRules.clownBallExplosionDamage(0.0),
                "PENDING_AUTHORITY Clown falloff helper starts at placeholder centre value");
        eq(SpecialMobRules.PENDING_AUTHORITY_CLOWN_BALL_MIN_DAMAGE,
                SpecialMobRules.clownBallExplosionDamage(
                        SpecialMobRules.PENDING_AUTHORITY_CLOWN_BALL_EXPLOSION_RADIUS),
                "PENDING_AUTHORITY Clown falloff helper ends at placeholder edge value");
        eq(0.0, SpecialMobRules.clownBallExplosionDamage(
                        SpecialMobRules.PENDING_AUTHORITY_CLOWN_BALL_EXPLOSION_RADIUS + 0.0001),
                "PENDING_AUTHORITY Clown falloff helper is 0 outside placeholder radius");
        eq(0.0, SpecialMobRules.clownBallExplosionDamage(-0.1),
                "PENDING_AUTHORITY Clown falloff helper is 0 for negative distance");
        eq(0.0, SpecialMobRules.clownBallExplosionDamage(Double.NaN),
                "PENDING_AUTHORITY Clown falloff helper is 0 for NaN");
        check(SpecialMobRules.clownBallExplosionDamage(
                        SpecialMobRules.PENDING_AUTHORITY_CLOWN_BALL_EXPLOSION_RADIUS * 0.25)
                        > SpecialMobRules.clownBallExplosionDamage(
                        SpecialMobRules.PENDING_AUTHORITY_CLOWN_BALL_EXPLOSION_RADIUS * 0.75),
                "PENDING_AUTHORITY Clown falloff helper decreases with distance");
        check(SpecialMobRules.isInClownThrowRange(0.0)
                        && SpecialMobRules.isInClownThrowRange(
                                SpecialMobRules.PENDING_AUTHORITY_CLOWN_THROW_RANGE)
                        && !SpecialMobRules.isInClownThrowRange(
                                SpecialMobRules.PENDING_AUTHORITY_CLOWN_THROW_RANGE + 0.0001)
                        && !SpecialMobRules.isInClownThrowRange(-0.1)
                        && !SpecialMobRules.isInClownThrowRange(Double.NaN),
                "PENDING_AUTHORITY Clown throw range helper handles edges/invalid input");

        check(SpecialMobRules.PENDING_AUTHORITY_BLAZE_GROUND_FIRE_RADIUS > 0.0
                        && SpecialMobRules.PENDING_AUTHORITY_BLAZE_GROUND_FIRE_FIRE_TICKS > 0
                        && SpecialMobRules.PENDING_AUTHORITY_BLAZE_GROUND_FIRE_DAMAGE > 0.0,
                "PENDING_AUTHORITY placeholders exist for Blaze ground fire only");
        check(SpecialMobRules.isInBlazeGroundFire(0.0)
                        && SpecialMobRules.isInBlazeGroundFire(
                                SpecialMobRules.PENDING_AUTHORITY_BLAZE_GROUND_FIRE_RADIUS)
                        && !SpecialMobRules.isInBlazeGroundFire(
                                SpecialMobRules.PENDING_AUTHORITY_BLAZE_GROUND_FIRE_RADIUS + 0.0001)
                        && !SpecialMobRules.isInBlazeGroundFire(-0.1)
                        && !SpecialMobRules.isInBlazeGroundFire(Double.NaN),
                "PENDING_AUTHORITY Blaze ground-fire radius helper handles edges/invalid input");

        // --- task-35: ranged-only kinds cannot melee ---
        check(SpecialMobRules.isMeleeDisabled(ZombieKind.RAINBOW_ZOMBIE),
                "Rainbow Zombie is ranged-only (melee disabled)");
        check(SpecialMobRules.isMeleeDisabled(ZombieKind.CHAGLUGLU),
                "Chagluglu / hidden carrier is ranged-only (melee disabled)");
        check(!SpecialMobRules.isMeleeDisabled(ZombieKind.GUARDIAN_ZOMBIE),
                "Guardian Zombie keeps its melee attack (dual melee + laser)");
        check(ZombieKind.GUARDIAN_ZOMBIE.attackDamage() > 0.0,
                "Guardian Zombie has a positive melee attack value alongside its 5.0 laser");
        check(!SpecialMobRules.isMeleeDisabled(ZombieKind.CLOWN)
                        && !SpecialMobRules.isMeleeDisabled(ZombieKind.EYE_HUNTER)
                        && !SpecialMobRules.isMeleeDisabled(ZombieKind.ALIEN),
                "other kinds keep their normal melee (not blanket-disabled)");

        // --- shared radius helper ---
        check(SpecialMobRules.withinRadius(0.0, 3.5), "radius helper: centre is inside");
        check(SpecialMobRules.withinRadius(3.5, 3.5), "radius helper: exactly at edge is inside");
        check(!SpecialMobRules.withinRadius(3.5001, 3.5), "radius helper: just outside is outside");
        check(!SpecialMobRules.withinRadius(-0.001, 3.5), "radius helper: negative is outside");
        check(!SpecialMobRules.withinRadius(Double.NaN, 3.5), "radius helper: NaN is outside");

        System.out.println("SPECIAL_MOB_SELFTEST_PASS=" + passed);
    }
}
