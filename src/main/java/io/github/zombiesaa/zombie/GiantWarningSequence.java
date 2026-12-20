package io.github.zombiesaa.zombie;

/**
 * Compatibility facade for the old Giant-only warning helper (task-39,
 * 2026-12-21). Giant warnings now use the shared
 * {@link ElderGuardianWarningSequence}: fifteen
 * {@code minecraft:entity.elder_guardian.curse} sounds at tick offsets
 * 0..170, pitch 1.4, volume 1.0. The old six converted plays / cure play and
 * their constants are removed deliberately.
 *
 * @deprecated use {@link ElderGuardianWarningSequence} directly for both UFO
 *             and Giant warnings.
 */
@Deprecated
public final class GiantWarningSequence {
    /** Shared warning lead: 170 ticks (see {@link ElderGuardianWarningSequence#LEAD_TICKS}). */
    public static final int WARNING_LEAD_TICKS = ElderGuardianWarningSequence.LEAD_TICKS;
    /** Shared warning pitch: 1.4. */
    public static final float PITCH = ElderGuardianWarningSequence.PITCH;
    /** Shared warning volume: 1.0. */
    public static final float VOLUME = ElderGuardianWarningSequence.VOLUME;

    private GiantWarningSequence() {
    }

    /** Shared 15-sound offsets; facade for {@link ElderGuardianWarningSequence#offsets()}. */
    public static int[] warningOffsets() {
        return ElderGuardianWarningSequence.offsets();
    }

    /**
     * Giant start delay: {@code max(0, waveAtTicks - 170)}; facade for
     * {@link ElderGuardianWarningSequence#giantStartDelayTicks(int)}.
     */
    public static int startDelayTicks(final int waveAtTicks) {
        return ElderGuardianWarningSequence.giantStartDelayTicks(waveAtTicks);
    }
}
