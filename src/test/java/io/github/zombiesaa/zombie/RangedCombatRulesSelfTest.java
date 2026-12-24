package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

/**
 * Dependency-free self-test for {@link RangedCombatRules}: exactly the four
 * ranged-shooter kinds participate, each uses its existing ranged attack
 * range, and the range boundary is inclusive.
 */
public final class RangedCombatRulesSelfTest {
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

    public static void main(final String[] args) {
        check(RangedCombatRules.isRangedShooter(ZombieKind.RAINBOW_ZOMBIE),
                "Rainbow Zombie is a ranged shooter");
        check(RangedCombatRules.isRangedShooter(ZombieKind.SPACE_BLASTER),
                "Space Blaster is a ranged shooter");
        check(RangedCombatRules.isRangedShooter(ZombieKind.MINI_SPACE_BLASTER),
                "Mini Space Blaster shares the Space Blaster ranged stance");
        check(RangedCombatRules.isRangedShooter(ZombieKind.CLOWN),
                "Clown is a ranged shooter");

        for (final ZombieKind other : ZombieKind.values()) {
            if (other == ZombieKind.RAINBOW_ZOMBIE || other == ZombieKind.SPACE_BLASTER
                    || other == ZombieKind.MINI_SPACE_BLASTER || other == ZombieKind.CLOWN) {
                continue;
            }
            check(!RangedCombatRules.isRangedShooter(other),
                    other.id() + " is not a hold-range shooter");
        }
        check(!RangedCombatRules.isRangedShooter(null), "null is not a ranged shooter");

        // Explicitly pin the other ranged() kinds: the enum flag is broader
        // than this user-defined ranged-only rule and must not drive it.
        check(!RangedCombatRules.isRangedShooter(ZombieKind.EYE_HUNTER)
                        && !RangedCombatRules.isRangedShooter(ZombieKind.GHAST)
                        && !RangedCombatRules.isRangedShooter(ZombieKind.BLAZE)
                        && !RangedCombatRules.isRangedShooter(ZombieKind.GUARDIAN_ZOMBIE)
                        && !RangedCombatRules.isRangedShooter(ZombieKind.CHAGLUGLU),
                "other ranged()/caster kinds are excluded from the ranged-hold rule");

        eq(12.0, RangedCombatRules.attackRange(ZombieKind.RAINBOW_ZOMBIE),
                "Rainbow Zombie range uses RangedVolleyRules");
        eq(16.0, RangedCombatRules.attackRange(ZombieKind.SPACE_BLASTER),
                "Space Blaster range uses SpaceBlasterRules");
        eq(16.0, RangedCombatRules.attackRange(ZombieKind.MINI_SPACE_BLASTER),
                "Mini Space Blaster shares the 16-block range");
        eq(14.0, RangedCombatRules.attackRange(ZombieKind.CLOWN),
                "Clown range uses SpecialMobRules throw range");
        eq(0.0, RangedCombatRules.attackRange(ZombieKind.ALIEN), "non-shooter range is 0");
        eq(0.0, RangedCombatRules.attackRange(null), "null range is 0");

        check(RangedCombatRules.inAttackRange(ZombieKind.RAINBOW_ZOMBIE, 0.0),
                "Rainbow range includes point blank");
        check(RangedCombatRules.inAttackRange(ZombieKind.RAINBOW_ZOMBIE, 144.0),
                "Rainbow range includes exactly 12 blocks");
        check(!RangedCombatRules.inAttackRange(ZombieKind.RAINBOW_ZOMBIE, 144.0001),
                "Rainbow range excludes anything beyond 12 blocks");
        check(RangedCombatRules.inAttackRange(ZombieKind.SPACE_BLASTER, 256.0),
                "Space Blaster range includes exactly 16 blocks");
        check(!RangedCombatRules.inAttackRange(ZombieKind.MINI_SPACE_BLASTER, 256.0001),
                "Mini Space Blaster excludes anything beyond 16 blocks");
        check(RangedCombatRules.inAttackRange(ZombieKind.CLOWN, 196.0),
                "Clown range includes exactly 14 blocks");
        check(!RangedCombatRules.inAttackRange(ZombieKind.CLOWN, 196.0001),
                "Clown range excludes anything beyond 14 blocks");
        check(!RangedCombatRules.inAttackRange(ZombieKind.ALIEN, 0.0),
                "non-shooters never satisfy the ranged range predicate");
        check(!RangedCombatRules.inAttackRange(null, 0.0), "null never satisfies the range predicate");
        check(!RangedCombatRules.inAttackRange(ZombieKind.CLOWN, -0.1)
                        && !RangedCombatRules.inAttackRange(ZombieKind.CLOWN, Double.NaN)
                        && !RangedCombatRules.inAttackRange(ZombieKind.CLOWN, Double.POSITIVE_INFINITY),
                "invalid distances are outside every ranged attack range");

        System.out.println("RANGED_COMBAT_SELFTEST_PASS=" + passed);
    }
}
