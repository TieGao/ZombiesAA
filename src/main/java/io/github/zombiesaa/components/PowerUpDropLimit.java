package io.github.zombiesaa.components;
import io.github.zombiesaa.core.content.PowerUpType;

import io.github.zombiesaa.core.session.GameplayOptions;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Per-round cap for the two repeatable random power-ups. Official mode allows
 * each of Double Gold and Carpenter at most once per round; Enhanced mode keeps
 * the previous unlimited-until-round-end behavior. Counts are independent per
 * type and are recorded at successful natural drop time (picking up, expiry
 * and floor clearing do not reset them). Scheduled, debug and admin drops are
 * not passed through this limiter.
 *
 * <p>Pure JDK state; the owning {@code PowerUpService} calls {@link #sync}
 * before each random roll. The round identity includes both session id and
 * round number, so a new game, skip or jump resets the counts.</p>
 */
public final class PowerUpDropLimit {
    private UUID sessionId;
    private int round = -1;
    private final EnumSet<PowerUpType> droppedThisRound = EnumSet.noneOf(PowerUpType.class);

    /** Starts a fresh count whenever the session or round changes. */
    public void sync(final UUID currentSessionId, final int currentRound) {
        if (currentSessionId == null ? sessionId == null : currentSessionId.equals(sessionId)) {
            if (round == currentRound) {
                return;
            }
        }
        sessionId = currentSessionId;
        round = currentRound;
        droppedThisRound.clear();
    }

    /** Clears state for a finished session. */
    public void reset() {
        sessionId = null;
        round = -1;
        droppedThisRound.clear();
    }

    /**
     * Whether {@code type} may still be produced by the random per-kill roll.
     * Only Double Gold / Carpenter are capped, and only while the session uses
     * the official (non-repeat) option.
     */
    public boolean allowsRandomDrop(final PowerUpType type, final GameplayOptions options) {
        if (type == null) {
            return false;
        }
        if (options != null && options.repeatRoundPowerUps()) {
            return true;
        }
        if (!isRoundLimited(type)) {
            return true;
        }
        return !droppedThisRound.contains(type);
    }

    /**
     * Records a successful random drop. Enhanced mode does not consume the
     * official cap, so toggling the option back to official within the same
     * round still starts from zero recorded drops.
     */
    public void recordRandomDrop(final PowerUpType type, final GameplayOptions options) {
        if (type == null || (options != null && options.repeatRoundPowerUps())) {
            return;
        }
        if (isRoundLimited(type)) {
            droppedThisRound.add(type);
        }
    }

    /** Read-only view for diagnostics/tests. */
    public Set<PowerUpType> droppedThisRound() {
        return Set.copyOf(droppedThisRound);
    }

    public int trackedRound() {
        return round;
    }

    private static boolean isRoundLimited(final PowerUpType type) {
        return type == PowerUpType.DOUBLE_GOLD || type == PowerUpType.CARPENTER;
    }
}
