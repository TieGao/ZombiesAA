package io.github.zombiesaa.zombie;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>UFO-only</b> spawn warning sequence (task-39, corrected by task-28):
 * {@code minecraft:entity.elder_guardian.curse}, pitch 1.4, volume 1.0,
 * 5 groups × 3 sounds = 15 sounds at tick offsets
 * 0,5,10,40,45,50,80,85,90,120,125,130,160,165,170 (lead 170 ticks = 8.5 s).
 *
 * <p>Exact timings from the archived audio analysis
 * {@code verify/2026-12-20_ufo_giant_warning_audio_analysis.md} (user-provided
 * {@code Elder_Guardian_curse.ogg}, GCC-PHAT/STFT). <b>User 2026-12-21 19:28:
 * the UFO opening animation + warning are played ONLY on R10.</b> R10 starts
 * the sequence at round tick 0; with wave0 at 200 ticks the last sound is at
 * 170 and 30 ticks (1.5 s) remain silent before the airdrop. R11+ rounds keep
 * the central UFO airdrop and the static decoded dome but play no warning and
 * no opening animation ({@link #UFO_WARNING_ROUND}).</p>
 *
 * <p><b>Task-28 correction (user 2026-12-21 12:12):</b> Giant warnings are a
 * different sound set and use {@link GiantWarningSequence} (converted/cure).
 * This class no longer has any Giant start-delay/de-duplication semantics and
 * must not be used for Giant waves.</p>
 */
public final class ElderGuardianWarningSequence {
    /** Exact vanilla sound id from the audio analysis. */
    public static final String SOUND_ID = "minecraft:entity.elder_guardian.curse";
    /** Only R10 plays the UFO opening animation + this warning (user 2026-12-21 19:28). */
    public static final int UFO_WARNING_ROUND = 10;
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
     * UFO warning start ticks for a round: {@code [0]} for <b>R10 only</b> (the
     * opening animation + warning play only on the first UFO round) and an
     * empty list for every other round (including R11+ airdrop rounds). UFO-only:
     * never includes Giant triggers.
     */
    public static List<Integer> planUfoWarningStarts(final int roundNumber) {
        final List<Integer> starts = new ArrayList<>(1);
        if (roundNumber == UFO_WARNING_ROUND) {
            starts.add(UFO_START_TICK);
        }
        return List.copyOf(starts);
    }
}
