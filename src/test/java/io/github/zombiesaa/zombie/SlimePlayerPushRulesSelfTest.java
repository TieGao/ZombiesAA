package io.github.zombiesaa.zombie;

/**
 * Pure-JDK checks for the bounded slime-to-player push compensation.
 */
public final class SlimePlayerPushRulesSelfTest {
    private static int passed = 0;

    private SlimePlayerPushRulesSelfTest() {
    }

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void near(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 1.0e-9) {
            throw new AssertionError("FAIL: " + name + " expected=" + expected + " actual=" + actual);
        }
        passed++;
    }

    private static SlimePlayerPushRules.Box box(final double x0, final double y0, final double z0,
                                                 final double x1, final double y1, final double z1) {
        return new SlimePlayerPushRules.Box(x0, y0, z0, x1, y1, z1);
    }

    public static void main(final String[] args) {
        final SlimePlayerPushRules.Box slime = box(0.0, 0.0, 0.0, 1.0, 1.0, 1.0);
        final SlimePlayerPushRules.Box playerRight = box(0.7, 0.0, 0.2, 1.3, 1.8, 0.8);

        SlimePlayerPushRules.Push push = SlimePlayerPushRules.outwardPush(slime, playerRight);
        check(push.active(), "overlap produces an active push");
        near(1.0, push.x(), "player on the right is pushed +X");
        near(0.0, push.z(), "no Z push for pure X offset");
        near(SlimePlayerPushRules.BASE_PUSH + SlimePlayerPushRules.OVERLAP_GAIN * 0.3,
                push.strength(), "push grows with horizontal overlap depth");
        check(push.strength() <= SlimePlayerPushRules.MAX_PUSH, "push is capped");

        final SlimePlayerPushRules.Push left = SlimePlayerPushRules.outwardPush(slime,
                box(-0.3, 0.0, 0.2, 0.3, 1.8, 0.8));
        check(left.active(), "player overlapping from the left is pushed");
        near(-1.0, left.x(), "player on the left is pushed -X");

        final SlimePlayerPushRules.Push deep = SlimePlayerPushRules.outwardPush(slime,
                box(0.5, 0.0, 0.5, 1.1, 1.8, 1.1));
        near(SlimePlayerPushRules.MAX_PUSH, deep.strength(), "deep overlap clamps at MAX_PUSH");
        near(Math.sqrt(0.5), deep.x(), "diagonal direction X component is normalized");
        near(Math.sqrt(0.5), deep.z(), "diagonal direction Z component is normalized");

        check(!SlimePlayerPushRules.outwardPush(slime,
                box(2.0, 0.0, 0.2, 2.6, 1.8, 0.8)).active(), "separated boxes do not push");
        check(!SlimePlayerPushRules.outwardPush(slime,
                box(1.0, 0.0, 0.2, 1.6, 1.8, 0.8)).active(), "face contact is not penetration");
        check(!SlimePlayerPushRules.outwardPush(slime,
                box(0.7, 1.1, 0.2, 1.3, 2.9, 0.8)).active(), "no vertical overlap means no push");
        final SlimePlayerPushRules.Push centred = SlimePlayerPushRules.outwardPush(slime,
                box(0.2, 0.0, 0.2, 0.8, 1.8, 0.8));
        check(centred.active(), "coincident horizontal centres still push out");
        near(1.0, centred.x(), "coincident centres use deterministic +X direction");
        near(0.0, centred.z(), "coincident centres have no Z component");
        check(!SlimePlayerPushRules.outwardPush(null, playerRight).active(), "null slime box is ignored");
        check(!SlimePlayerPushRules.outwardPush(slime, null).active(), "null player box is ignored");

        double[] v = SlimePlayerPushRules.applyPush(0.0, 0.0, push);
        near(0.275, v[0], "stationary player gets the requested outward X speed");
        near(0.0, v[1], "applyPush leaves tangential Z at zero");
        v = SlimePlayerPushRules.applyPush(0.0, 0.5, push);
        near(0.275, v[0], "outward speed is added along X");
        near(0.5, v[1], "existing tangential velocity is preserved");
        v = SlimePlayerPushRules.applyPush(0.5, 0.0, push);
        near(0.5, v[0], "player already moving outward faster is unchanged");
        v = SlimePlayerPushRules.applyPush(-0.1, 0.0, push);
        near(0.275, v[0], "inward velocity is corrected to the requested outward speed");
        v = SlimePlayerPushRules.applyPush(0.0, 0.0, SlimePlayerPushRules.Push.NONE);
        near(0.0, v[0], "inactive push leaves X unchanged");
        near(0.0, v[1], "inactive push leaves Z unchanged");
        v = SlimePlayerPushRules.applyPush(Double.NaN, 0.2, push);
        check(Double.isNaN(v[0]) && v[1] == 0.2, "non-finite current velocity is left untouched");

        // Integration sanity: no overlap-no push; two consecutive identical-frame pushes
        // do not keep adding beyond the requested outward speed.
        v = SlimePlayerPushRules.applyPush(0.0, 0.0, push);
        final double[] again = SlimePlayerPushRules.applyPush(v[0], v[1], push);
        near(v[0], again[0], "second application does not accelerate outward");
        near(v[1], again[1], "second application leaves tangential part unchanged");

        System.out.println("SLIME_PLAYER_PUSH_SELFTEST_PASS=" + passed);
    }
}
