package io.github.zombiesaa.api;

import org.bukkit.entity.Player;

import java.util.List;

/**
 * Service implemented by the optional companion plugin and registered through
 * {@link ZombiesAAApi#registerCompanionProvider(CompanionProvider)}.
 *
 * <p>The main plugin never knows what a companion is: it only asks for extra
 * online players before a session is created and then treats them as ordinary
 * participants. No AI, difficulty or menu code belongs in the main plugin.</p>
 */
public interface CompanionProvider {

    /**
     * Spawns/returns additional participants for the upcoming game.
     *
     * <p>Called on the server main thread before the session is constructed.
     * The returned players must already be online and must not duplicate any
     * human participant. Returning an empty list is always valid.</p>
     */
    List<Player> provideCompanions(CompanionStartRequest request);

    /** Called after the session exists (still in COUNTDOWN). */
    default void onSessionStarted(final GameView view) {
    }

    /** Called after the session has been dropped/cleaned up. */
    default void onSessionEnded(final java.util.UUID sessionId) {
    }

    /** Returns true if {@code uuid} belongs to a companion managed by this provider. */
    default boolean isCompanion(final java.util.UUID uuid) {
        return false;
    }

    /**
     * Despawns one managed companion without ending the session (for example a
     * bot displaced by a joining human during preparation).
     *
     * <p>The main plugin removes the participant from its session and releases
     * the companion's Core lease before calling this hook; the provider only
     * owns its handle/container cleanup.</p>
     */
    default boolean despawnCompanion(final java.util.UUID uuid) {
        return false;
    }
}
