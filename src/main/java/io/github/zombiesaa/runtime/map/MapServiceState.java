package io.github.zombiesaa.runtime.map;

import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.map.WindowRepairRules;
import net.kyori.adventure.text.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Single shared owner of the 10 map-layer instance fields that used to live on
 * the old {@code MapRuntime}/{@code MapService} (R4-02b).
 *
 * <p>One instance is created by the thin {@link MapService} facade and handed
 * to the four focused services; they read/write the same fields through it and
 * never duplicate them. Package-private on purpose: only the runtime.map
 * services and the offline tests in the same package touch it.</p>
 */
final class MapServiceState {

    // ---- owned by ComponentDisplayService ----
    /** Last hologram text written per label stand (avoids re-setting the name every tick). */
    final Map<UUID, String> componentLabelTexts = new HashMap<>();
    /**
     * task-49: last price Component written per component name-stand. Used to
     * detect when LuckyChestClaimService has temporarily repurposed the price
     * line ({@code <opener> is rolling...}): the display service must not
     * overwrite that roll prompt; it retries once the service restores this
     * exact Component.
     */
    final Map<UUID, Component> componentLabelPriceComponents = new HashMap<>();
    /**
     * Name-stand UUID -> price-stand UUID for the two-line component holograms.
     * The name stand is the one tracked in {@code componentLabels}; the price
     * stand is its twin 0.25 blocks lower.
     */
    final Map<UUID, UUID> componentLabelPriceStands = new HashMap<>();
    /**
     * Visible floating-shop drop Item UUID -> component id. Only shops with
     * explicit interactionCells are registered.
     */
    final Map<UUID, String> floatingShopDisplayComponents = new HashMap<>();

    // ---- owned by MapInteractionService ----
    /**
     * Last interaction target per player so the right-click / sneak prompt is
     * sent once when the target changes (no per-tick actionbar spam).
     */
    final Map<UUID, String> interactionHintTargets = new HashMap<>();
    /** Session that {@link #interactionHintTargets} belongs to; reset on a new game. */
    GameSession interactionHintSession;

    // ---- owned by DoorService ----
    /** Door id -> price-stand UUID; the name stand stays in {@code doorHolograms}. */
    final Map<String, UUID> doorPriceHolograms = new HashMap<>();
    /** task-49: language last rendered on each door hologram (name + price). */
    final Map<String, String> doorHologramLanguages = new HashMap<>();

    // ---- owned by WindowService ----
    /**
     * 2026-12-20 NamuWiki repair rules: per-window repair state — at most one
     * owner player plus that owner's single 1 s board timer
     * ({@link WindowRepairRules#advanceRepair}).
     */
    final Map<String, WindowRepairRules.RepairState> windowRepairStates = new HashMap<>();
    /** Session that {@link #windowRepairStates} belongs to; state is reset when a new session starts. */
    GameSession windowRepairSession;

    MapServiceState() {
    }
}
