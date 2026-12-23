package io.github.zombiesaa.zombie;

/**
 * Dependency-free self-test for {@link FireballRules} (2026-12-20 gap review
 * G-04 Charged Creeper blast + G-05 Ghast triple fireball volley).
 *
 * <p>Pure JDK only: compile against {@code plugin/target/classes} without the
 * Paper API jar, like the other {@code scripts/test-*.ps1} suites. Run:</p>
 * <pre>
 * javac -encoding UTF-8 -cp plugin\target\classes -d plugin\target\test-classes ^
 *       plugin\src\test\java\io\github\zombiesaa\zombie\FireballRulesSelfTest.java
 * java -cp "plugin\target\test-classes;plugin\target\classes" ^
 *       io.github.zombiesaa.zombie.FireballRulesSelfTest
 * </pre>
 */
public final class FireballRulesSelfTest {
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
        // --- G-05: Ghast triple fireball volley [remake] ---
        eq(3, (long) FireballRules.GHAST_VOLLEY_SIZE, "Ghast volley is exactly a triple shot");
        check(FireballRules.GHAST_VOLLEY_INTERVAL_MILLIS >= 4_000L
                        && FireballRules.GHAST_VOLLEY_INTERVAL_MILLIS <= 5_000L,
                "Ghast volley interval is in the requested 4-5 s [remake] range");
        eq(4L, (long) FireballRules.GHAST_SHOT_INTERVAL_TICKS, "Ghast shots are 4 ticks apart [remake]");
        eq(200L, FireballRules.GHAST_SHOT_INTERVAL_MILLIS, "4 ticks = 200 ms");
        check(FireballRules.GHAST_TARGET_RANGE > 0.0, "Ghast has a positive target range");
        check(FireballRules.GHAST_FIREBALL_SPEED > 0.0, "Ghast fireball has a positive speed");
        check(FireballRules.GHAST_FIREBALL_SPAWN_OFFSET >= 0.0, "Ghast fireball spawn offset is non-negative");
        check(FireballRules.GHAST_FIRST_VOLLEY_DELAY_MILLIS > 0L, "Ghast has a positive first-volley grace period");
        check(FireballRules.GHAST_RETRY_MILLIS > 0L, "Ghast re-checks for a target with a positive retry delay");

        // Deterministic centred yaw fan: -4, 0, +4 degrees.
        eq(-4.0, FireballRules.ghastSpreadYawDegrees(0), "shot 0 aims left of target by 4 deg");
        eq(0.0, FireballRules.ghastSpreadYawDegrees(1), "shot 1 aims straight at the target");
        eq(4.0, FireballRules.ghastSpreadYawDegrees(2), "shot 2 aims right of target by 4 deg");
        check(FireballRules.ghastSpreadYawDegrees(0) < FireballRules.ghastSpreadYawDegrees(1)
                        && FireballRules.ghastSpreadYawDegrees(1) < FireballRules.ghastSpreadYawDegrees(2),
                "the triple volley fans out in order");

        // Ghast fireball damage fall-off [remake]: 10 at the centre, 4 at the 2.5-block edge.
        eq(10.0, FireballRules.ghastFireballDamage(0.0), "Ghast fireball centre damage 10");
        eq(4.0, FireballRules.ghastFireballDamage(FireballRules.GHAST_FIREBALL_EXPLOSION_RADIUS),
                "Ghast fireball edge damage 4");
        eq(0.0, FireballRules.ghastFireballDamage(FireballRules.GHAST_FIREBALL_EXPLOSION_RADIUS + 0.0001),
                "Ghast fireball deals 0 just outside its radius");
        eq(0.0, FireballRules.ghastFireballDamage(-1.0), "Ghast fireball deals 0 for a negative distance");
        eq(0.0, FireballRules.ghastFireballDamage(Double.NaN), "Ghast fireball deals 0 for NaN distance");
        eq(7.0, FireballRules.ghastFireballDamage(FireballRules.GHAST_FIREBALL_EXPLOSION_RADIUS / 2.0),
                "Ghast fireball damage is linear (midpoint of 10 and 4 = 7)");
        check(FireballRules.ghastFireballDamage(1.0) > FireballRules.ghastFireballDamage(2.0),
                "Ghast fireball damage decreases with distance");
        check(FireballRules.GHAST_FIREBALL_MIN_DAMAGE > 0.0
                        && FireballRules.GHAST_FIREBALL_MIN_DAMAGE < FireballRules.GHAST_FIREBALL_MAX_DAMAGE,
                "Ghast fireball min/max damage are ordered");
        // A full triple volley on an unarmoured 20 HP player would be lethal if all three land.
        check(FireballRules.GHAST_VOLLEY_SIZE * FireballRules.GHAST_FIREBALL_MAX_DAMAGE >= 20.0,
                "a point-blank triple fireball can knock a 20 HP player down [remake]");

        // --- G-04: Charged Creeper detonation [remake] ---
        check(FireballRules.CREEPER_EXPLOSION_RADIUS > 0.0
                        && FireballRules.CREEPER_EXPLOSION_RADIUS < 6.0,
                "Charged Creeper broadcast radius is smaller than the vanilla charged radius 6 [remake]");
        eq(54.0, FireballRules.creeperExplosionDamage(0.0),
                "Charged Creeper centre damage 18 x 3 = 54");
        eq(18.0, FireballRules.creeperExplosionDamage(FireballRules.CREEPER_EXPLOSION_RADIUS),
                "Charged Creeper edge damage 6 x 3 = 18");
        eq(36.0, FireballRules.creeperExplosionDamage(FireballRules.CREEPER_EXPLOSION_RADIUS / 2.0),
                "Charged Creeper damage is linear (midpoint of 54 and 18 = 36)");
        eq(0.0, FireballRules.creeperExplosionDamage(FireballRules.CREEPER_EXPLOSION_RADIUS + 0.0001),
                "Charged Creeper deals 0 just outside its radius");
        eq(0.0, FireballRules.creeperExplosionDamage(-0.5), "Charged Creeper deals 0 for a negative distance");
        eq(0.0, FireballRules.creeperExplosionDamage(Double.NaN), "Charged Creeper deals 0 for NaN distance");
        check(FireballRules.creeperExplosionDamage(1.0) > FireballRules.creeperExplosionDamage(3.0),
                "Charged Creeper damage decreases with distance");
        eq(3.0, FireballRules.CREEPER_DAMAGE_MULTIPLIER,
                "Charged Creeper blast uses the 2026-12-22 user x3 damage multiplier");
        check(FireballRules.creeperExplosionDamage(0.0) >= 20.0,
                "after the x3 balance a centre blast can knock down a full-health unarmoured player");
        check(FireballRules.creeperExplosionDamage(0.0) > 10.0,
                "Charged Creeper centre blast is a meaningful hit [remake]");

        // --- task-36: Charged Creeper chain trigger shares the blast radius ---
        check(FireballRules.withinRadius(0.0, FireballRules.CREEPER_EXPLOSION_RADIUS),
                "Charged Creeper chain includes a creeper at the same spot");
        check(FireballRules.withinRadius(FireballRules.CREEPER_EXPLOSION_RADIUS,
                        FireballRules.CREEPER_EXPLOSION_RADIUS),
                "Charged Creeper chain includes a creeper exactly on the radius edge");
        check(!FireballRules.withinRadius(FireballRules.CREEPER_EXPLOSION_RADIUS + 0.0001,
                        FireballRules.CREEPER_EXPLOSION_RADIUS),
                "Charged Creeper chain excludes a creeper just outside the blast radius");
        check(!FireballRules.withinRadius(-0.001, FireballRules.CREEPER_EXPLOSION_RADIUS),
                "Charged Creeper chain rejects negative distance");
        check(!FireballRules.withinRadius(Double.NaN, FireballRules.CREEPER_EXPLOSION_RADIUS),
                "Charged Creeper chain rejects NaN distance");

        // --- task-21 authoritative Blaze fireball / ground fire ---
        eq(18.0, FireballRules.blazeFireballDamage(),
                "Blaze fireball direct hit 18.0 = 6*(1+250/125)");
        eq(3, FireballRules.BLAZE_VOLLEY_SIZE, "Blaze volley 3 shots");
        eq(300L, FireballRules.BLAZE_SHOT_INTERVAL_MILLIS, "Blaze shots 0.3 s apart");
        eq(6, FireballRules.BLAZE_SHOT_INTERVAL_TICKS, "Blaze shots 6 ticks apart");
        eq(5_000L, FireballRules.BLAZE_VOLLEY_INTERVAL_MILLIS, "Blaze volley CD 5.0 s");
        eq(24.0, FireballRules.BLAZE_RANGE, "Blaze range 24.0");
        eq(12.0, FireballRules.BLAZE_SPREAD_DEGREES, "Blaze spread ±12°");
        check(FireballRules.isWithinBlazeSpread(0.0)
                        && FireballRules.isWithinBlazeSpread(12.0)
                        && FireballRules.isWithinBlazeSpread(-12.0)
                        && !FireballRules.isWithinBlazeSpread(12.0001)
                        && !FireballRules.isWithinBlazeSpread(Double.NaN),
                "Blaze spread helper keeps exactly the ±12° cone");
        eq(-12.0, FireballRules.blazeSpreadYawDegrees(0), "Blaze fan shot 0 -12°");
        eq(0.0, FireballRules.blazeSpreadYawDegrees(1), "Blaze fan shot 1 0°");
        eq(12.0, FireballRules.blazeSpreadYawDegrees(2), "Blaze fan shot 2 +12°");
        eq(4_000L, FireballRules.BLAZE_GROUND_FIRE_DURATION_MILLIS, "Blaze ground fire 4.0 s");
        eq(500L, FireballRules.BLAZE_GROUND_FIRE_PULSE_MILLIS, "Ground fire pulse 0.5 s");
        eq(1.0, FireballRules.BLAZE_GROUND_FIRE_DAMAGE, "Ground fire 1.0 HP per pulse (2.0 HP/s)");
        eq(10, FireballRules.BLAZE_GROUND_FIRE_FIRE_TICKS, "Ground fire refresh 10 ticks");
        check(FireballRules.isInBlazeTargetRange(24.0)
                        && !FireballRules.isInBlazeTargetRange(24.0001)
                        && !FireballRules.isInBlazeTargetRange(-0.1)
                        && !FireballRules.isInBlazeTargetRange(Double.NaN),
                "Blaze target range inclusive at 24 and rejects invalid input");
        check(FireballRules.isInBlazeGroundFire(1.0)
                        && !FireballRules.isInBlazeGroundFire(1.0001),
                "Ground fire footprint radius inclusive at 1.0");
        check(FireballRules.BLAZE_FIREBALL_SPEED > 0.0,
                "Blaze fireball launch speed is a positive vanilla physics baseline");

        // --- shared radius helper ---
        check(FireballRules.withinRadius(0.0, 2.5), "radius helper: centre is inside");
        check(FireballRules.withinRadius(2.5, 2.5), "radius helper: exactly at the edge is inside");
        check(!FireballRules.withinRadius(2.5001, 2.5), "radius helper: just outside is outside");
        check(!FireballRules.withinRadius(-0.001, 2.5), "radius helper: negative distance is outside");
        check(!FireballRules.withinRadius(Double.NaN, 2.5), "radius helper: NaN is outside");

        System.out.println("FIREBALL_RULES_SELFTEST_PASS=" + passed);
    }
}
