package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

/**
 * Pure routing rule for the R10+ central-UFO airdrop (task-39, 2026-12-21;
 * replaces the short-lived R12+ Sentinel-only rule).
 *
 * <p>Lead-confirmed / task-board rule:</p>
 * <ul>
 *   <li>{@link #FROM_ROUND} = 10: from round 10 onward the central UFO opens
 *       every round.</li>
 *   <li><b>wave0 of every R10+ round is airdropped as a whole wave of ordinary
 *       ground monsters</b>, using the existing wave's kinds and counts
 *       unchanged (no extra squad, no multiplier). Later waves spawn normally.
 *       Stationary/special-spawn kinds keep their existing special spawn path
 *       (Ghast/Blaze ring points, Mega kings centre, R101 World Ender fixed
 *       midfield carpet) — they are not ordinary falling monsters and are not
 *       re-routed here.</li>
 *   <li>{@link ZombieKind#SENTINEL} never spawns at a window: Sentinel is
 *       always delivered by the UFO regardless of round or wave index (tofix3:
 *       "不会在窗户里生成，只会在 UFO 里生成").</li>
 *   <li>No new counts/positions are invented here: the runtime keeps the
 *       existing wave counts and the existing {@code pickUfoLandingSpot}
 *       landing-column rule; a failed drop falls back with the existing
 *       remaining-count compensation semantics.</li>
 * </ul>
 */
public final class UfoDropRules {
    /** First round with the central UFO / ordinary airdrop: archive R10. */
    public static final int FROM_ROUND = 10;
    /** The only wave index whose whole ordinary composition is airdropped in R10+ rounds. */
    public static final int DROP_WAVE_INDEX = 0;

    private UfoDropRules() {
    }

    /** True for rounds where the central UFO is active (R10+). */
    public static boolean isDropRound(final int roundNumber) {
        return roundNumber >= FROM_ROUND;
    }

    /** True for the whole-wave ordinary airdrop wave: R10+ and wave index 0. */
    public static boolean isDropWave(final int roundNumber, final int waveIndex) {
        return isDropRound(roundNumber) && waveIndex == DROP_WAVE_INDEX;
    }

    /**
     * Kinds that must always be delivered by the UFO and must never use a
     * window spawn: only Sentinel (tofix3). Ordinary wave0 kinds are handled by
     * {@link #shouldAirdrop(int, int, ZombieKind)} through {@link #isDropWave}.
     */
    public static boolean isAirdropKind(final ZombieKind kind) {
        return kind == ZombieKind.SENTINEL;
    }

    /**
     * True when a zombie of {@code kind} in {@code waveIndex} of
     * {@code roundNumber} must be spawned by {@code spawnUfoDropZombie}:
     * <ul>
     *   <li>Sentinel: always (never a window spawn);</li>
     *   <li>any other kind: only the whole first wave (wave0) of R10+ rounds;</li>
     *   <li>all other waves of R10+ and all rounds before R10: false
     *       (normal window/street spawning).</li>
     * </ul>
     */
    public static boolean shouldAirdrop(final int roundNumber, final int waveIndex,
                                        final ZombieKind kind) {
        if (kind == null) {
            return false;
        }
        if (isAirdropKind(kind)) {
            return true;
        }
        final boolean fixedSpecialSpawn = isFixedSpawnKind(kind);
        return isDropWave(roundNumber, waveIndex) && !fixedSpecialSpawn;
    }

    /**
     * Kinds with their own dedicated spawn path that must never be rerouted
     * through the whole-wave UFO airdrop: Ghast (fixed ring points), Blaze
     * (street points; still mobile after task-21), the two Mega kings (arena
     * centre), the R101 World Ender (fixed midfield carpet), and — as of
     * 2026-12-22 user rule — <b>every Giant and every cube mob</b> (fixed
     * street points; Giants have no UFO airdrop at all and slimes must not be
     * dropped onto the UFO dome). This list is intentionally independent of
     * {@code ZombieRoundStats.isStationaryKind} because Blaze is no longer
     * stationary but still keeps its own spawn.
     */
    public static boolean isFixedSpawnKind(final ZombieKind kind) {
        return kind == ZombieKind.GHAST || kind == ZombieKind.BLAZE
                || kind == ZombieKind.MEGA_BLOB || kind == ZombieKind.MEGA_MAGMA
                || kind == ZombieKind.WORLD_ENDER || kind == ZombieKind.HEROBRINE
                || kind == ZombieKind.GIANT || kind == ZombieKind.GIANT_IRON
                || kind == ZombieKind.GIANT_DIAMOND || kind == ZombieKind.RAINBOW_GIANT
                || kind == ZombieKind.BLOB || kind == ZombieKind.MAGMA_BLOB;
    }
}
