package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

/**
 * Pure combat-stance rules for the zombie families whose attacks are purely
 * ranged: Rainbow Zombie, Space Blaster / Mini Space Blaster and Clown.
 *
 * <p>2026-12-22 user: these ranged zombies must no longer acquire melee
 * targets. They stand at range and shoot, and only chase when no target is in
 * their ranged attack range. The actual movement/attack wiring lives in
 * {@link ZombieManager}; this class is the single source of truth for which
 * kinds take part and what their effective ranges are.</p>
 *
 * <p>{@link ZombieKind#ranged()} cannot be used for this rule: it also marks
 * Eye Hunter, Ghast, Blaze and Guardian Zombie, which keep their own separate
 * target/attack behaviour. Those kinds and Chagluglu are deliberately excluded
 * here.</p>
 */
public final class RangedCombatRules {
    private RangedCombatRules() {
    }

    /**
     * True for Rainbow Zombie, both Space Blaster variants and Clown — the
     * ranged-only kinds that hold position instead of melee-targeting the
     * player.
     */
    public static boolean isRangedShooter(final ZombieKind kind) {
        return kind == ZombieKind.RAINBOW_ZOMBIE
                || SpaceBlasterRules.isSpaceBlaster(kind)
                || kind == ZombieKind.CLOWN;
    }

    /**
     * Ranged attack / target-acquisition range in blocks for {@code kind}:
     * Rainbow Zombie 12, Space Blaster and Mini Space Blaster 16, Clown 14.
     * Returns 0 for every other kind (and for null), which callers treat as
     * "not a ranged shooter".
     */
    public static double attackRange(final ZombieKind kind) {
        if (kind == ZombieKind.RAINBOW_ZOMBIE) {
            return RangedVolleyRules.MAX_TARGET_DISTANCE;
        }
        if (SpaceBlasterRules.isSpaceBlaster(kind)) {
            return SpaceBlasterRules.MAX_TARGET_DISTANCE;
        }
        if (kind == ZombieKind.CLOWN) {
            return SpecialMobRules.CLOWN_THROW_RANGE;
        }
        return 0.0;
    }

    /**
     * True when {@code kind} is a ranged shooter and {@code distanceSquared}
     * is a finite non-negative distance inside its inclusive attack range.
     */
    public static boolean inAttackRange(final ZombieKind kind, final double distanceSquared) {
        final double range = attackRange(kind);
        return range > 0.0 && Double.isFinite(distanceSquared)
                && distanceSquared >= 0.0 && distanceSquared <= range * range;
    }
}
