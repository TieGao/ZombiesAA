package io.github.zombiesaa.zombie;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Shared UFO / Giant spawn warning sequence (task-39, 2026-12-21).
 *
 * <p>Exact timings from the archived audio analysis
 * {@code verify/2026-12-20_ufo_giant_warning_audio_analysis.md} (user-provided
 * {@code Elder_Guardian_curse.ogg}, GCC-PHAT/STFT):</p>
 * <ul>
 *   <li>sound: {@code minecraft:entity.elder_guardian.curse};</li>
 *   <li>pitch 1.4, volume 1.0;</li>
 *   <li>5 groups × 3 sounds = 15 sounds;</li>
 *   <li>group starts 0 / 40 / 80 / 120 / 160 ticks; offsets inside a group
 *       0 / 5 / 10 ticks;</li>
 *   <li>all ticks: 0,5,10,40,45,50,80,85,90,120,125,130,160,165,170;</li>
 *   <li>total sequence from first to last sound = 170 ticks (8.5 s).</li>
 * </ul>
 *
 * <p>UFO (R10+) starts at round tick 0; with wave0 at 200 ticks, the last sound
 * is at 170 and 30 ticks (1.5 s) remain silent before wave0 spawns. Giant
 * warnings use the same sequence: {@code startDelay = max(0, waveAtTicks - 170)}
 * (the last sound lands on the Giant wave whenever the wave is at least 170
 * ticks into the round). {@link #planWarningStarts(boolean, int...)} applies
 * the shared-sequence de-duplication so UFO and Giant warnings in one round
 * never overlap / spam twice.</p>
 */
public final class ElderGuardianWarningSequence {
    /** Exact vanilla sound id from the audio analysis. */
    public static final String SOUND_ID = "minecraft:entity.elder_guardian.curse";
    /** Pitch 1.4 (1.40 had highest NCC among 1.39/1.40/1.41). */
    public static final float PITCH = 1.4f;
    /** Volume 1.0. */
    public static final float VOLUME = 1.0f;
    /** Total lead from first sound to last sound: 170 ticks = 8.5 s. */
    public static final int LEAD_TICKS = 170;
    /** Group starts in ticks: 0 / 40 / 80 / 120 / 160. */
    public static final int[] GROUP_START_TICKS = {0, 40, 80, 120, 160};
    /** Offsets inside each group: 0 / 5 / 10 ticks. */
    public static final int[] SUB_OFFSETS = {0, 5, 10};
    /** Five groups × three sounds = fifteen sounds. */
    public static final int TOTAL_SOUNDS = GROUP_START_TICKS.length * SUB_OFFSETS.length;
    /** UFO warning starts at round tick 0 (R10: sounds 0..170, wave0 at 200). */
    public static final int UFO_START_TICK = 0;
    /** Silence between the last UFO warning sound (170) and R10 wave0 (200). */
    public static final int UFO_SILENCE_BEFORE_WAVE_TICKS = 200 - LEAD_TICKS;

    private static final int[] SOUND_OFFSETS = buildOffsets();

    private ElderGuardianWarningSequence() {
    }

    private static int[] buildOffsets() {
        final int[] offsets = new int[TOTAL_SOUNDS];
        int index = 0;
        for (final int groupStart : GROUP_START_TICKS) {
            for (final int sub : SUB_OFFSETS) {
                offsets[index++] = groupStart + sub;
            }
        }
        return offsets;
    }

    /** All 15 sound ticks in order: 0,5,10,...,160,165,170. */
    public static int[] offsets() {
        return SOUND_OFFSETS.clone();
    }

    /** Group start ticks (defensive copy): 0/40/80/120/160. */
    public static int[] groupStartTicks() {
        return GROUP_START_TICKS.clone();
    }

    /** Sub-offsets inside each group (defensive copy): 0/5/10. */
    public static int[] subOffsets() {
        return SUB_OFFSETS.clone();
    }

    /** Number of sounds in one sequence (15). */
    public static int soundCount() {
        return SOUND_OFFSETS.length;
    }

    /**
     * Giant warning start delay for a Giant wave at {@code waveAtTicks}:
     * {@code max(0, waveAtTicks - 170)}. A wave before 170 ticks starts its
     * warning at round tick 0 (per task-39 clarification), never negative.
     */
    public static int giantStartDelayTicks(final int waveAtTicks) {
        return Math.max(0, waveAtTicks - LEAD_TICKS);
    }

    /**
     * True when two inclusive warning windows {@code [start, start+170]} share
     * at least one tick. Used to de-duplicate UFO / Giant warnings per round.
     */
    public static boolean overlaps(final int startA, final int startB) {
        return startA <= startB
                ? startB <= startA + LEAD_TICKS
                : startA <= startB + LEAD_TICKS;
    }

    /**
     * Plans the shared warning starts for one round. UFO warning (R10+) is
     * always first at tick 0. Giant triggers are considered in ascending
     * wave time order; each proposes {@link #giantStartDelayTicks(int)} and is
     * skipped when its window overlaps an already chosen warning, so UFO and
     * Giant never play overlapping/duplicate sequences in the same round.
     *
     * @param ufoWarning true for R10+ rounds (UFO warning at tick 0)
     * @param giantWaveAtTicks wave-at values in ticks for waves containing a Giant kind
     * @return immutable ascending list of warning start ticks (possibly empty)
     */
    public static List<Integer> planWarningStarts(final boolean ufoWarning,
                                                   final int... giantWaveAtTicks) {
        final List<Integer> starts = new ArrayList<>();
        if (ufoWarning) {
            starts.add(UFO_START_TICK);
        }
        if (giantWaveAtTicks != null && giantWaveAtTicks.length > 0) {
            final int[] triggers = giantWaveAtTicks.clone();
            Arrays.sort(triggers);
            for (final int waveAtTicks : triggers) {
                final int proposed = giantStartDelayTicks(waveAtTicks);
                boolean clash = false;
                for (final int existing : starts) {
                    if (overlaps(existing, proposed)) {
                        clash = true;
                        break;
                    }
                }
                if (!clash) {
                    starts.add(proposed);
                }
            }
        }
        Collections.sort(starts);
        return List.copyOf(starts);
    }
}
