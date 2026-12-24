package io.github.zombiesaa.runtime.hud;

import io.github.zombiesaa.runtime.hud.PlayerHud;
import io.github.zombiesaa.runtime.GameContext;

import java.util.UUID;

/**
 * Narrow operations host for {@link HudService} (R4-01).
 *
 * <p>Everything that is plain live state (session, active map, rules, weapon
 * items, plugin, cleaningUp) is read through the P3 read-only
 * {@link GameContext} port. The extra methods below are the handful of runtime
 * fields/operations the old {@code HudManager} inherited from the chain
 * ({@code huds}, {@code actionBarUntil}, countdown/wave counters and the
 * map-layer interaction-hint override). {@code GameManager} implements each
 * one as a one-line delegate to the existing field / {@code super} method:
 * no state is copied, cached or re-created, and no protected field is made
 * public.</p>
 */
public interface HudHost extends GameContext {

    /** Remaining COUNTDOWN seconds ({@code RuntimeSupport.countdownLeft}), live read. */
    int countdownLeft();

    /** Whether the round just cleared and the next one is pending. */
    boolean roundTransitionPending();

    /** Waves released in the current round so far. */
    int wavesSpawned();

    /** Total waves of the current round. */
    int wavesTotal();

    /** Live HUD for one participant ({@code huds.get(playerId)}), or {@code null}. */
    PlayerHud hud(UUID playerId);

    /** Stores a newly created HUD ({@code huds.put(playerId, hud)}). */
    void putHud(UUID playerId, PlayerHud hud);

    /**
     * Deadline until which transient action-bar feedback owns the bar
     * ({@code actionBarUntil.get(playerId)}), or {@code null} when none.
     */
    Long actionBarUntil(UUID playerId);

    /** Drops an expired feedback hold ({@code actionBarUntil.remove(playerId)}). */
    void clearActionBarUntil(UUID playerId);

    /**
     * Whether the map layer currently shows a persistent interaction prompt in
     * this player's actionbar. Resolves to the existing
     * {@code MapRuntime.hasInteractionHint(UUID)} override through the runtime
     * chain; the default is {@code false}.
     */
    boolean hudInteractionHint(UUID playerId);
}
