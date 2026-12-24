package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.map.AreaDefinition;
import io.github.zombiesaa.core.map.MapKind;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.core.session.GameDifficulty;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * P7 R7-01 data-import gate: the bundled Dead End config must be loadable by
 * the strict loader with no schema warnings, keep every candidate flagged as
 * unconfirmed, expose the surveyed static counts and provide 30 sourced
 * EZ/NORMAL/RIP round totals.  This tests the data import only; it does not
 * claim that DE monster content (new kinds/AI/bosses) is implemented.
 */
public final class P7MapDataSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final long expected, final long actual, final String name) {
        if (expected != actual) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static InputStream resource(final String path) {
        final InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (in == null) {
            throw new AssertionError("FAIL: bundled resource missing: " + path);
        }
        return in;
    }

    private static MapDefinition loadDeadEnd(final List<String> warnings) throws Exception {
        try (InputStream in = resource("maps/deadend.yml")) {
            return MapLoader.load(in, warnings::add);
        }
    }

    private static void testDeadEndStaticImport() throws Exception {
        final List<String> warnings = new ArrayList<>();
        final MapDefinition de = loadDeadEnd(warnings);
        eq(0, warnings.size(), "deadend.yml loads with zero schema warnings: " + warnings);
        eq("deadend", de.id(), "map id");
        eq(MapKind.DE, de.kind(), "map kind inferred/explicit as Dead End");
        eq("Dead End", de.displayName(), "display name");
        eq("ZombiesDeadEnd", de.world(), "world key");
        eq(4, de.maxPlayers(), "max players");
        eq(17.5, de.spawn().x(), "spawn x");
        eq(67.0, de.spawn().y(), "spawn y");
        eq(23.5, de.spawn().z(), "spawn z");
        check(!de.spawnConfirmed(), "candidate spawn stays confirmed=false");
        eq(8, de.doors().size(), "8 surveyed doors imported");
        eq(30, de.windows().size(), "30 surveyed windows imported");
        eq(30, de.spawnPoints().size(), "30 window spawn points imported");
        eq(4, de.giantSpawnPoints().size(), "4 candidate giant spawn points imported");
        eq(8, de.areas().size(), "8 DE areas imported");
        check(de.isStartArea("alley"), "Alley is the configured always-active start area");
        check(!de.isStartArea("hotel"), "non-start room is door-gated, not always active");
        eq(19, de.components().size(), "19 executable components imported of 22 surveyed");

        final Set<String> areaIds = new HashSet<>();
        for (final AreaDefinition area : de.areas()) {
            areaIds.add(area.id());
        }
        check(areaIds.contains("alley") && areaIds.contains("roof_top") && areaIds.contains("power_station"),
                "area ids cover the surveyed room names");
        for (final WindowDefinition window : de.windows()) {
            check(!window.confirmed(), "window stays unconfirmed: " + window.id());
            check(!window.blocks().isEmpty(), "window has board blocks: " + window.id());
            check(window.trigger() != null, "window has a repair trigger: " + window.id());
            check(areaIds.contains(window.area()), "window area resolves: " + window.id() + " -> " + window.area());
        }
        for (final DoorDefinition door : de.doors()) {
            check(!door.confirmed(), "door stays unconfirmed: " + door.id());
            check(!door.blocks().isEmpty(), "door has candidate body blocks: " + door.id());
            check(areaIds.contains(door.area()), "door unlocks a known area: " + door.id() + " -> " + door.area());
        }
        for (final SpawnPointDefinition point : de.spawnPoints()) {
            check(!point.confirmed(), "spawn point stays unconfirmed");
            check(point.windowId() != null && !point.windowId().isBlank(), "spawn point links its window");
        }

        final Set<String> componentIds = new HashSet<>();
        for (final ComponentDefinition component : de.components()) {
            componentIds.add(component.id());
            check(!component.confirmed(), "component stays unconfirmed: " + component.id());
            if (component.type() == ComponentType.PERK_MACHINE) {
                check(PerkType.byId(component.perkId()) != null,
                        "perk_machine maps to a real PerkType: " + component.id());
            }
            if (component.type() == ComponentType.WEAPON_SHOP) {
                final WeaponType weapon = WeaponType.byId(component.weaponId());
                check(weapon == WeaponType.RIFLE || weapon == WeaponType.SHOTGUN,
                        "weapon_shop maps to an implemented base firearm: " + component.id());
            }
        }
        check(!componentIds.contains("weapon_shop_01"), "unsupported Sniper shop is not silently activated");
        check(!componentIds.contains("perk_machine_04"), "unsupported Flame Bullets machine is not silently activated");
        check(!componentIds.contains("perk_machine_05"), "unsupported Extra Weapon machine is not silently activated");
        check(componentIds.contains("perk_machine_07"), "Fast Revive candidate is imported");
        final ComponentDefinition fastRevive = de.components().stream()
                .filter(c -> c.id().equals("perk_machine_07")).findFirst().orElseThrow();
        eq("quick_revive", fastRevive.perkId(), "Fast Revive uses the real P6 PerkType id");
        eq(19, componentIds.size(), "component ids are unique");

        final MapRules rules = MapRuleResolver.forMap(de);
        eq(MapKind.DE, rules.kind(), "DE resolves to the Standard30 rule set");
        eq(30, rules.maxRound(), "Standard30 rule max round is 30");
        check(!rules.ufoEnabled(), "DE must not trigger AA UFO drops");
        check(!rules.endgameEnabled(), "DE must not trigger AA Endgame");
        eq("Dead End", rules.intro().mapName("en"), "DE intro uses its own display name");
        eq("alley", rules.areaAt(17.5, 23.5).orElseThrow().id(), "area resolution uses configured DE areas");
    }

    private static void testDeadEndRounds() throws Exception {
        final MapDefinition de = loadDeadEnd(new ArrayList<>());
        final GameDifficulty[] difficulties = {GameDifficulty.EZ, GameDifficulty.NORMAL, GameDifficulty.RIP};
        final int[] firstTotals = {8, 9, 10};
        final int[] lastTotals = {100, 101, 111};
        for (int i = 0; i < difficulties.length; i++) {
            final GameDifficulty difficulty = difficulties[i];
            final List<RoundDefinition> rounds = de.roundsByDifficulty().get(difficulty);
            eq(30, rounds.size(), "30 rounds for " + difficulty);
            eq(30, de.maxRound(difficulty), "max round 30 for " + difficulty);
            for (int n = 0; n < rounds.size(); n++) {
                final RoundDefinition round = rounds.get(n);
                eq(n + 1, round.number(), "round numbers contiguous for " + difficulty);
                check(!round.waves().isEmpty(), "round is non-empty: " + difficulty + " R" + round.number());
                int sum = 0;
                int previousAt = -1;
                for (final WaveDefinition wave : round.waves()) {
                    check(!wave.zombies().isEmpty(), "wave is non-empty: " + difficulty + " R" + round.number());
                    check(wave.atSeconds() > previousAt,
                            "wave times strictly ascend: " + difficulty + " R" + round.number());
                    previousAt = wave.atSeconds();
                    for (final int count : wave.zombies().values()) {
                        check(count > 0, "zombie count > 0");
                    }
                    sum += wave.zombies().values().stream().mapToInt(Integer::intValue).sum();
                }
                eq(round.totalZombies(), sum, "wave counts equal declared total: " + difficulty + " R" + round.number());
            }
            eq(firstTotals[i], rounds.get(0).totalZombies(), "R1 sourced total for " + difficulty);
            eq(lastTotals[i], rounds.get(29).totalZombies(), "R30 sourced total for " + difficulty);
        }
        // Sourced Boss-wave markers, mapped to existing kinds as P7 skeleton placeholders.
        final RoundDefinition r10Rip = de.round(10, GameDifficulty.RIP).orElseThrow();
        eq(4, r10Rip.waveCount(), "RIP R10 extends to wave 4 for the second Bombie");
        check(r10Rip.waves().get(3).zombies().containsKey(io.github.zombiesaa.core.content.ZombieKind.DA_BOMB),
                "RIP R10 wave 4 carries the mapped Bombie skeleton");
        final RoundDefinition r5Rip = de.round(5, GameDifficulty.RIP).orElseThrow();
        check(r5Rip.waves().get(2).zombies().containsKey(io.github.zombiesaa.core.content.ZombieKind.DA_BOMB),
                "RIP R5 wave 3 carries the mapped Bombie skeleton");
        for (final GameDifficulty difficulty : difficulties) {
            final RoundDefinition r30 = de.round(30, difficulty).orElseThrow();
            check(r30.waves().get(r30.waveCount() - 1).zombies()
                            .containsKey(io.github.zombiesaa.core.content.ZombieKind.GIANT),
                    "R30 last wave carries the mapped Broodmother skeleton for " + difficulty);
        }
    }

    private static void testConfigEnablesDeadEnd() throws Exception {
        final Map<String, Object> config;
        try (InputStream in = resource("config.yml");
             InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            config = new Yaml().load(reader);
        }
        final Object mapsRaw = config.get("maps");
        check(mapsRaw instanceof List<?>, "config.yml maps is a list");
        eq(List.of("aa", "deadend"), ((List<?>) mapsRaw).stream().map(String::valueOf).toList(),
                "config enables AA and Dead End in order");

        final MapRegistry registry = MapRegistry.loadAll(List.of("aa", "deadend"),
                path -> Thread.currentThread().getContextClassLoader().getResourceAsStream(path));
        eq(List.of("aa", "deadend"), registry.loadedIds(), "MapRegistry loads both bundled maps");
        eq(0, registry.failures().size(), "no map load failure");
        eq(0, registry.warnings().size(), "no schema warnings from bundled AA/DE maps: " + registry.warnings());
        eq(MapKind.DE, registry.get("deadend").orElseThrow().kind(), "registered DE kind");
    }

    public static void main(final String[] args) throws Exception {
        testDeadEndStaticImport();
        testDeadEndRounds();
        testConfigEnablesDeadEnd();
        System.out.println("P7_MAP_DATA_SELFTEST_PASS=" + passed);
    }
}
