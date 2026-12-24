package io.github.zombiesaa.map;

import io.github.zombiesaa.core.map.MapKind;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.core.map.rules.AlienArcadiumRules;
import io.github.zombiesaa.core.map.rules.Standard30MapRules;

/**
 * Adapter from the legacy {@code io.github.zombiesaa.map.MapDefinition}
 * (parsed mutable-era data holder) to the pure {@code core.map} rule sets
 * (R2-04). This is the only place that knows both worlds; the rule
 * implementations never import the legacy {@code map} package, so no new
 * package cycle is introduced ({@code core.map} stays JDK-only).
 *
 * <p><b>Kind mapping.</b></p>
 * <ul>
 *   <li>{@link MapKind#AA} → {@link AlienArcadiumRules#of(String, String,
 *       java.util.List, java.util.List, java.util.Map, java.util.Map)} with
 *       the map's id, display name, configured areas, configured start-areas
 *       and zombie stat/skin overrides. AA enables UFO + Endgame, the 12-lock
 *       AA power-up schedule, 3 gun slots and the AA intro profile (Chinese
 *       map name {@code 外星游乐园} regardless of the English display name).</li>
 *   <li>{@link MapKind#DE}, {@link MapKind#BB}, {@link MapKind#PR} →
 *       {@link Standard30MapRules#of(...)} with the same data. Standard30
 *       disables UFO + Endgame, uses the shared 30-round power-up schedule,
 *       2/3 gun slots and the generic intro profile with the map's own
 *       display name in both languages.</li>
 *   <li>{@link MapKind#UNKNOWN} → AA rule values as a <b>legacy fallback</b>.
 *       The strict P1 loader never accepts a yml without a valid {@code kind};
 *       only old-style constructor-created {@code MapDefinition}s (and the
 *       historical single-map runtime) can carry UNKNOWN, and those behaved
 *       as AA before P2. Keeping them on AA preserves that behaviour.</li>
 *   <li>{@code null} (no active map yet) → {@link AlienArcadiumRules#create()},
 *       the safe AA default for pre-start / reload runtime paths.</li>
 * </ul>
 *
 * <p>The returned rule sets are fresh immutable values; this resolver caches
 * nothing and copies nothing beyond the {@code MapRuleSet} constructor's
 * defensive copies. Area lookup follows the same YAML-order / nearest-centre
 * algorithm as {@code MapDefinition.areaAt}; a definition without configured
 * areas yields empty rule-level lookups, keeping the legacy
 * {@code MapDefinition}/{@code AARegions} fallback where the runtime still
 * uses it.</p>
 */
public final class MapRuleResolver {

    private MapRuleResolver() {
    }

    /** Safe no-active-map default: AA rule values. */
    public static MapRules defaultRules() {
        return AlienArcadiumRules.create();
    }

    /**
     * Rules for {@code definition}; {@code null} yields the AA default and
     * {@link MapKind#UNKNOWN} uses the AA legacy fallback (see class Javadoc).
     */
    public static MapRules forMap(final MapDefinition definition) {
        if (definition == null) {
            return defaultRules();
        }
        final MapKind kind = definition.kind() == null ? MapKind.UNKNOWN : definition.kind();
        return switch (kind) {
            case AA, UNKNOWN -> AlienArcadiumRules.of(definition.id(), definition.displayName(),
                    definition.areas(), definition.startAreas(),
                    definition.zombieStats(), definition.zombieSkins());
            case DE, BB, PR -> Standard30MapRules.of(kind, definition.id(), definition.displayName(),
                    definition.areas(), definition.startAreas(),
                    definition.zombieStats(), definition.zombieStatsByDifficulty(), definition.zombieSkins());
        };
    }
}
