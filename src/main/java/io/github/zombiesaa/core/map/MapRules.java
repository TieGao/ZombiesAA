package io.github.zombiesaa.core.map;

import java.util.List;
import java.util.Optional;

/**
 * Immutable, pure-JDK view of one active map's <b>rules</b> (R2-01): which
 * geometry and zombie overrides apply, whether AA-only systems are enabled,
 * the power-up schedule, the hotbar policy and the intro text profile.
 *
 * <p>This interface lives in {@code core.map} and depends only on the JDK and
 * the other {@code core.map} data types. Implementations
 * ({@code core.map.rules.AlienArcadiumRules},
 * {@code core.map.rules.Standard30MapRules}) never import Bukkit, Adventure,
 * command, runtime, components or the legacy {@code io.github.zombiesaa.map}
 * package. The legacy-to-core adapter ({@code map.MapRuleResolver}) builds a
 * rule set from a parsed {@code MapDefinition}.</p>
 *
 * <p><b>Two rule sets.</b></p>
 * <ul>
 *   <li><b>Alien Arcadium</b> ({@link MapKind#AA}): 105 rounds, AA boss
 *       rounds R25/R35/R56/R57/R101, AA's 12 power-up lock combinations,
 *       3 gun slots always, UFO airdrop and the World Ender / endgame enabled.
 *       {@code AlienArcadiumRules.create()} is also the safe default when no
 *       map is active (historical single-map runtime).</li>
 *   <li><b>Standard30</b> ({@link MapKind#DE}, {@link MapKind#BB},
 *       {@link MapKind#PR}): 30 rounds, clear rounds R5/R10/R15/R20/R25/R30,
 *       core boss rounds R10/R20/R30, two shared power-up patterns (no
 *       Shopping Spree), 2 gun slots (3 with Extra Weapon), no UFO, no
 *       Endgame. DE/BB/PR differ only in map id, display name and the yml
 *       data (areas, round tables, zombie overrides).</li>
 * </ul>
 *
 * <p><b>Area lookup fallback.</b> {@link #areaAt(double, double)} and
 * {@link #areaNameAt(double, double, String)} use the configured
 * {@link #areas()} in YAML order (containment first, then nearest centre —
 * the legacy {@code AARegions} algorithm). When {@link #areas()} is empty,
 * they return empty / {@code ""}: pure rules carry no hard-coded legacy
 * geometry. AA's historical four-room geometry then comes from the adapter:
 * {@code MapRuleResolver} hands over {@code MapDefinition.areas()} (the P1
 * yml data) and the runtime keeps the {@code MapDefinition}/{@code AARegions}
 * fallback for legacy-constructed definitions without areas.</p>
 */
public interface MapRules {

    /** Map kind: {@code AA} for Alien Arcadium, {@code DE}/{@code BB}/{@code PR} for Standard30. */
    MapKind kind();

    /** Configured map id (e.g. {@code aa}, {@code deadend}); used for logging and registry lookup. */
    String mapId();

    /** Configured display name (e.g. {@code Alien Arcadium}, {@code Dead End}); never blank for resolved maps. */
    String displayName();

    /** Configured areas in YAML order (the order that decides overlap resolution); may be empty. */
    List<AreaDefinition> areas();

    /** Configured always-active start areas; may be empty (AA legacy default is handled by {@link #isStartArea(String)}). */
    List<StartArea> startAreas();

    /**
     * Whether the central-UFO / airdrop system ({@code UfoDropRules}, R10+
     * in AA) may run on this map. AA: {@code true}. Standard30: {@code false}.
     */
    boolean ufoEnabled();

    /**
     * Whether the AA World Ender / Endgame system may run on this map.
     * AA: {@code true}. Standard30: {@code false} (the 30-round maps must
     * never trigger AA's R101 endgame / World Ender spawn).
     */
    boolean endgameEnabled();

    /**
     * Maximum round this rule set defines behaviour for: AA 105, Standard30
     * 30. This is the rule set's design horizon; the playable rounds of a
     * concrete map still come from {@code MapDefinition.rounds(difficulty)}.
     */
    int maxRound();

    /** Power-up schedule policy for this map (pure, stateless, deterministic). */
    PowerUpPolicy powerUps();

    /** Hotbar slot policy for this map (AA 3 gun slots; Standard30 2 or 3 with Extra Weapon). */
    HotbarPolicy hotbar();

    /** Bilingual intro / waiting-lobby text profile for this map. */
    MapIntroProfile intro();

    /**
     * Stat override for a zombie kind id (case/separator tolerant, same
     * normalisation as {@code MapDefinition.zombieStat}); empty when the map
     * defines none or {@code kindId} is null/blank.
     */
    Optional<ZombieStatOverride> zombieStat(String kindId);

    /**
     * Difficulty-scoped stat override (P7 R7-02): a {@code zombie-stats} entry
     * with {@code difficulty: ez|normal|rip} wins for that difficulty; when none
     * exists for {@code difficulty}, falls back to the map-wide
     * {@link #zombieStat(String)} entry, then {@link Optional#empty()}.
     */
    default Optional<ZombieStatOverride> zombieStat(
            final io.github.zombiesaa.core.session.GameDifficulty difficulty,
            final String kindId) {
        return zombieStat(kindId);
    }

    /**
     * Appearance/skin override for a zombie kind id; empty means "use the
     * base appearance", matching {@code MapDefinition.zombieSkin}.
     */
    Optional<String> zombieSkin(String kindId);

    /** Core boss rounds of this map's power-up policy (see {@link PowerUpPolicy#bossRounds()}); ascending. */
    default List<Integer> bossRounds() {
        return powerUps().bossRounds();
    }

    /**
     * Rounds that suppress scheduled power-ups and clear floor drops
     * ({@link PowerUpPolicy#clearRounds()}); ascending. AA: its five boss
     * rounds. Standard30: R5/R10/R15/R20/R25/R30.
     */
    default List<Integer> clearRounds() {
        return powerUps().clearRounds();
    }

    /**
     * Whether {@code round} is a core boss round. AA: R25/R35/R56/R57/R101.
     * Standard30: R10/R20/R30. Scheduling code must use
     * {@link #clearsPowerUps(int)}, because Standard30's R5/R15/R25 clear
     * items without being core boss rounds.
     */
    default boolean isBossRound(final int round) {
        return powerUps().isBossRound(round);
    }

    /** Whether scheduled power-ups are suppressed and floor drops cleared on {@code round}. */
    default boolean clearsPowerUps(final int round) {
        return powerUps().clearsPowerUps(round);
    }

    /**
     * Area containing the block at {@code floor(x), floor(z)} — first match
     * in {@link #areas()} order wins — or, when no area contains it, the area
     * with the nearest centre to the un-floored {@code (x, z)} (squared
     * Euclidean distance; ties keep the earlier entry). Empty when
     * {@link #areas()} is empty. Exact copy of the legacy
     * {@code MapDefinition.areaAt} algorithm.
     */
    default Optional<AreaDefinition> areaAt(final double x, final double z) {
        final List<AreaDefinition> configured = areas();
        if (configured.isEmpty()) {
            return Optional.empty();
        }
        final int blockX = (int) Math.floor(x);
        final int blockZ = (int) Math.floor(z);
        AreaDefinition nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (final AreaDefinition area : configured) {
            if (area.contains(blockX, blockZ)) {
                return Optional.of(area);
            }
            final double dx = x - area.centerX();
            final double dz = z - area.centerZ();
            final double distance = dx * dx + dz * dz;
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = area;
            }
        }
        return Optional.ofNullable(nearest);
    }

    /** Configured area with the given id (trimmed, case/separator tolerant); empty when none. */
    default Optional<AreaDefinition> areaById(final String areaId) {
        final String wanted = StartArea.normalize(areaId);
        if (wanted.isEmpty()) {
            return Optional.empty();
        }
        for (final AreaDefinition area : areas()) {
            if (StartArea.normalize(area.id()).equals(wanted)) {
                return Optional.of(area);
            }
        }
        return Optional.empty();
    }

    /**
     * Localised display name of the area at {@code (x, z)}; {@code ""} when
     * the map has no configured areas (see the class Javadoc on the AA
     * legacy fallback handled by the adapter/runtime).
     */
    default String areaNameAt(final double x, final double z, final String lang) {
        final Optional<AreaDefinition> area = areaAt(x, z);
        return area.map(value -> value.displayName(lang)).orElse("");
    }

    /**
     * Whether {@code area} is an always-active start area. Configured
     * {@link #startAreas()} win when non-empty; when empty, AA keeps the
     * historical {@code park_entrance} default and Standard30 has none (a
     * Standard30 map that needs start areas must configure them in its yml).
     */
    default boolean isStartArea(final String area) {
        final String normalized = StartArea.normalize(area);
        if (normalized.isEmpty()) {
            return false;
        }
        final List<StartArea> configured = startAreas();
        if (!configured.isEmpty()) {
            for (final StartArea startArea : configured) {
                if (startArea.matches(normalized)) {
                    return true;
                }
            }
            return false;
        }
        return kind() == MapKind.AA && "park_entrance".equals(normalized);
    }
}
