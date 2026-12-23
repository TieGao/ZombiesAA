package io.github.zombiesaa.runtime.state;

/**
 * Future data shape for session lifecycle flags, timers and timing config
 * (R3-02).
 *
 * <p><b>Not wired yet.</b> No production class reads or writes this holder in
 * P3; the same-named fields of {@code GameRuntimeBase} remain the only live
 * state. Scheduler tasks ({@code countdownTask}, {@code gameOverTask},
 * {@code roundTask}, ...) stay in the Bukkit layer and are not part of this
 * holder.</p>
 *
 * <p>Source mapping: {@code countdownLeft}, {@code countdownSeconds},
 * {@code roundGapSeconds}, {@code gameOverDelaySeconds}, {@code cleaningUp},
 * {@code roundTransitionPending}, {@code roundStartedAtMillis},
 * {@code roundsClockStartedAtMillis} &lt;- the same-named fields of
 * {@code GameRuntimeBase} (defaults match: 0 / 30 / 3 / 3 / false / false /
 * 0 / 0).</p>
 *
 * <p>Invariants: counters, durations and wall-clock timestamps are
 * {@code >= 0}; {@code 0} for a timestamp means "not running". The three
 * configured durations ({@code countdownSeconds}, {@code roundGapSeconds},
 * {@code gameOverDelaySeconds}) are config-backed and preserved by
 * {@link #resetForNewSession()}; only transient flags/timers reset.</p>
 */
public final class LifecycleState {

    private int countdownLeft;
    private int countdownSeconds = 30;
    private int roundGapSeconds = 3;
    private int gameOverDelaySeconds = 3;
    private boolean cleaningUp;
    private boolean roundTransitionPending;
    private long roundStartedAtMillis;
    private long roundsClockStartedAtMillis;

    public int getCountdownLeft() {
        return countdownLeft;
    }

    /** @throws IllegalArgumentException if {@code countdownLeft} is negative */
    public void setCountdownLeft(final int countdownLeft) {
        this.countdownLeft = requireNonNegative(countdownLeft, "countdownLeft");
    }

    public int getCountdownSeconds() {
        return countdownSeconds;
    }

    /** @throws IllegalArgumentException if {@code countdownSeconds} is negative */
    public void setCountdownSeconds(final int countdownSeconds) {
        this.countdownSeconds = requireNonNegative(countdownSeconds, "countdownSeconds");
    }

    public int getRoundGapSeconds() {
        return roundGapSeconds;
    }

    /** @throws IllegalArgumentException if {@code roundGapSeconds} is negative */
    public void setRoundGapSeconds(final int roundGapSeconds) {
        this.roundGapSeconds = requireNonNegative(roundGapSeconds, "roundGapSeconds");
    }

    public int getGameOverDelaySeconds() {
        return gameOverDelaySeconds;
    }

    /** @throws IllegalArgumentException if {@code gameOverDelaySeconds} is negative */
    public void setGameOverDelaySeconds(final int gameOverDelaySeconds) {
        this.gameOverDelaySeconds = requireNonNegative(gameOverDelaySeconds, "gameOverDelaySeconds");
    }

    public boolean isCleaningUp() {
        return cleaningUp;
    }

    public void setCleaningUp(final boolean cleaningUp) {
        this.cleaningUp = cleaningUp;
    }

    public boolean isRoundTransitionPending() {
        return roundTransitionPending;
    }

    public void setRoundTransitionPending(final boolean roundTransitionPending) {
        this.roundTransitionPending = roundTransitionPending;
    }

    public long getRoundStartedAtMillis() {
        return roundStartedAtMillis;
    }

    /** @throws IllegalArgumentException if {@code roundStartedAtMillis} is negative */
    public void setRoundStartedAtMillis(final long roundStartedAtMillis) {
        this.roundStartedAtMillis = requireNonNegative(roundStartedAtMillis, "roundStartedAtMillis");
    }

    public long getRoundsClockStartedAtMillis() {
        return roundsClockStartedAtMillis;
    }

    /** @throws IllegalArgumentException if {@code roundsClockStartedAtMillis} is negative */
    public void setRoundsClockStartedAtMillis(final long roundsClockStartedAtMillis) {
        this.roundsClockStartedAtMillis = requireNonNegative(roundsClockStartedAtMillis, "roundsClockStartedAtMillis");
    }

    /** Whether the cumulative rounds clock is running ({@code roundsClockStartedAtMillis > 0}). */
    public boolean isRoundsClockRunning() {
        return roundsClockStartedAtMillis > 0L;
    }

    /**
     * Resets transient lifecycle state for a new session: countdown left,
     * clearing/transition flags and both round timestamps. Configured durations
     * ({@code countdownSeconds}, {@code roundGapSeconds},
     * {@code gameOverDelaySeconds}) are deliberately preserved.
     */
    public void resetForNewSession() {
        countdownLeft = 0;
        cleaningUp = false;
        roundTransitionPending = false;
        roundStartedAtMillis = 0L;
        roundsClockStartedAtMillis = 0L;
    }

    private static int requireNonNegative(final int value, final String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be >= 0, got " + value);
        }
        return value;
    }

    private static long requireNonNegative(final long value, final String name) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be >= 0, got " + value);
        }
        return value;
    }
}
