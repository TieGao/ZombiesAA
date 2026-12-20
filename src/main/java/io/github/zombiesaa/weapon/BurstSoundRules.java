package io.github.zombiesaa.weapon;

/**
 * Pure presentation rules for the follow-up rounds of a multi-round burst
 * (Ultimate Pistol's two shots, Rainbow Rifle's 3-4 shot burst).
 *
 * <p><b>2026-12-20 10:53 user feedback:</b> "手枪超进化后 二连发应当有两次音效
 * 实机听感只有一次". Root cause: every follow-up round used to be played at
 * {@code volumeScale = 0.62} with the same random pitch range as the first
 * shot, one server tick (50 ms) after it — two nearly identical transients that
 * the ear merges into a single bang. The burst now spaces its rounds
 * {@code 2} ticks apart (100 ms, see {@code GameRuntimeBase.MULTI_SHOT_BURST_TICKS})
 * and plays each follow-up at full volume with a slightly lower, monotonically
 * decreasing pitch, so every round is heard as its own shot.
 *
 * <p>{@code shotIndex} is 1-based (the first round is played by the regular
 * fire path, not by these helpers). Values are {@code [remake]} — the original
 * AA only documents "two shots per trigger pull"; nothing about volume/pitch
 * was published.
 */
public final class BurstSoundRules {
    /** Volume scale of every follow-up round (full volume so it never hides under the first shot). */
    public static final float FOLLOW_UP_VOLUME = 1.0f;

    /** Pitch scale of the first follow-up round, relative to the family's normal shot pitch. */
    public static final float FOLLOW_UP_PITCH_STEP = 0.10f;

    /** Lowest pitch scale a follow-up round may use (keeps the sound from getting absurdly deep). */
    public static final float MIN_FOLLOW_UP_PITCH = 0.60f;

    private BurstSoundRules() {
    }

    /**
     * Volume scale for follow-up round {@code shotIndex} (1 = first follow-up,
     * i.e. the second bullet). Always {@link #FOLLOW_UP_VOLUME}; non-positive
     * indices are treated as the first round (1.0).
     */
    public static float burstVolumeScale(final int shotIndex) {
        return shotIndex <= 0 ? 1.0f : FOLLOW_UP_VOLUME;
    }

    /**
     * Pitch scale for follow-up round {@code shotIndex}: {@code 1 - 0.10 ×
     * (shotIndex - 1)} floored at {@link #MIN_FOLLOW_UP_PITCH}. So the 2nd
     * bullet plays at 1.00, the 3rd at 0.90, the 4th at 0.80 and the 5th at
     * 0.70 (below that the 0.60 floor applies). Monotonically non-increasing; a
     * non-positive index returns 1.0 (the first round's own pitch).
     */
    public static float burstPitchScale(final int shotIndex) {
        if (shotIndex <= 0) {
            return 1.0f;
        }
        final float scale = 1.0f - FOLLOW_UP_PITCH_STEP * (shotIndex - 1);
        return Math.max(MIN_FOLLOW_UP_PITCH, scale);
    }
}
