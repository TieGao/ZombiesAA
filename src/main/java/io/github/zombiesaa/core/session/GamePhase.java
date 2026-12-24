package io.github.zombiesaa.core.session;

/**
 * Lifecycle phase of a single game session.
 *
 * <p>"IDLE" is not a phase: outside a game there is simply no
 * {@link GameSession} instance. Valid transitions are
 * {@code COUNTDOWN -> RUNNING -> GAME_OVER}; everything else is rejected by
 * the mutators on {@link GameSession} (they return {@code false} and leave the
 * state untouched).</p>
 */
public enum GamePhase {
    /** Session created; players are being gathered/teleported. No gameplay yet. */
    COUNTDOWN,
    /** Round is active: kills, doors, windows and downs are accepted. */
    RUNNING,
    /** Terminal: either the team won or the session ended (all down / abort). */
    GAME_OVER
}
