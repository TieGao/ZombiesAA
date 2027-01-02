package io.github.zombiesaa.zombie;

import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.session.GameDifficulty;

/**
 * AA incoming hit budgets in HP, BEFORE difficulty, blocking and armor.
 * The round anchors are separate from the estimated damage curves. See AA_DAMAGE.md.
 * Pass these numbers to Mob AI or damage(amount, mob). Paper scales those exactly once.
 */
public final class AaDamageRules {
    private AaDamageRules() {}

    /**
     * Total attack attribute, including the intended weapon bonus. Giants use the
     * same value for their manual sweep. Other manual/ranged attacks use their
     * own delivery rules, never a second contact hit.
     */
    public static double attack(final ZombieKind kind, final int round, final String hand) {
        return switch (kind) {
            case ALIEN -> round >= 50 ? 16 : round >= 27 ? 9 : round >= 15 ? 8
                    : round >= 9 ? 7 : round >= 8 ? 6 : 5;
            case SPACE_GRUNT -> round >= 29 ? 8 : round >= 18 ? 7 : 6;
            case PIG_ZOMBIE -> 6 + ZombieRoundStats.pigZombieStrengthPower(kind, round) / 5;
            case WORM_ZOMBIE -> 3 + ZombieRoundStats.wormStrengthPower(kind, round) / 20;
            case EARTHWORM -> 3 + ZombieRoundStats.wormStrengthPower(kind, round) / 25;
            case SENTINEL -> round >= 95 ? 12 : round >= 85 ? 10.5 : round >= 75 ? 9
                    : round >= 65 ? 6 : round >= 45 ? 5 : round >= 33 ? 4.75
                    : round >= 27 ? 4.5 : round >= 16 ? 4.25 : 3.15;
            case GIANT -> 12;
            case GIANT_IRON -> 14;
            case GIANT_DIAMOND -> round >= 42 ? 18 : round >= 38 ? 21 : round >= 36 ? 18 : 16;
            case RAINBOW_GIANT -> "DIAMOND_SWORD".equals(hand) ? 26 : 23;
            case THE_OLD_ONE -> "PAPER".equals(hand) ? EndgameRules.PAPER_OLD_ONE_ATTACK
                    : "DIAMOND_AXE".equals(hand) ? 20 : 18;
            case ZOMBIE_WOLF -> late(round, 61, 9, 10, 11, 12);
            case BLAZE -> 6;
            case FIRE_LORD -> late(round, 65, 15, 17, 19, 21);
            case MOLTEN_ZOMBIE -> late(round, 65, 13, 15, 17, 19);
            case DA_BOMB -> late(round, 66, 8, 9, 10, 11);
            case GUARDIAN_ZOMBIE -> round >= 99 ? 13 : 11;
            case HEROBRINE -> 22;
            case HEROBRINE_MINION -> 14;
            case INVISIBLE_ZOMBIE -> 11;
            case EYE_HUNTER, SPACE_BLASTER, MINI_SPACE_BLASTER, RAINBOW_ZOMBIE, CLOWN,
                    CHAGLUGLU, GHAST, CHARGED_CREEPER, IRON_GOLEM, BLOB, MAGMA_BLOB,
                    MEGA_BLOB, MEGA_MAGMA, WORLD_ENDER -> 0;
        };
    }

    private static double late(final int round, final int start, final double first,
                               final double second, final double third, final double fourth) {
        final int offset = round - start;
        return offset >= 30 ? fourth : offset >= 20 ? third : offset >= 10 ? second : first;
    }

    public static double bolt(final ZombieKind kind, final int round) {
        return switch (kind) {
            case RAINBOW_ZOMBIE -> round >= 49 ? 5 : round >= 38 ? 4.25
                    : round >= 36 ? 4.5 : round >= 28 ? 4.25 : 3;
            case SPACE_BLASTER -> round >= 55 ? 10 : round >= 49 ? 7 : 5;
            case MINI_SPACE_BLASTER -> 12;
            case GUARDIAN_ZOMBIE -> round >= 99 ? 10 : 8;
            default -> throw new IllegalArgumentException("No AA bolt for " + kind);
        };
    }

    /** Real non-critical arrows retain velocity-based impact and Paper difficulty scaling. */
    public static double arrowCoefficient(final int round, final double distance) {
        final double max = round >= 79 ? 3 : round >= 51 ? 2.5 : 2;
        return max * Math.max(0.6, RangedVolleyRules.eyeHunterChargeFactor(distance));
    }

    /**
     * A tagged small fireball is the exception: the plugin replaces BASE after
     * vanilla difficulty has already been applied to the original projectile.
     */
    public static double blazeImpact(final GameDifficulty difficulty) {
        final double normal = FireballRules.blazeFireballDamage();
        return switch (difficulty) {
            case EZ -> Math.min(normal, normal / 2 + 1);
            case NORMAL -> normal;
            case RIP -> normal * 1.5;
        };
    }

    public static double creeper(final int round, final GameDifficulty difficulty, final double distance) {
        final double radius = FireballRules.CREEPER_EXPLOSION_RADIUS;
        if (!FireballRules.withinRadius(distance, radius)) {
            return 0;
        }
        final double centre = round >= 93 ? 54 : round >= 83 ? 50 : round >= 73 ? 46 : 42;
        final double standard = centre + (6 - centre) * distance / radius;
        // Only the inner two blocks receive the RIP bonus. At point blank the
        // existing lethal centre survives; the outer ring scales like Normal.
        if (difficulty != GameDifficulty.RIP || distance >= 2) {
            return standard;
        }
        final double proximity = 1 - distance / 2;
        return standard + (FireballRules.CREEPER_RIP_MAX_DAMAGE - centre) * proximity * proximity;
    }

    public static double ghast(final double distance) {
        return FireballRules.ghastFireballDamage(distance) * 0.8;
    }

    public static double cube(final ZombieKind kind, final int round, final int size,
                              final boolean chain, final boolean fixed) {
        if (fixed) {
            return CubeSplitRules.MAGMA_CUBE_MELEE_DAMAGE;
        }
        return switch (kind) {
            case MEGA_BLOB -> round >= 56 ? 3 : 2;
            case MEGA_MAGMA -> round >= 57 ? 4 : 3;
            case BLOB -> chain ? 2 : CubeSplitRules.growthAttackDamage(kind, size)
                    * (round >= 47 ? 2 : round >= 18 ? 1.5 : 1);
            case MAGMA_BLOB -> chain ? 3 : CubeSplitRules.growthAttackDamage(kind, size)
                    * (round >= 91 ? 2 : round >= 81 ? 1.6 : round >= 71 ? 1.3 : round >= 47 ? 1.1 : 1);
            default -> throw new IllegalArgumentException("Not an AA cube: " + kind);
        };
    }
}
