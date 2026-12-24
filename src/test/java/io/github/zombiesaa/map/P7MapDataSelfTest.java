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
        eq(List.of("aa", "deadend", "badblood", "prison"), ((List<?>) mapsRaw).stream().map(String::valueOf).toList(),
                "config enables AA, Dead End, Bad Blood and Prison in order");

        final MapRegistry registry = MapRegistry.loadAll(List.of("aa", "deadend", "badblood", "prison"),
                path -> Thread.currentThread().getContextClassLoader().getResourceAsStream(path));
        eq(List.of("aa", "deadend", "badblood", "prison"), registry.loadedIds(),
                "MapRegistry loads all four bundled maps");
        eq(0, registry.failures().size(), "no map load failure");
        eq(0, registry.warnings().size(), "no schema warnings from bundled AA/DE/BB/PR maps: " + registry.warnings());
        eq(MapKind.DE, registry.get("deadend").orElseThrow().kind(), "registered DE kind");
        eq(MapKind.BB, registry.get("badblood").orElseThrow().kind(), "registered BB kind");
        eq(MapKind.PR, registry.get("prison").orElseThrow().kind(), "registered PR kind");
    }

    private static MapDefinition loadBadBlood(final List<String> warnings) throws Exception {
        try (InputStream in = resource("maps/badblood.yml")) {
            return MapLoader.load(in, warnings::add);
        }
    }

    private static void testBadBloodStaticImport() throws Exception {
        final List<String> warnings = new ArrayList<>();
        final MapDefinition bb = loadBadBlood(warnings);
        eq(0, warnings.size(), "badblood.yml loads with zero schema warnings: " + warnings);
        eq("badblood", bb.id(), "BB map id");
        eq(MapKind.BB, bb.kind(), "BB kind");
        eq("Bad Blood", bb.displayName(), "BB display name");
        eq("ZombiesBadBlood", bb.world(), "BB world key");
        eq(4, bb.maxPlayers(), "BB max players");
        eq(16.5, bb.spawn().x(), "BB spawn x");
        eq(68.0, bb.spawn().y(), "BB spawn y");
        eq(-3.5, bb.spawn().z(), "BB spawn z");
        check(bb.spawnConfirmed(), "BB spawn is the A-level level.dat/live-probe confirmed point");
        eq(9, bb.areas().size(), "BB 9 surveyed areas imported");
        check(bb.isStartArea("courtyard"), "Courtyard is the BB start area");
        eq(7, bb.doors().size(), "BB 7 candidate doors imported");
        eq(31, bb.windows().size(), "BB 31 real attack windows imported");
        eq(31, bb.spawnPoints().size(), "BB 31 window spawn points linked");
        eq(19, bb.components().size(), "BB 19 executable components of 25 candidates");

        final Set<String> areaIds = new HashSet<>();
        for (final AreaDefinition area : bb.areas()) {
            areaIds.add(area.id());
        }
        for (final WindowDefinition window : bb.windows()) {
            check(!window.confirmed(), "BB window stays unconfirmed: " + window.id());
            check(!window.blocks().isEmpty() && window.trigger() != null, "BB window has blocks+trigger: " + window.id());
            check(areaIds.contains(window.area()), "BB window area resolves: " + window.id());
        }
        for (final DoorDefinition door : bb.doors()) {
            check(!door.confirmed(), "BB door stays unconfirmed: " + door.id());
            check(!door.blocks().isEmpty(), "BB door has candidate body blocks: " + door.id());
            check(areaIds.contains(door.area()), "BB door unlocks a known area: " + door.id());
        }
        for (final SpawnPointDefinition point : bb.spawnPoints()) {
            check(!point.confirmed(), "BB spawn point stays unconfirmed");
            check(point.windowId() != null && !point.windowId().isBlank(), "BB spawn point links its window");
        }
        final Set<String> ids = new HashSet<>();
        for (final ComponentDefinition component : bb.components()) {
            ids.add(component.id());
            check(!component.confirmed(), "BB component stays unconfirmed: " + component.id());
            if (component.type() == ComponentType.PERK_MACHINE) {
                check(PerkType.byId(component.perkId()) != null,
                        "BB perk_machine maps to a real PerkType: " + component.id());
            }
            if (component.type() == ComponentType.WEAPON_SHOP) {
                final WeaponType weapon = WeaponType.byId(component.weaponId());
                check(weapon == WeaponType.RIFLE || weapon == WeaponType.SHOTGUN,
                        "BB weapon_shop maps to an implemented base firearm: " + component.id());
            }
        }
        for (final String skipped : List.of("mansion_armorShop", "crypts_armorShop", "library_armorShop",
                "dungeon_armorShop", "library_perkMachine", "dungeon_weaponShop")) {
            check(!ids.contains(skipped), "BB pending candidate is not silently activated: " + skipped);
        }
        check(ids.contains("courtyard_perkMachine") && ids.contains("mansion_perkMachine")
                        && ids.contains("crypts_perkMachine") && ids.contains("dungeon_perkMachine")
                        && ids.contains("balcony_perkMachine"),
                "BB five implemented perk machines imported");

        final MapRules rules = MapRuleResolver.forMap(bb);
        eq(MapKind.BB, rules.kind(), "BB resolves to the Standard30 rule set");
        eq(30, rules.maxRound(), "BB rule max round is 30");
        check(!rules.ufoEnabled() && !rules.endgameEnabled(), "BB must not trigger AA UFO/Endgame");
        eq("Bad Blood", rules.intro().mapName("en"), "BB intro uses its own display name");
    }

    private static void testBadBloodRounds() throws Exception {
        final MapDefinition bb = loadBadBlood(new ArrayList<>());
        final GameDifficulty[] difficulties = {GameDifficulty.EZ, GameDifficulty.NORMAL, GameDifficulty.RIP};
        final int[] firstTotals = {9, 11, 13};
        final int[] lastTotals = {70, 76, 83};
        for (int i = 0; i < difficulties.length; i++) {
            final GameDifficulty difficulty = difficulties[i];
            final List<RoundDefinition> rounds = bb.roundsByDifficulty().get(difficulty);
            eq(30, rounds.size(), "BB 30 rounds for " + difficulty);
            for (int n = 0; n < rounds.size(); n++) {
                final RoundDefinition round = rounds.get(n);
                eq(n + 1, round.number(), "BB round numbers contiguous for " + difficulty);
                int sum = 0;
                int previousAt = -1;
                for (final WaveDefinition wave : round.waves()) {
                    check(!wave.zombies().isEmpty(), "BB wave non-empty: " + difficulty + " R" + round.number());
                    check(wave.atSeconds() > previousAt, "BB wave times ascend: " + difficulty + " R" + round.number());
                    previousAt = wave.atSeconds();
                    sum += wave.zombies().values().stream().mapToInt(Integer::intValue).sum();
                }
                eq(round.totalZombies(), sum, "BB wave counts equal total: " + difficulty + " R" + round.number());
            }
            eq(firstTotals[i], rounds.get(0).totalZombies(), "BB R1 sourced total for " + difficulty);
            eq(lastTotals[i], rounds.get(29).totalZombies(), "BB R30 sourced total for " + difficulty);
        }
        final io.github.zombiesaa.core.content.ZombieKind kingSlime = io.github.zombiesaa.core.content.ZombieKind.BLOB;
        final io.github.zombiesaa.core.content.ZombieKind witherKind = io.github.zombiesaa.core.content.ZombieKind.WORLD_ENDER;
        final RoundDefinition r10Rip = bb.round(10, GameDifficulty.RIP).orElseThrow();
        check(r10Rip.waves().get(2).zombies().getOrDefault(kingSlime, 0) >= 2,
                "BB RIP R10 wave 3 carries at least the two mapped King Slime skeletons");
        final RoundDefinition r20Rip = bb.round(20, GameDifficulty.RIP).orElseThrow();
        check(r20Rip.waves().get(0).zombies().containsKey(witherKind), "BB RIP R20 wave 1 carries mapped Wither");
        for (final GameDifficulty difficulty : difficulties) {
            final RoundDefinition r30 = bb.round(30, difficulty).orElseThrow();
            check(r30.waves().stream().anyMatch(w -> w.zombies().containsKey(witherKind)),
                    "BB R30 carries mapped Herobrine skeleton for " + difficulty);
        }
    }

    private static MapDefinition loadPrison(final List<String> warnings) throws Exception {
        try (InputStream in = resource("maps/prison.yml")) {
            return MapLoader.load(in, warnings::add);
        }
    }

    private static void testPrisonStaticImport() throws Exception {
        final List<String> warnings = new ArrayList<>();
        final MapDefinition pr = loadPrison(warnings);
        eq(0, warnings.size(), "prison.yml loads with zero schema warnings: " + warnings);
        eq("prison", pr.id(), "PR map id");
        eq(MapKind.PR, pr.kind(), "PR kind");
        eq("Prison", pr.displayName(), "PR display name");
        eq("ZombiesPrison", pr.world(), "PR world key");
        eq(4, pr.maxPlayers(), "PR max players");
        eq(75.5, pr.spawn().x(), "PR recommended spawn x");
        eq(71.0, pr.spawn().y(), "PR recommended spawn y");
        eq(0.5, pr.spawn().z(), "PR recommended spawn z");
        check(!pr.spawnConfirmed(), "PR recommended spawn stays unconfirmed");
        eq(24, pr.areas().size(), "PR 24 approximate rooms");
        check(pr.isStartArea("cell_blocks"), "PR start area is cell_blocks");
        eq(8, pr.doors().size(), "PR 8 of 10 door candidates active (2 need trigger/blocker)");
        eq(52, pr.windows().size(), "PR 52 detected window candidates");
        eq(58, pr.spawnPoints().size(), "PR 58 window spawn points linked (4 in CELL_BLOCKS have no detected panel)");
        eq(9, pr.components().size(), "PR 9 of 32 candidates are catalogue-executable");

        final Set<String> areaIds = new HashSet<>();
        for (final AreaDefinition area : pr.areas()) {
            areaIds.add(area.id());
        }
        final Set<String> windowIds = new HashSet<>();
        int unassigned = 0;
        for (final WindowDefinition window : pr.windows()) {
            windowIds.add(window.id());
            check(!window.confirmed(), "PR window stays unconfirmed: " + window.id());
            check(!window.blocks().isEmpty() && window.trigger() != null, "PR window has blocks+trigger: " + window.id());
            if (window.area().isEmpty()) {
                unassigned++;
            } else {
                check(areaIds.contains(window.area()), "PR window area resolves: " + window.id());
            }
        }
        eq(3, unassigned, "3 UNASSIGNED confidence-C windows keep an empty area (no invented room)");
        for (final DoorDefinition door : pr.doors()) {
            check(!door.confirmed(), "PR door stays unconfirmed: " + door.id());
            check(!door.blocks().isEmpty(), "PR door has a placeholder marker block: " + door.id());
            check(areaIds.contains(door.area()), "PR door unlocks a known area: " + door.id());
        }
        final Set<String> linkedWindows = new HashSet<>();
        for (final SpawnPointDefinition point : pr.spawnPoints()) {
            check(!point.confirmed(), "PR spawn point stays unconfirmed");
            check(windowIds.contains(point.windowId()), "PR spawn point links a real detected window: " + point.windowId());
            linkedWindows.add(point.windowId());
        }
        check(linkedWindows.size() >= 45, "PR spawn points cover the detected rooms' windows");

        final Set<String> ids = new HashSet<>();
        for (final ComponentDefinition component : pr.components()) {
            ids.add(component.id());
            check(!component.confirmed(), "PR component stays unconfirmed: " + component.id());
            if (component.type() == ComponentType.PERK_MACHINE) {
                check(PerkType.byId(component.perkId()) != null,
                        "PR perk_machine maps to a real PerkType: " + component.id());
            }
            if (component.type() == ComponentType.WEAPON_SHOP) {
                final WeaponType weapon = WeaponType.byId(component.weaponId());
                check(weapon == WeaponType.RIFLE || weapon == WeaponType.SHOTGUN,
                        "PR weapon_shop maps to an implemented base firearm: " + component.id());
            }
        }
        long perkCount = pr.components().stream().filter(c -> c.type() == ComponentType.PERK_MACHINE).count();
        eq(4, perkCount, "PR 4 supported perk machines (Flame Bullets is not invented)");
        check(pr.components().stream().noneMatch(c -> c.id().contains("sniper")),
                "PR Sniper shop is not silently activated");

        final MapRules rules = MapRuleResolver.forMap(pr);
        eq(MapKind.PR, rules.kind(), "PR resolves to the Standard30 rule set");
        eq(30, rules.maxRound(), "PR rule max round is 30");
        check(!rules.ufoEnabled() && !rules.endgameEnabled(), "PR must not trigger AA UFO/Endgame");
        eq("Prison", rules.intro().mapName("en"), "PR intro uses its own display name");
    }

    private static void testPrisonRounds() throws Exception {
        final MapDefinition pr = loadPrison(new ArrayList<>());
        final GameDifficulty[] difficulties = {GameDifficulty.EZ, GameDifficulty.NORMAL, GameDifficulty.RIP};
        final int[] firstTotals = {8, 8, 9};
        final int[] lastTotals = {1, 1, 2};
        for (int i = 0; i < difficulties.length; i++) {
            final GameDifficulty difficulty = difficulties[i];
            final List<RoundDefinition> rounds = pr.roundsByDifficulty().get(difficulty);
            eq(30, rounds.size(), "PR 30 rounds for " + difficulty);
            for (int n = 0; n < rounds.size(); n++) {
                final RoundDefinition round = rounds.get(n);
                eq(n + 1, round.number(), "PR round numbers contiguous for " + difficulty);
                int sum = 0;
                int previousAt = -1;
                for (final WaveDefinition wave : round.waves()) {
                    check(!wave.zombies().isEmpty(), "PR wave non-empty: " + difficulty + " R" + round.number());
                    check(wave.atSeconds() > previousAt, "PR wave times ascend: " + difficulty + " R" + round.number());
                    previousAt = wave.atSeconds();
                    sum += wave.zombies().values().stream().mapToInt(Integer::intValue).sum();
                }
                eq(round.totalZombies(), sum, "PR wave counts equal total: " + difficulty + " R" + round.number());
            }
            eq(firstTotals[i], rounds.get(0).totalZombies(), "PR R1 sourced total for " + difficulty);
            eq(lastTotals[i], rounds.get(29).totalZombies(), "PR R30 sourced total for " + difficulty);
        }
        final RoundDefinition r10 = pr.round(10, GameDifficulty.NORMAL).orElseThrow();
        check(r10.waves().get(r10.waveCount() - 1).zombies()
                        .containsKey(io.github.zombiesaa.core.content.ZombieKind.GUARDIAN_ZOMBIE),
                "PR R10 last wave carries mapped Angry Prisoner Zombie skeleton");
        final RoundDefinition r20 = pr.round(20, GameDifficulty.RIP).orElseThrow();
        check(r20.waves().get(r20.waveCount() - 1).zombies()
                        .containsKey(io.github.zombiesaa.core.content.ZombieKind.PIG_ZOMBIE),
                "PR R20 last wave carries mapped Corrupted Pigman skeleton");
        final RoundDefinition r30 = pr.round(30, GameDifficulty.RIP).orElseThrow();
        check(r30.waves().get(r30.waveCount() - 1).zombies()
                        .containsKey(io.github.zombiesaa.core.content.ZombieKind.IRON_GOLEM),
                "PR R30 last wave carries mapped Warden skeleton");
    }

    public static void main(final String[] args) throws Exception {
        testDeadEndStaticImport();
        testDeadEndRounds();
        testBadBloodStaticImport();
        testBadBloodRounds();
        testPrisonStaticImport();
        testPrisonRounds();
        testConfigEnablesDeadEnd();
        System.out.println("P7_MAP_DATA_SELFTEST_PASS=" + passed);
    }
}
