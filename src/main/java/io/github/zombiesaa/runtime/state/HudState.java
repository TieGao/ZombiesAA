package io.github.zombiesaa.runtime.state;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Future data shape for per-player HUD bookkeeping (R3-02).
 *
 * <p><b>Not wired yet.</b> No production class reads or writes this holder in
 * P3; {@code GameRuntimeBase.actionBarUntil} and the fields of
 * {@code HudManager} remain the only live state. The holder stores only pure
 * JDK values: Bukkit {@code BossBar} / {@code Scoreboard} / {@code BukkitTask}
 * handles stay in the HUD layer.</p>
 *
 * <p>Source mapping:</p>
 * <ul>
 *   <li>{@code actionBarUntil} &lt;- {@code GameRuntimeBase.actionBarUntil}</li>
 *   <li>{@code tabNameUsers} &lt;- {@code HudManager.tabNameUsers}</li>
 *   <li>{@code reloadIndicatorPlayers} &lt;- {@code HudManager.reloadingIndicatorPlayers}</li>
 *   <li>{@code reloadIndicatorSessionId} &lt;- {@code HudManager.reloadIndicatorSession}
 *       (session identity only; comparisons against the live {@code GameSession}
 *       remain in the HUD layer)</li>
 *   <li>{@code introBarLanguage} &lt;- the {@code language} field of
 *       {@code HudManager.introBars} entries (the {@code BossBar} handle stays
 *       in {@code HudManager})</li>
 *   <li>{@code powerUpBarLastTitle} / {@code powerUpBarLastProgress} &lt;- the
 *       pure-data fields of {@code HudManager.powerUpBars} entries (the
 *       {@code BossBar} handle and {@code powerUpBarTask} stay in
 *       {@code HudManager})</li>
 * </ul>
 *
 * <p>Collection getters return live <b>unmodifiable views</b>; mutation goes
 * through the explicit setters/adders/removers. No field is ever null.</p>
 */
public final class HudState {

    private final Map<UUID, Long> actionBarUntil = new HashMap<>();
    private final Set<UUID> tabNameUsers = new LinkedHashSet<>();
    private final Set<UUID> reloadIndicatorPlayers = new LinkedHashSet<>();
    private String reloadIndicatorSessionId = "";
    private final Map<UUID, String> introBarLanguage = new HashMap<>();
    private final Map<UUID, String> powerUpBarLastTitle = new HashMap<>();
    private final Map<UUID, Float> powerUpBarLastProgress = new HashMap<>();

    /** Unmodifiable view: player UUID -> deadline (ms) protecting transient actionbar feedback. */
    public Map<UUID, Long> getActionBarUntil() {
        return Collections.unmodifiableMap(actionBarUntil);
    }

    /** Deadline for one player, or {@code 0} when none was recorded. */
    public long getActionBarDeadline(final UUID playerId) {
        return actionBarUntil.getOrDefault(requirePlayer(playerId), 0L);
    }

    /** @throws NullPointerException if {@code playerId} is null; IllegalArgumentException if {@code untilMillis < 0} */
    public void setActionBarUntil(final UUID playerId, final long untilMillis) {
        requirePlayer(playerId);
        if (untilMillis < 0L) {
            throw new IllegalArgumentException("untilMillis must be >= 0, got " + untilMillis);
        }
        actionBarUntil.put(playerId, untilMillis);
    }

    public void removeActionBarUntil(final UUID playerId) {
        actionBarUntil.remove(requirePlayer(playerId));
    }

    /** Unmodifiable view of participants whose Tab display name this session rewrote. */
    public Set<UUID> getTabNameUsers() {
        return Collections.unmodifiableSet(tabNameUsers);
    }

    public boolean addTabNameUser(final UUID playerId) {
        return tabNameUsers.add(requirePlayer(playerId));
    }

    public boolean removeTabNameUser(final UUID playerId) {
        return tabNameUsers.remove(requirePlayer(playerId));
    }

    /** Unmodifiable view of players currently owned by the RELOADING actionbar indicator. */
    public Set<UUID> getReloadIndicatorPlayers() {
        return Collections.unmodifiableSet(reloadIndicatorPlayers);
    }

    public boolean addReloadIndicatorPlayer(final UUID playerId) {
        return reloadIndicatorPlayers.add(requirePlayer(playerId));
    }

    public boolean removeReloadIndicatorPlayer(final UUID playerId) {
        return reloadIndicatorPlayers.remove(requirePlayer(playerId));
    }

    public String getReloadIndicatorSessionId() {
        return reloadIndicatorSessionId;
    }

    public void setReloadIndicatorSessionId(final String sessionId) {
        this.reloadIndicatorSessionId = Objects.requireNonNull(sessionId, "sessionId must not be null").trim();
    }

    /** Unmodifiable view: player UUID -> language code last rendered on the intro BossBar. */
    public Map<UUID, String> getIntroBarLanguage() {
        return Collections.unmodifiableMap(introBarLanguage);
    }

    public void setIntroBarLanguage(final UUID playerId, final String language) {
        introBarLanguage.put(requirePlayer(playerId),
                Objects.requireNonNull(language, "language must not be null"));
    }

    public void removeIntroBarLanguage(final UUID playerId) {
        introBarLanguage.remove(requirePlayer(playerId));
    }

    /** Unmodifiable view: player UUID -> last title rendered on the merged power-up BossBar. */
    public Map<UUID, String> getPowerUpBarLastTitle() {
        return Collections.unmodifiableMap(powerUpBarLastTitle);
    }

    public void setPowerUpBarLastTitle(final UUID playerId, final String title) {
        powerUpBarLastTitle.put(requirePlayer(playerId),
                Objects.requireNonNull(title, "title must not be null"));
    }

    /** Unmodifiable view: player UUID -> last progress rendered (may be {@link Float#NaN} = never rendered). */
    public Map<UUID, Float> getPowerUpBarLastProgress() {
        return Collections.unmodifiableMap(powerUpBarLastProgress);
    }

    /**
     * @param progress BossBar progress in {@code [0, 1]}, or {@link Float#NaN}
     *                 for the "never rendered" sentinel used by the legacy cache
     * @throws IllegalArgumentException for any other value
     */
    public void setPowerUpBarLastProgress(final UUID playerId, final float progress) {
        requirePlayer(playerId);
        if (!Float.isNaN(progress) && (progress < 0.0f || progress > 1.0f)) {
            throw new IllegalArgumentException("progress must be NaN or within [0, 1], got " + progress);
        }
        powerUpBarLastProgress.put(playerId, progress);
    }

    /**
     * Clears every per-player entry and the reload-indicator session id.
     * Restoring Tab names / closing BossBars are HUD-layer side effects and
     * are not performed by this pure holder.
     */
    public void resetForNewSession() {
        actionBarUntil.clear();
        tabNameUsers.clear();
        reloadIndicatorPlayers.clear();
        reloadIndicatorSessionId = "";
        introBarLanguage.clear();
        powerUpBarLastTitle.clear();
        powerUpBarLastProgress.clear();
    }

    private static UUID requirePlayer(final UUID playerId) {
        return Objects.requireNonNull(playerId, "playerId must not be null");
    }
}
