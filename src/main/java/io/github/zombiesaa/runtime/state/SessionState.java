package io.github.zombiesaa.runtime.state;

import java.util.Locale;
import java.util.Objects;

/**
 * Future data shape for session identity (R3-02).
 *
 * <p><b>Not wired yet.</b> No production class reads or writes this holder in
 * P3. {@code GameSession} remains the single authority for map id, phase,
 * round and difficulty; this holder is only the pure-JDK projection shape a
 * later phase may fill (never a second authority — do not mutate it
 * independently of {@code GameSession}).</p>
 *
 * <p>Source mapping: {@code mapId <- GameSession.getMapId()},
 * {@code sessionId <- GameSession.getId().toString()},
 * {@code phase <- GameSession.getPhase()},
 * {@code round <- GameSession.getRound()},
 * {@code difficulty <- GameSession.getDifficulty().getId()}.</p>
 *
 * <p>Invariants: no field is ever {@code null}; blank {@code sessionId} means
 * no active session; {@code round >= 0}; {@code phase} is one of
 * {@code ""} (none), {@code COUNTDOWN}, {@code RUNNING}, {@code GAME_OVER};
 * {@code difficulty} is one of {@code ""} (unset), {@code ez},
 * {@code normal}, {@code rip}. String values are used instead of importing
 * game enums so this package stays pure JDK.</p>
 */
public final class SessionState {

    /** Phase while no session exists (outside a game there is no GameSession). */
    public static final String PHASE_NONE = "";

    /** Mirrors {@code GamePhase.COUNTDOWN}. */
    public static final String PHASE_COUNTDOWN = "COUNTDOWN";

    /** Mirrors {@code GamePhase.RUNNING}. */
    public static final String PHASE_RUNNING = "RUNNING";

    /** Mirrors {@code GamePhase.GAME_OVER}. */
    public static final String PHASE_GAME_OVER = "GAME_OVER";

    private String mapId = "";
    private String sessionId = "";
    private String phase = PHASE_NONE;
    private int round;
    private String difficulty = "";

    public String getMapId() {
        return mapId;
    }

    public void setMapId(final String mapId) {
        this.mapId = Objects.requireNonNull(mapId, "mapId must not be null").trim();
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(final String sessionId) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId must not be null").trim();
    }

    /** Whether a session id has been recorded (blank means no active session). */
    public boolean hasActiveSession() {
        return !sessionId.isEmpty();
    }

    public String getPhase() {
        return phase;
    }

    /**
     * Sets the phase (case-insensitive); empty string means "no session".
     *
     * @throws NullPointerException     if {@code phase} is null
     * @throws IllegalArgumentException if the value is not a known phase
     */
    public void setPhase(final String phase) {
        final String normalized = Objects.requireNonNull(phase, "phase must not be null")
                .trim().toUpperCase(Locale.ROOT);
        if (!normalized.isEmpty()
                && !PHASE_COUNTDOWN.equals(normalized)
                && !PHASE_RUNNING.equals(normalized)
                && !PHASE_GAME_OVER.equals(normalized)) {
            throw new IllegalArgumentException("Unknown phase '" + phase
                    + "' (expected COUNTDOWN, RUNNING, GAME_OVER or empty)");
        }
        this.phase = normalized;
    }

    public int getRound() {
        return round;
    }

    /** @throws IllegalArgumentException if {@code round} is negative */
    public void setRound(final int round) {
        if (round < 0) {
            throw new IllegalArgumentException("round must be >= 0, got " + round);
        }
        this.round = round;
    }

    public String getDifficulty() {
        return difficulty;
    }

    /**
     * Sets the difficulty id (case-insensitive): empty, {@code ez},
     * {@code normal} or {@code rip}.
     *
     * @throws NullPointerException     if {@code difficulty} is null
     * @throws IllegalArgumentException if the value is not a known difficulty
     */
    public void setDifficulty(final String difficulty) {
        final String normalized = Objects.requireNonNull(difficulty, "difficulty must not be null")
                .trim().toLowerCase(Locale.ROOT);
        if (!normalized.isEmpty()
                && !"ez".equals(normalized)
                && !"normal".equals(normalized)
                && !"rip".equals(normalized)) {
            throw new IllegalArgumentException("Unknown difficulty '" + difficulty
                    + "' (expected ez, normal, rip or empty)");
        }
        this.difficulty = normalized;
    }

    /** Restores the no-active-session defaults (all fields blank / zero). */
    public void resetForNewSession() {
        mapId = "";
        sessionId = "";
        phase = PHASE_NONE;
        round = 0;
        difficulty = "";
    }
}
