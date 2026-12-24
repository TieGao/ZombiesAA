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
 * R2-03: the shared rule set for the three 30-round maps — Dead End (DE),
 * Bad Blood (BB) and Prison (PR). Pure JDK; no Bukkit, runtime or legacy
 * package imports.
 *
 * <p>DE/BB/PR share every rule below and differ only in their map id,
 * display name and parsed yml data (areas, round tables, zombie overrides).
 * Standard30 is <b>not</b> a synonym for AA at 30 rounds; these values are
 * taken from {@code 02_数值表/全地图刷怪机制.md} (NamuWiki mirror, evidence
 * grade B, not official):</p>
 * <ul>
 *   <li><b>kind</b>: the actual {@link MapKind#DE}, {@link MapKind#BB} or
 *       {@link MapKind#PR}; AA / UNKNOWN are rejected.</li>
 *   <li><b>maxRound</b> = 30.</li>
 *   <li><b>powerUps</b> = {@link Standard30PowerUpPolicy#create()}: two
 *       shared patterns — pattern 1 Insta Kill R2/8/11/14/17/23 + Max Ammo
 *       R2/8/12/16/21/26; pattern 2 Insta Kill R3/6/9/12/18/21/24 + Max Ammo
 *       R3/6/9/13/17/22/27; one lock 1–2 applied to both (one roll per game);
 *       no Shopping Spree; clear rounds R5/R10/R15/R20/R25/R30; core boss
 *       rounds R10/R20/R30; random-drop pool = AA trio as a placeholder.
 *       This table is the lead-ruled shared §0.3 table; the per-map §1–§4
 *       notes contain conflicting items and Prison does not mark R5/R15/R25
 *       as despawn — see {@link Standard30PowerUpPolicy}'s Javadoc for the
 *       full list of uncertainties to re-verify in P7.</li>
 *   <li><b>ufoEnabled</b> = {@code false}: the AA R10+ central-UFO airdrop
 *       never runs on a 30-round map.</li>
 *   <li><b>endgameEnabled</b> = {@code false}: AA's World Ender / R101
 *       Endgame never runs on a 30-round map.</li>
 *   <li><b>hotbar</b> = {@link HotbarPolicy#standard30()}: two gun slots by
 *       default, three when Extra Weapon is owned ({@code hasExtraWeapon} at
 *       the call site); skill stays fixed at slot index 4. The Extra Weapon
 *       unlock itself is future work — callers pass {@code false} today.</li>
 *   <li><b>intro</b> = {@link MapIntroProfile#standard(String)}: the same
 *       generic title / lobby header / bossbar / three quotes as AA, but the
 *       map's own display name is shown in both English and Chinese (no
 *       hard-coded AA Chinese name).</li>
 *   <li><b>areas / start-areas / zombie-stats / zombie-skins</b>: the parsed
 *       map's data. Empty start-areas means no always-active area for
 *       Standard30 (no AA {@code park_entrance} fallback).</li>
 * </ul>
 */
public final class Standard30MapRules extends MapRuleSet {

    /** Whether the shared Standard30 rules apply to {@code kind}: DE, BB or PR only. */
    public static boolean supports(final MapKind kind) {
        return kind == MapKind.DE || kind == MapKind.BB || kind == MapKind.PR;
    }

    private static MapKind requireStandardKind(final MapKind kind) {
        if (!supports(kind)) {
            throw new IllegalArgumentException("Standard30 rules apply only to DE, BB or PR, got: " + kind);
        }
        return kind;
    }

    private Standard30MapRules(final MapKind kind, final String mapId, final String displayName,
                               final List<AreaDefinition> areas, final List<StartArea> startAreas,
                               final Map<String, ZombieStatOverride> zombieStats,
                               final Map<String, String> zombieSkins) {
        this(kind, mapId, displayName, areas, startAreas, zombieStats, Map.of(), zombieSkins);
    }

    private Standard30MapRules(final MapKind kind, final String mapId, final String displayName,
                               final List<AreaDefinition> areas, final List<StartArea> startAreas,
                               final Map<String, ZombieStatOverride> zombieStats,
                               final Map<io.github.zombiesaa.core.session.GameDifficulty, Map<String, ZombieStatOverride>> zombieStatsByDifficulty,
                               final Map<String, String> zombieSkins) {
        super(requireStandardKind(kind), mapId, displayName, areas, startAreas, zombieStats,
                zombieStatsByDifficulty, zombieSkins,
                Standard30PowerUpPolicy.create(),
                HotbarPolicy.standard30(),
                MapIntroProfile.standard(displayName),
                false, false);
    }

    /**
     * Builds the Standard30 rules from a parsed DE/BB/PR map's data
     * (normally {@code definition.kind()}, {@code definition.id()},
     * {@code definition.displayName()}, {@code definition.areas()},
     * {@code definition.startAreas()}, {@code definition.zombieStats()},
     * {@code definition.zombieSkins()}).
     *
     * @throws IllegalArgumentException when {@code kind} is not DE, BB or PR
     */
    public static Standard30MapRules of(final MapKind kind, final String mapId, final String displayName,
                                        final List<AreaDefinition> areas,
                                        final List<StartArea> startAreas,
                                        final Map<String, ZombieStatOverride> zombieStats,
                                        final Map<String, String> zombieSkins) {
        return new Standard30MapRules(kind, mapId, displayName, areas, startAreas, zombieStats, zombieSkins);
    }

    /** P7 R7-02 overload that also carries difficulty-scoped {@code zombie-stats} entries. */
    public static Standard30MapRules of(final MapKind kind, final String mapId, final String displayName,
                                        final List<AreaDefinition> areas,
                                        final List<StartArea> startAreas,
                                        final Map<String, ZombieStatOverride> zombieStats,
                                        final Map<io.github.zombiesaa.core.session.GameDifficulty, Map<String, ZombieStatOverride>> zombieStatsByDifficulty,
                                        final Map<String, String> zombieSkins) {
        return new Standard30MapRules(kind, mapId, displayName, areas, startAreas, zombieStats,
                zombieStatsByDifficulty, zombieSkins);
    }

    /**
     * Convenience rule set for a bare kind with its conventional map id and
     * display name and no configured data (useful for pure tests and as a
     * placeholder until the map yml is imported): DE → {@code deadend} /
     * {@code Dead End}, BB → {@code badblood} / {@code Bad Blood},
     * PR → {@code prison} / {@code Prison}.
     */
    public static Standard30MapRules forKind(final MapKind kind) {
        requireStandardKind(kind);
        return switch (kind) {
            case DE -> of(kind, "deadend", "Dead End", List.of(), List.of(), Map.of(), Map.of());
            case BB -> of(kind, "badblood", "Bad Blood", List.of(), List.of(), Map.of(), Map.of());
            case PR -> of(kind, "prison", "Prison", List.of(), List.of(), Map.of(), Map.of());
            default -> throw new IllegalArgumentException("Standard30 rules apply only to DE, BB or PR, got: " + kind);
        };
    }
}
