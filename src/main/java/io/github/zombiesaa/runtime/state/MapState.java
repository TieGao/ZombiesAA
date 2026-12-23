package io.github.zombiesaa.runtime.state;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Future data shape for map-interaction presentation state (R3-02).
 *
 * <p><b>Not wired yet.</b> No production class reads or writes this holder in
 * P3; the fields of {@code MapRuntime} and {@code GameRuntimeBase} remain the
 * only live state. Only pure-JDK values are stored: entity/stand UUID handles
 * that are really Bukkit resources (door hologram stands, price-stand pairing,
 * floating display entities, and Adventure {@code Component} caches) stay in
 * the map layer and are listed in the P3 mapping document.</p>
 *
 * <p>Source mapping:</p>
 * <ul>
 *   <li>{@code mapId} &lt;- active {@code MapDefinition.id()} (map identity)</li>
 *   <li>{@code windowRepairStates} / {@code windowRepairSessionId} &lt;-
 *       {@code MapRuntime.windowRepairStates} (same record shape as
 *       {@code WindowRepairRules.RepairState}) / {@code MapRuntime.windowRepairSession}</li>
 *   <li>{@code interactionHintTargets} / {@code interactionHintSessionId} &lt;-
 *       {@code MapRuntime.interactionHintTargets} / {@code MapRuntime.interactionHintSession}</li>
 *   <li>{@code componentLabelTexts} &lt;- {@code MapRuntime.componentLabelTexts}</li>
 *   <li>{@code doorHologramLanguages} &lt;- {@code MapRuntime.doorHologramLanguages}</li>
 * </ul>
 *
 * <p>Session-id fields store identity text only; the live session comparison
 * stays in the map layer. Collection getters return live unmodifiable views;
 * no field is ever null.</p>
 */
public final class MapState {

    private String mapId = "";
    private String windowRepairSessionId = "";
    private String interactionHintSessionId = "";
    private final Map<String, RepairState> windowRepairStates = new LinkedHashMap<>();
    private final Map<UUID, String> interactionHintTargets = new LinkedHashMap<>();
    private final Map<UUID, String> componentLabelTexts = new LinkedHashMap<>();
    private final Map<String, String> doorHologramLanguages = new LinkedHashMap<>();

    public String getMapId() {
        return mapId;
    }

    public void setMapId(final String mapId) {
        this.mapId = Objects.requireNonNull(mapId, "mapId must not be null").trim();
    }

    public String getWindowRepairSessionId() {
        return windowRepairSessionId;
    }

    public void setWindowRepairSessionId(final String sessionId) {
        this.windowRepairSessionId = Objects.requireNonNull(sessionId, "sessionId must not be null").trim();
    }

    public String getInteractionHintSessionId() {
        return interactionHintSessionId;
    }

    public void setInteractionHintSessionId(final String sessionId) {
        this.interactionHintSessionId = Objects.requireNonNull(sessionId, "sessionId must not be null").trim();
    }

    /** Unmodifiable view: window id -> per-window repair state. */
    public Map<String, RepairState> getWindowRepairStates() {
        return Collections.unmodifiableMap(windowRepairStates);
    }

    public RepairState getWindowRepair(final String windowId) {
        return windowRepairStates.get(Objects.requireNonNull(windowId, "windowId must not be null"));
    }

    /** Stores (or replaces) one window's repair state. */
    public void putWindowRepair(final String windowId, final RepairState state) {
        windowRepairStates.put(Objects.requireNonNull(windowId, "windowId must not be null"),
                Objects.requireNonNull(state, "state must not be null"));
    }

    public RepairState removeWindowRepair(final String windowId) {
        return windowRepairStates.remove(Objects.requireNonNull(windowId, "windowId must not be null"));
    }

    public void clearWindowRepairs() {
        windowRepairStates.clear();
    }

    /** Unmodifiable view: player UUID -> last interaction-hint target id. */
    public Map<UUID, String> getInteractionHintTargets() {
        return Collections.unmodifiableMap(interactionHintTargets);
    }

    public void setInteractionHintTarget(final UUID playerId, final String target) {
        interactionHintTargets.put(Objects.requireNonNull(playerId, "playerId must not be null"),
                Objects.requireNonNull(target, "target must not be null"));
    }

    public void removeInteractionHintTarget(final UUID playerId) {
        interactionHintTargets.remove(Objects.requireNonNull(playerId, "playerId must not be null"));
    }

    /** Unmodifiable view: label stand UUID -> last text written to it. */
    public Map<UUID, String> getComponentLabelTexts() {
        return Collections.unmodifiableMap(componentLabelTexts);
    }

    public void setComponentLabelText(final UUID standId, final String text) {
        componentLabelTexts.put(Objects.requireNonNull(standId, "standId must not be null"),
                Objects.requireNonNull(text, "text must not be null"));
    }

    public void removeComponentLabelText(final UUID standId) {
        componentLabelTexts.remove(Objects.requireNonNull(standId, "standId must not be null"));
    }

    /** Unmodifiable view: door id -> language code last rendered on its hologram. */
    public Map<String, String> getDoorHologramLanguages() {
        return Collections.unmodifiableMap(doorHologramLanguages);
    }

    public void setDoorHologramLanguage(final String doorId, final String language) {
        doorHologramLanguages.put(Objects.requireNonNull(doorId, "doorId must not be null"),
                Objects.requireNonNull(language, "language must not be null"));
    }

    public void removeDoorHologramLanguage(final String doorId) {
        doorHologramLanguages.remove(Objects.requireNonNull(doorId, "doorId must not be null"));
    }

    /**
     * Clears all per-session state. Releasing the hologram/display entities is
     * a map-layer side effect and is not performed by this pure holder.
     */
    public void resetForNewSession() {
        mapId = "";
        windowRepairSessionId = "";
        interactionHintSessionId = "";
        windowRepairStates.clear();
        interactionHintTargets.clear();
        componentLabelTexts.clear();
        doorHologramLanguages.clear();
    }

    /**
     * Pure-JDK copy of {@code WindowRepairRules.RepairState}: at most one owner
     * player plus that owner's single 1 s board timer per window.
     *
     * @param owner              owning player, or {@code null} when no one owns the window
     * @param nextRepairAtMillis wall-clock ms of the next board repair; {@code 0} when none scheduled
     * @param blockedNotified    whether the "blocked" notice was already sent for this state
     */
    public record RepairState(UUID owner, long nextRepairAtMillis, boolean blockedNotified) {

        public RepairState {
            if (nextRepairAtMillis < 0L) {
                throw new IllegalArgumentException("nextRepairAtMillis must be >= 0, got " + nextRepairAtMillis);
            }
        }

        /** The "no owner, no timer, not notified" state. */
        public static RepairState none() {
            return new RepairState(null, 0L, false);
        }
    }
}
