package io.github.zombiesaa.zombie;

/**
 * Giant spawn warning sound sequence — exact tick model reconstructed from an
 * in-game recording (user's other agent, 2026-12-19: 44.1 kHz capture,
 * GCC-PHAT cross-correlation with the vanilla templates, &lt;1 ms error;
 * pitch verified via OpenAL-equivalent resampling).
 *
 * <p>Before a wave that contains a Giant spawns, six
 * {@code entity.zombie_villager.converted} plays at pitch 2.0 are heard at
 * 0 / 20 / 40 / 80 / 100 / 120 ticks, then a
 * {@code entity.zombie_villager.cure} at pitch 0.5 exactly 180 ticks (9.0 s)
 * after the first sound — at the same moment the Giant spawns. Total lead is
 * therefore {@link #WARNING_LEAD_TICKS} = 180 ticks.</p>
 *
 * <p><b>Task-28 correction (user 2026-12-21 12:12):</b> the UFO warning and the
 * Giant warning are <b>not</b> the same sound set. This class is Giant-only and
 * keeps the original converted/cure sequence; the UFO warning lives in
 * {@link ElderGuardianWarningSequence}. They are scheduled independently and
 * must not replace or de-duplicate each other.</p>
 */
public final class GiantWarningSequence {
    /** Total lead time from the first warning sound to the Giant spawn (180 ticks = 9.0 s). */
    public static final int WARNING_LEAD_TICKS = 180;

    /** Sound id of the six pre-spawn plays. */
    public static final String CONVERTED_SOUND_ID = "minecraft:entity.zombie_villager.converted";
    /** Sound id of the final play at the spawn moment. */
    public static final String CURE_SOUND_ID = "minecraft:entity.zombie_villager.cure";

    /** Offsets (in ticks) of the six {@code zombie_villager.converted} plays. */
    private static final int[] CONVERTED_OFFSETS = {0, 20, 40, 80, 100, 120};

    /** Offset (in ticks) of the {@code zombie_villager.cure} play (= the spawn moment). */
    public static final int CURE_OFFSET_TICKS = 180;

    /** Pitch of the six {@code converted} plays. */
    public static final float CONVERTED_PITCH = 2.0f;

    /** Pitch of the {@code cure} play. */
    public static final float CURE_PITCH = 0.5f;

    /** Volume of every play (per-player playSound volume 1.0). */
    public static final float VOLUME = 1.0f;

    private GiantWarningSequence() {
    }

    /** Tick offsets of the six converted plays (defensive copy). */
    public static int[] convertedOffsets() {
        return CONVERTED_OFFSETS.clone();
    }

    /** Number of converted plays before the cure. */
    public static int convertedCount() {
        return CONVERTED_OFFSETS.length;
    }

    /**
     * Delay (in ticks) of the warning start relative to a wave that fires at
     * {@code waveAtTicks}: {@code waveAtTicks - 180}. Negative means the wave
     * is too early for a full warning (caller should skip it).
     */
    public static int startDelayTicks(final int waveAtTicks) {
        return waveAtTicks - WARNING_LEAD_TICKS;
    }

    /** True when a wave at {@code waveAtTicks} can carry the full 9 s warning. */
    public static boolean fits(final int waveAtTicks) {
        return startDelayTicks(waveAtTicks) >= 0;
    }
}
