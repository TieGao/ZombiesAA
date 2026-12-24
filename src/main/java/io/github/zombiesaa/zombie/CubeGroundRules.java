package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

/**
 * Pure-JDK rules for the 2026-12-22 Slime / MagmaCube ground-walk rewrite.
 *
 * <p>User feedback: "完全重写史莱姆和岩浆怪走路系统 应当类似僵尸 在xy移动
 * 不可跳跃 可上一格台阶". The runtime side of this rule set lives in
 * {@link CubeGroundMovement}: every cube kind is converted from the vanilla
 * hop-only {@code CubeMobMoveControl} to the ordinary ground
 * {@code MoveControl} a Zombie uses, keeps AI/aware enabled so
 * {@code PathNavigation} works, and uses the <b>same step height as a
 * zombie</b> ({@link #STEP_HEIGHT}).</p>
 *
 * <p><b>2026-12-22 follow-up ("史莱姆/岩浆怪移动上台阶时会瞬移 而正确的应当为
 * 僵尸正常走路那样走上去"):</b> the first rewrite gave cubes a 1.0 step height,
 * which let vanilla {@code Entity#collide} auto-step a full block in a single
 * tick — an instant Y snap ("teleport"). A zombie keeps the vanilla default
 * 0.6 step height: slabs are auto-stepped, and a full one-block ledge makes the
 * ordinary {@code MoveControl} ask {@code JumpControl} for a short hop
 * ({@link #STEP_UP_JUMP_POWER} = vanilla 0.42) that carries the mob up over a
 * few ticks. Cubes now do exactly that: no snap, no hop-walking on flat ground;
 * the only vertical motion is the same step-up hop a zombie performs.</p>
 *
 * <p>Kept free of Bukkit types so the policy can be asserted by the plain
 * JUnit-style self-tests. {@link ZombieRoundStats#isStationaryKind} kinds
 * (Mega Blob) are still cubes but are intentionally not path-driven — they
 * keep their stationary arena-centre role.</p>
 */
public final class CubeGroundRules {
    /**
     * Step height given to every Slime / MagmaCube: the vanilla default
     * ({@code Attributes.STEP_HEIGHT} = 0.6) that a Zombie uses. Keeps the
     * instant auto-step below one full block only; a one-block ledge is
     * climbed with {@link #STEP_UP_JUMP_POWER} instead of an instant snap.
     */
    public static final double STEP_HEIGHT = 0.6;

    /**
     * Upward velocity of the zombie-style step-up hop (vanilla jump strength
     * 0.42). {@code MoveControl} only requests a jump when the path rises more
     * than {@link #STEP_HEIGHT}; flat-ground walking never jumps, and the
     * MagmaCube's own size-scaled vanilla jump (0.42 + 0.1×Size) is replaced
     * by this flat zombie value so big cubes do not launch themselves.
     */
    public static final double STEP_UP_JUMP_POWER = 0.42;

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
