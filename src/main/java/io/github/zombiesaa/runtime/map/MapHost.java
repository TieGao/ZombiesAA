package io.github.zombiesaa.runtime.map;

import io.github.zombiesaa.runtime.RuntimeSupport.ArmorDisplay;
import io.github.zombiesaa.runtime.RuntimeSupport.BlockChange;
import io.github.zombiesaa.runtime.RuntimeSupport.ComponentLabel;
import io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.runtime.hud.HudHost;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Narrow operations host for {@link MapService} (R4-02).
 *
 * <p>Everything plain-state is read through the P3 {@code GameContext} port
 * (extended by {@link HudHost}): session, active map/world, rules, plugin,
 * weapon items, zombies. The methods below are the map-layer fields/helpers
 * that used to be inherited from {@code RuntimeSupport} / {@code HudManager}
 * (window runtimes, block-change journal, displays, label/hologram registries,
 * countdown-independent map state and feedback/sound helpers). The single
 * implementation is {@code GameManager}; each method is a one-line read of
 * the existing live field or an existing {@code super} call. No state is
 * copied, cached or re-created.</p>
 *
 * <p>All collection-returning methods expose the <b>live</b> backing
 * collection because the map layer itself mutates it (window init, block
 * journal, display spawn/clear); they are not snapshots. The only exception is
 * {@link HudHost}'s read-only {@code windowRuntimes()}, which is kept
 * unmodifiable for {@code AdminDebugHost}; map code uses the distinct
 * {@link #liveWindowRuntimes()} accessor.</p>
 */
public interface MapHost extends HudHost {

    /** Re-renders the HUD through the existing {@code GameManager.refreshHud()} path. */
    void refreshHud();

    /** Localised transient action-bar feedback with the existing 900 ms hold. */
    void feedback(Player player, LocalizedText.LocalizedLine line);

    /** Gold chat line (existing {@code RuntimeSupport.sendGoldChat} overload). */
    void sendGoldChat(Player player, long gold, boolean critical);

    /** World sound helper (existing {@code RuntimeSupport.playWorldSound}). */
    void playWorldSound(Location location, Sound sound, float volume, float pitch);

    /** Online participants of the current session (existing public override on GameManager). */
    List<Player> onlineParticipants();

    /** Live map-layer break radius ({@code RuntimeSupport.windowBreakRadius}). */
    double windowBreakRadius();

    /** Live block-change journal (mutated by the map layer: add/remove/iterate). */
    List<BlockChange> blockChanges();

    /** Live recorded block-position set (mutated together with {@link #blockChanges()}). */
    Set<BlockPos> recordedChanges();

    /**
     * Live mutable window map ({@code RuntimeSupport.windowRuntimes}; the map
     * layer clears/puts it). {@link HudHost#windowRuntimes()} remains the
     * separate unmodifiable view used by the admin debug service.
     */
    Map<String, WindowRuntime> liveWindowRuntimes();

    /** Live door name-hologram registry ({@code doorHolograms}). */
    Map<String, UUID> doorHolograms();

    /** Live display entity UUID list ({@code componentDisplays}). */
    List<UUID> componentDisplays();

    /** Live component label list ({@code componentLabels}). */
    List<ComponentLabel> componentLabels();

    /** Live armor display list ({@code armorDisplays}). */
    List<ArmorDisplay> armorDisplays();
}
