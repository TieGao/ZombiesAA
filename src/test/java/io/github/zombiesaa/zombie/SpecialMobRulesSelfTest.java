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

        // --- Molten Zombie death split: 3 small magma blobs ---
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
        final double moltenHealth = CubeSplitRules.growthHealth(ZombieKind.MAGMA_BLOB,
                SpecialMobRules.MOLTEN_SPLIT_SIZE);
        eq(4.0, moltenHealth, "Molten child Size 2 HP 4 via magma_blob growthHealth [remake]");
        eq(2.0 / 3.0, CubeSplitRules.growthAttackDamage(ZombieKind.MAGMA_BLOB,
                SpecialMobRules.MOLTEN_SPLIT_SIZE), "Molten child Size 2 attack 2/3 via growthAttackDamage [remake]");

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

        // --- shared radius helper ---
        check(SpecialMobRules.withinRadius(0.0, 3.5), "radius helper: centre is inside");
        check(SpecialMobRules.withinRadius(3.5, 3.5), "radius helper: exactly at edge is inside");
        check(!SpecialMobRules.withinRadius(3.5001, 3.5), "radius helper: just outside is outside");
        check(!SpecialMobRules.withinRadius(-0.001, 3.5), "radius helper: negative is outside");
        check(!SpecialMobRules.withinRadius(Double.NaN, 3.5), "radius helper: NaN is outside");

        System.out.println("SPECIAL_MOB_SELFTEST_PASS=" + passed);
    }
}
