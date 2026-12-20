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
        eq(18.0, FireballRules.creeperExplosionDamage(0.0), "Charged Creeper centre damage 18");
        eq(6.0, FireballRules.creeperExplosionDamage(FireballRules.CREEPER_EXPLOSION_RADIUS),
                "Charged Creeper edge damage 6");
        eq(12.0, FireballRules.creeperExplosionDamage(FireballRules.CREEPER_EXPLOSION_RADIUS / 2.0),
                "Charged Creeper damage is linear (midpoint of 18 and 6 = 12)");
        eq(0.0, FireballRules.creeperExplosionDamage(FireballRules.CREEPER_EXPLOSION_RADIUS + 0.0001),
                "Charged Creeper deals 0 just outside its radius");
        eq(0.0, FireballRules.creeperExplosionDamage(-0.5), "Charged Creeper deals 0 for a negative distance");
        eq(0.0, FireballRules.creeperExplosionDamage(Double.NaN), "Charged Creeper deals 0 for NaN distance");
        check(FireballRules.creeperExplosionDamage(1.0) > FireballRules.creeperExplosionDamage(3.0),
                "Charged Creeper damage decreases with distance");
        check(FireballRules.creeperExplosionDamage(0.0) < 20.0,
                "a full-health unarmoured player survives one centre blast (18 < 20 HP) [remake]");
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

        // --- task-35 PENDING_AUTHORITY Blaze fireball placeholders (NOT real; OFF) ---
        // tofix3 only gives qualitative behaviour for Blaze; none of the values
        // below is authoritative. The fireball path is disabled by default and
        // these assertions only pin placeholder helper mechanics (linear
        // falloff/bounds) so the isolated path still compiles/works when enabled
        // after the user supplies real numbers.
        check(!FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_ENABLED,
                "PENDING_AUTHORITY: Blaze fireball path is disabled by default");
        check(FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_INTERVAL_MILLIS > 0L
                        && FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_RETRY_MILLIS > 0L
                        && FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_RANGE > 0.0
                        && FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_SPEED > 0.0
                        && FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_SPREAD_DEGREES >= 0.0
                        && FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_EXPLOSION_RADIUS > 0.0,
                "PENDING_AUTHORITY Blaze placeholders exist for cadence/range/speed/spread/radius only");
        check(FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_MAX_DAMAGE
                        > FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_MIN_DAMAGE
                        && FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_MIN_DAMAGE >= 0.0,
                "PENDING_AUTHORITY Blaze damage placeholder ordering is sane for the falloff helper");
        eq(FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_MAX_DAMAGE,
                FireballRules.blazeFireballDamage(0.0),
                "PENDING_AUTHORITY Blaze helper starts at placeholder centre value");
        eq(FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_MIN_DAMAGE,
                FireballRules.blazeFireballDamage(
                        FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_EXPLOSION_RADIUS),
                "PENDING_AUTHORITY Blaze helper ends at placeholder edge value");
        eq(0.0, FireballRules.blazeFireballDamage(
                        FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_EXPLOSION_RADIUS + 0.0001),
                "PENDING_AUTHORITY Blaze helper is 0 outside placeholder radius");
        eq(0.0, FireballRules.blazeFireballDamage(-0.5),
                "PENDING_AUTHORITY Blaze helper is 0 for negative distance");
        eq(0.0, FireballRules.blazeFireballDamage(Double.NaN),
                "PENDING_AUTHORITY Blaze helper is 0 for NaN");
        check(FireballRules.blazeFireballDamage(
                        FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_EXPLOSION_RADIUS * 0.25)
                        > FireballRules.blazeFireballDamage(
                        FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_EXPLOSION_RADIUS * 0.75),
                "PENDING_AUTHORITY Blaze falloff helper decreases with distance");
        check(FireballRules.isInBlazeTargetRange(0.0)
                        && FireballRules.isInBlazeTargetRange(
                                FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_RANGE)
                        && !FireballRules.isInBlazeTargetRange(
                                FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_RANGE + 0.0001)
                        && !FireballRules.isInBlazeTargetRange(-0.1)
                        && !FireballRules.isInBlazeTargetRange(Double.NaN),
                "PENDING_AUTHORITY Blaze target range helper handles edges/invalid input");

        // --- shared radius helper ---
        check(FireballRules.withinRadius(0.0, 2.5), "radius helper: centre is inside");
        check(FireballRules.withinRadius(2.5, 2.5), "radius helper: exactly at the edge is inside");
        check(!FireballRules.withinRadius(2.5001, 2.5), "radius helper: just outside is outside");
        check(!FireballRules.withinRadius(-0.001, 2.5), "radius helper: negative distance is outside");
        check(!FireballRules.withinRadius(Double.NaN, 2.5), "radius helper: NaN is outside");

        System.out.println("FIREBALL_RULES_SELFTEST_PASS=" + passed);
    }
}
