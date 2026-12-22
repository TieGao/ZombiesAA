package io.github.zombiesaa.zombie;

/**
 * Pure-JDK rules for the 2026-12-22 Slime / MagmaCube ground-walk rewrite.
 *
 * <p>User feedback: "完全重写史莱姆和岩浆怪走路系统 应当类似僵尸 在xy移动
 * 不可跳跃 可上一格台阶". The runtime side of this rule set lives in
 * {@link CubeGroundMovement}: every cube kind is converted from the vanilla
 * hop-only {@code CubeMobMoveControl} to the ordinary ground
 * {@code MoveControl} a Zombie uses, keeps AI/aware enabled so
 * {@code PathNavigation} works, and gets a 1.0 step-height attribute so a
 * single-block terrace can be walked up without jumping.</p>
 *
 * <p>Kept free of Bukkit types so the policy can be asserted by the plain
 * JUnit-style self-tests. {@link ZombieRoundStats#isStationaryKind} kinds
 * (Mega Blob) are still cubes but are intentionally not path-driven — they
 * keep their stationary arena-centre role.</p>
 */
public final class CubeGroundRules {
    /** Step height given to every Slime / MagmaCube (one full block, no more). */
    public static final double STEP_HEIGHT = 1.0;

    /** Cubes never jump: {@code EntityJumpEvent} is cancelled for every cube kind. */
    public static final boolean JUMP_ALLOWED = false;

    /** Speed modifier passed to {@code Pathfinder#moveTo}; attribute speed carries the per-kind value. */
    public static final double PATH_SPEED_MODIFIER = 1.0;

    /** Navigation refresh cadence, identical to the ordinary-zombie lane in maintainZombies(). */
    public static final long PATH_REFRESH_MILLIS = 500L;

    private CubeGroundRules() {
    }

    /** The four cube-mob kinds (all use the Slime/MagmaCube block-footprint checks). */
    public static boolean isCubeKind(final ZombieKind kind) {
        return kind == ZombieKind.BLOB || kind == ZombieKind.MAGMA_BLOB
                || kind == ZombieKind.MEGA_BLOB || kind == ZombieKind.MEGA_MAGMA;
    }

    /**
     * True when this cube kind should be driven by the zombie-style ground
     * pathfinder. Mega Blob is stationary (arena-centre king) and excluded;
     * every other cube (including the 12-block Mega Magma) walks.
     */
    public static boolean walksLikeZombie(final ZombieKind kind) {
        return isCubeKind(kind) && !ZombieRoundStats.isStationaryKind(kind);
    }
}
