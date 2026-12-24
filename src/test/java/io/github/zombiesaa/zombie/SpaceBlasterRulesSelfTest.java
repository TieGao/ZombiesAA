package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

/**
 * Dependency-free self-test for {@link SpaceBlasterRules} (2026-12-20 16:0x
 * user feedback: Space Blaster fires Rainbow-style bullets with higher
 * single-hit damage).
 *
 * <p>Pure JDK only: compile against {@code plugin/target/classes} without the
 * Paper API jar, like the other {@code scripts/test-*.ps1} suites. Run:</p>
 * <pre>
 * javac -encoding UTF-8 -cp plugin\target\classes -d plugin\target\test-classes ^
 *       plugin\src\test\java\io\github\zombiesaa\zombie\SpaceBlasterRulesSelfTest.java
 * java -cp "plugin\target\test-classes;plugin\target\classes" ^
 *       io.github.zombiesaa.zombie.SpaceBlasterRulesSelfTest
 * </pre>
 */
public final class SpaceBlasterRulesSelfTest {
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
        // --- which kinds use the Space Blaster bullet ---
        check(SpaceBlasterRules.isSpaceBlaster(ZombieKind.SPACE_BLASTER),
                "Space Blaster uses the Space Blaster bullet");
        check(SpaceBlasterRules.isSpaceBlaster(ZombieKind.MINI_SPACE_BLASTER),
                "Mini Space Blaster (baby variant, 250 HP) uses the Space Blaster bullet too");
        check(!SpaceBlasterRules.isSpaceBlaster(ZombieKind.RAINBOW_ZOMBIE),
                "Rainbow Zombie keeps its own RangedVolleyRules volley");
        check(!SpaceBlasterRules.isSpaceBlaster(ZombieKind.ALIEN)
                        && !SpaceBlasterRules.isSpaceBlaster(ZombieKind.BLAZE)
                        && !SpaceBlasterRules.isSpaceBlaster(null),
                "other kinds / null do not use the Space Blaster bullet");

        // --- single-hit damage is higher than Rainbow's 3.0 bolt ---
        eq(8.0, SpaceBlasterRules.SPACE_BLASTER_DAMAGE, "Space Blaster bullet 8.0 [remake]");
        eq(10.0, SpaceBlasterRules.MINI_SPACE_BLASTER_DAMAGE, "Mini Space Blaster bullet 10.0 [remake]");
        check(SpaceBlasterRules.SPACE_BLASTER_DAMAGE >= 6.0
                        && SpaceBlasterRules.SPACE_BLASTER_DAMAGE <= 8.0,
                "Space Blaster damage sits in the lead's suggested 6.0-8.0 range [remake]");
        check(SpaceBlasterRules.SPACE_BLASTER_DAMAGE > RangedVolleyRules.SHOT_DAMAGE,
                "Space Blaster single hit is higher than Rainbow's 3.0 bolt");
        check(SpaceBlasterRules.SPACE_BLASTER_DAMAGE > RangedVolleyRules.SHOT_DAMAGE * 2.0,
                "Space Blaster single hit is more than twice a Rainbow bolt");
        check(SpaceBlasterRules.MINI_SPACE_BLASTER_DAMAGE > SpaceBlasterRules.SPACE_BLASTER_DAMAGE,
                "Mini Space Blaster hits harder than the regular one (source: far superior)");
        check(SpaceBlasterRules.MINI_SPACE_BLASTER_DAMAGE < 20.0
                        && SpaceBlasterRules.SPACE_BLASTER_DAMAGE < 20.0,
                "neither bullet one-shots a full-health 20 HP player [remake balance cap]");
        eq(8.0, SpaceBlasterRules.shotDamage(ZombieKind.SPACE_BLASTER), "shotDamage(SPACE_BLASTER) = 8.0");
        eq(10.0, SpaceBlasterRules.shotDamage(ZombieKind.MINI_SPACE_BLASTER), "shotDamage(MINI_SPACE_BLASTER) = 10.0");
        eq(0.0, SpaceBlasterRules.shotDamage(ZombieKind.RAINBOW_ZOMBIE), "shotDamage(RAINBOW_ZOMBIE) = 0 (not ours)");
        eq(0.0, SpaceBlasterRules.shotDamage(ZombieKind.ALIEN), "shotDamage(ALIEN) = 0");
        eq(0.0, SpaceBlasterRules.shotDamage(null), "shotDamage(null) = 0");

        // --- cadence: one high-damage shot every 4.5 s (Rainbow: 3 bolts every 5.0 s) ---
        eq(4_500L, SpaceBlasterRules.VOLLEY_INTERVAL_MILLIS, "Space Blaster volley interval 4.5 s = 90 ticks [remake]");
        check(SpaceBlasterRules.VOLLEY_INTERVAL_MILLIS >= 4_500L
                        && SpaceBlasterRules.VOLLEY_INTERVAL_MILLIS <= 5_000L,
                "Space Blaster interval is in the requested 4.5-5.0 s range [remake]");
        eq(4_500L, SpaceBlasterRules.volleyIntervalMillis(), "volleyIntervalMillis() = 4500");
        eq(1L, (long) SpaceBlasterRules.VOLLEY_SIZE, "one bullet per volley [remake]");
        eq(1L, (long) SpaceBlasterRules.volleySize(), "volleySize() = 1");
        eq(0L, (long) SpaceBlasterRules.SHOT_INTERVAL_TICKS, "no intra-volley delay (single shot)");
        eq(0L, (long) SpaceBlasterRules.shotIntervalTicks(), "shotIntervalTicks() = 0");
        eq(0L, (long) SpaceBlasterRules.shotDelayTicks(0), "first (only) shot has 0 tick delay");
        eq(0L, (long) SpaceBlasterRules.shotDelayTicks(3), "shotDelayTicks stays 0");
        eq(0L, (long) SpaceBlasterRules.shotDelayTicks(-2), "shotDelayTicks clamps negative index");
        eq(4_500L, SpaceBlasterRules.nextVolleyAt(0L), "nextVolleyAt(0) = 4500");
        eq(5_500L, SpaceBlasterRules.nextVolleyAt(1_000L), "nextVolleyAt(1000) = 5500");
        // 2026-12-24 user: space blaster / mini space blaster must NOT share one timer.
        eq(4_500L, SpaceBlasterRules.SPACE_BLASTER_VOLLEY_INTERVAL_MILLIS,
                "regular Space Blaster keeps 4500 ms timer");
        eq(1_500L, SpaceBlasterRules.MINI_SPACE_BLASTER_VOLLEY_INTERVAL_MILLIS,
                "Mini Space Blaster has its own 1500 ms timer");
        eq(4_500L, SpaceBlasterRules.volleyIntervalMillis(ZombieKind.SPACE_BLASTER),
                "volleyIntervalMillis(SPACE_BLASTER) = 4500");
        eq(1_500L, SpaceBlasterRules.volleyIntervalMillis(ZombieKind.MINI_SPACE_BLASTER),
                "volleyIntervalMillis(MINI_SPACE_BLASTER) = 1500");
        eq(0L, SpaceBlasterRules.volleyIntervalMillis(ZombieKind.ALIEN),
                "volleyIntervalMillis(non-blaster) = 0");
        eq(0L, SpaceBlasterRules.volleyIntervalMillis(null), "volleyIntervalMillis(null) = 0");
        check(SpaceBlasterRules.volleyIntervalMillis(ZombieKind.MINI_SPACE_BLASTER)
                        < SpaceBlasterRules.volleyIntervalMillis(ZombieKind.SPACE_BLASTER),
                "mini timer is faster and distinct from regular timer");
        eq(10_500L, SpaceBlasterRules.nextVolleyAt(ZombieKind.SPACE_BLASTER, 6_000L),
                "regular nextVolleyAt uses regular interval");
        eq(7_500L, SpaceBlasterRules.nextVolleyAt(ZombieKind.MINI_SPACE_BLASTER, 6_000L),
                "mini nextVolleyAt uses mini interval");
        check(!SpaceBlasterRules.ready(1_000L, 999L), "not ready 1 ms before the deadline");
        check(SpaceBlasterRules.ready(1_000L, 1_000L), "ready exactly at the deadline");
        check(SpaceBlasterRules.ready(1_000L, 1_001L), "ready after the deadline");
        check(SpaceBlasterRules.ready(0L, 0L), "deadline 0 (never fired) is ready");

        // --- aim: 0 deg spread (100% hit rate source note), 16 block effective range ---
        eq(0.0, SpaceBlasterRules.SPREAD_DEGREES, "Space Blaster fires with 0 deg spread [remake, source: 100% hit rate]");
        eq(0.0, SpaceBlasterRules.spreadDegrees(), "spreadDegrees() = 0.0");
        eq(16.0, SpaceBlasterRules.MAX_TARGET_DISTANCE, "Space Blaster effective range 16 blocks [remake]");
        eq(16.0, SpaceBlasterRules.maxTargetDistance(), "maxTargetDistance() = 16.0");
        eq(256.0, SpaceBlasterRules.MAX_TARGET_DISTANCE_SQ, "MAX_TARGET_DISTANCE_SQ = 256");
        check(SpaceBlasterRules.MAX_TARGET_DISTANCE > RangedVolleyRules.MAX_TARGET_DISTANCE,
                "Space Blaster out-ranges the Rainbow volley (16 > 12) [remake]");
        check(SpaceBlasterRules.inRange(0.0), "range includes 0");
        check(SpaceBlasterRules.inRange(256.0), "range includes exactly 16 blocks");
        check(!SpaceBlasterRules.inRange(256.0001), "range excludes just past 16 blocks");
        check(!SpaceBlasterRules.inRange(-0.1), "range excludes negative squared distance");
        check(!SpaceBlasterRules.inRange(Double.NaN), "range excludes NaN");

        // --- Rainbow Zombie numbers are untouched by the Space Blaster work ---
        eq(5_000L, RangedVolleyRules.VOLLEY_INTERVAL_MILLIS, "Rainbow interval stays 5.0 s");
        eq(3L, (long) RangedVolleyRules.VOLLEY_SIZE, "Rainbow volley stays 3 bolts");
        eq(4L, (long) RangedVolleyRules.SHOT_INTERVAL_TICKS, "Rainbow bolts stay 4 ticks apart");
        eq(3.0, RangedVolleyRules.SHOT_DAMAGE, "Rainbow bolt stays 3.0 damage");
        eq(2.0, RangedVolleyRules.SPREAD_DEGREES, "Rainbow spread stays 2 deg");
        eq(12.0, RangedVolleyRules.MAX_TARGET_DISTANCE, "Rainbow range stays 12 blocks");

        System.out.println("SPACE_BLASTER_SELFTEST_PASS=" + passed);
    }
}
