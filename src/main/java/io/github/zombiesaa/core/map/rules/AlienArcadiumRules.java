package io.github.zombiesaa.core.map.rules;

import io.github.zombiesaa.core.map.AreaDefinition;
import io.github.zombiesaa.core.map.HotbarPolicy;
import io.github.zombiesaa.core.map.MapIntroProfile;
import io.github.zombiesaa.core.map.MapKind;
import io.github.zombiesaa.core.map.MapRuleSet;
import io.github.zombiesaa.core.map.StartArea;
import io.github.zombiesaa.core.map.ZombieStatOverride;

import java.util.List;
import java.util.Map;

/**
 * R2-02: Alien Arcadium's rule set. Pure JDK; no Bukkit, runtime or legacy
 * {@code map}/{@code components}/{@code game} imports.
 *
 * <p>All values are the existing AA behaviour moved into the core rules
 * layer — nothing here is a new gameplay decision:</p>
 * <ul>
 *   <li><b>kind</b> {@link MapKind#AA}; map id {@code aa}; display name from
 *       the parsed map (default {@code Alien Arcadium}).</li>
 *   <li><b>areas / start-areas</b>: taken from the parsed {@code aa.yml}
 *       (the four rooms and {@code park_entrance}). No geometry is
 *       hard-coded here: {@link #create()} (the no-active-map default) has
 *       empty lists, and AA's legacy {@code AARegions} fallback stays in the
 *       adapter/runtime for definitions without configured areas.</li>
 *   <li><b>zombie-stats / zombie-skins</b>: the parsed map's override maps
 *       (empty for the bundled AA yml today; the lookup plumbing is shared
 *       with Standard30 through {@link MapRuleSet}).</li>
 *   <li><b>ufoEnabled</b> = {@code true}: AA is the only map with the
 *       central-UFO R10+ airdrop ({@code UfoDropRules}).</li>
 *   <li><b>endgameEnabled</b> = {@code true}: AA's R101 World Ender /
 *       Endgame ({@code ZombieKind.WORLD_ENDER}) is active.</li>
 *   <li><b>maxRound</b> = 105 via {@link AlienArcadiumPowerUpPolicy}.</li>
 *   <li><b>powerUps</b> = {@link AlienArcadiumPowerUpPolicy#create()}: the
 *       archive's three independently locked patterns (Insta Kill 1–2 ×
 *       Max Ammo 1–2 × Shopping Spree 1–3 = 12 equally likely combos); AA
 *       boss/clear rounds R25, R35, R56, R57, R101; random-drop pool
 *       Double Gold / Carpenter / Bonus Gold. See that class's Javadoc for
 *       the R61–105 extrapolation and [remake] flags.</li>
 *   <li><b>hotbar</b> = {@link HotbarPolicy#alienArcadium()}: three gun
 *       slots, always; skill fixed at slot index 4.</li>
 *   <li><b>intro</b> = {@link MapIntroProfile#alienArcadium(String)}:
 *       byte-for-byte the historical {@code GameIntroText} texts, including
 *       the Chinese AA map name {@code 外星游乐园}.</li>
 * </ul>
 *
 * <p>{@link #create()} is the safe default when no active map is available
 * (legacy single-map runtime paths); its map id is {@code aa}, display name
 * {@code Alien Arcadium}, with empty areas/zombie overrides. Use
 * {@link #of(String, String, List, List, Map, Map)} with the parsed map data
 * for an actual AA map.</p>
 */
public final class AlienArcadiumRules extends MapRuleSet {

    /**
     * No-active-map default: AA rule values with no parsed map-specific data.
     * A factory rather than a static singleton field: the rule set is
     * immutable, so a fresh instance is cheap and cannot drift.
     */
    public static AlienArcadiumRules create() {
        return new AlienArcadiumRules("aa", MapIntroProfile.AA_DISPLAY_NAME,
                List.of(), List.of(), Map.of(), Map.of());
    }

    private AlienArcadiumRules(final String mapId, final String displayName,
                               final List<AreaDefinition> areas, final List<StartArea> startAreas,
                               final Map<String, ZombieStatOverride> zombieStats,
                               final Map<String, String> zombieSkins) {
        super(MapKind.AA, mapId, displayName, areas, startAreas, zombieStats, zombieSkins,
                AlienArcadiumPowerUpPolicy.create(),
                HotbarPolicy.alienArcadium(),
                MapIntroProfile.alienArcadium(displayName),
                true, true);
    }

    /**
     * Builds the AA rules from a parsed map's data (normally
     * {@code definition.id()}, {@code definition.displayName()},
     * {@code definition.areas()}, {@code definition.startAreas()},
     * {@code definition.zombieStats()}, {@code definition.zombieSkins()}).
     * All arguments are defensively copied/validated by {@link MapRuleSet}.
     */
    public static AlienArcadiumRules of(final String mapId, final String displayName,
                                        final List<AreaDefinition> areas,
                                        final List<StartArea> startAreas,
                                        final Map<String, ZombieStatOverride> zombieStats,
                                        final Map<String, String> zombieSkins) {
        return new AlienArcadiumRules(mapId, displayName, areas, startAreas, zombieStats, zombieSkins);
    }
}
