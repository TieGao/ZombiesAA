package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.map.AreaDefinition;
import io.github.zombiesaa.core.map.MapKind;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.runtime.zombie.ZombieOverridePolicy;
import io.github.zombiesaa.zombie.DeadEndMobRules;
import io.github.zombiesaa.zombie.ZombieAppearance;
import io.github.zombiesaa.zombie.ZombieTags;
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
        eq(0, de.giantSpawnPoints().size(),
                "DE giant-spawn-points omitted so bosses/mobs spawn from windows (not AA street points)");
        eq(8, de.areas().size(), "8 DE areas imported");
        check(de.isStartArea("alley"), "Alley is the configured always-active start area");
        check(!de.isStartArea("hotel"), "non-start room is door-gated, not always active");
        // P7 R7-02 completion: all 22 surveyed Dead End components are now
        // executable (the Sniper shop + Flame Bullets + Extra Weapon machines
        // were added in Slice 5).
        eq(22, de.components().size(), "22 executable components imported of 22 surveyed");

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
                check(weapon == WeaponType.RIFLE || weapon == WeaponType.SHOTGUN
                                || weapon == WeaponType.SNIPER,
                        "weapon_shop maps to an implemented base firearm: " + component.id());
            }
        }
        check(componentIds.contains("weapon_shop_01"), "Sniper shop is activated (P7 R7-02 Slice 5)");
        check(componentIds.contains("perk_machine_04"), "Flame Bullets machine is activated (P7 R7-02 Slice 5)");
        check(componentIds.contains("perk_machine_05"), "Extra Weapon machine is activated (P7 R7-02 Slice 5)");
        final ComponentDefinition sniperShop = de.components().stream()
                .filter(c -> c.id().equals("weapon_shop_01")).findFirst().orElseThrow();
        eq("sniper", sniperShop.weaponId(), "weapon_shop_01 sells the map-only Sniper");
        eq(750L, sniperShop.cost(), "Sniper shop price is the dead_end.json 750 Gold");
        eq(new BlockPos(1, 76, 24), sniperShop.trigger(), "Sniper shop trigger is the surveyed oak_wall_sign");
        final ComponentDefinition flameBullets = de.components().stream()
                .filter(c -> c.id().equals("perk_machine_04")).findFirst().orElseThrow();
        eq("flame_bullets", flameBullets.perkId(), "perk_machine_04 sells Flame Bullets");
        eq(500L, flameBullets.cost(), "Flame Bullets price is the dead_end.json 500 Gold");
        eq(new BlockPos(9, 69, 5), flameBullets.trigger(), "Flame Bullets trigger is the surveyed stone_button");
        final ComponentDefinition extraWeapon = de.components().stream()
                .filter(c -> c.id().equals("perk_machine_05")).findFirst().orElseThrow();
        eq("extra_weapon", extraWeapon.perkId(), "perk_machine_05 sells Extra Weapon");
        eq(500L, extraWeapon.cost(), "Extra Weapon price is the dead_end.json 500 Gold");
        eq(new BlockPos(41, 76, 45), extraWeapon.trigger(), "Extra Weapon trigger is the surveyed stone_button");
        eq(3L, de.components().stream().filter(c -> c.type() == ComponentType.WEAPON_SHOP).count(),
                "DE has three weapon shops (Sniper / Shotgun / Rifle)");
        eq(7L, de.components().stream().filter(c -> c.type() == ComponentType.PERK_MACHINE).count(),
                "DE has all seven perk machines");
        check(componentIds.contains("perk_machine_07"), "Fast Revive candidate is imported");
        final ComponentDefinition fastRevive = de.components().stream()
                .filter(c -> c.id().equals("perk_machine_07")).findFirst().orElseThrow();
        eq("quick_revive", fastRevive.perkId(), "Fast Revive uses the real P6 PerkType id");
        eq(22, componentIds.size(), "component ids are unique");

        final MapRules rules = MapRuleResolver.forMap(de);
        eq(MapKind.DE, rules.kind(), "DE resolves to the Standard30 rule set");
        eq(30, rules.maxRound(), "Standard30 rule max round is 30");
        check(!rules.ufoEnabled(), "DE must not trigger AA UFO drops");
        check(!rules.endgameEnabled(), "DE must not trigger AA Endgame");
        eq("Dead End", rules.intro().mapName("en"), "DE intro uses its own display name");
        eq("alley", rules.areaAt(17.5, 23.5).orElseThrow().id(), "area resolution uses configured DE areas");

        // P7 R7-02: 14 DE profiles mapped 1:1 from 14 existing ZombieKind slots
        // to 14 de_* ZombieAppearance ids via zombie-skins.
        eq(14, de.zombieSkins().size(), "14 DE zombie-skins overrides configured");
        final Set<io.github.zombiesaa.core.content.ZombieKind> mappedSlots = new HashSet<>();
        for (final var entry : de.zombieSkins().entrySet()) {
            final io.github.zombiesaa.core.content.ZombieKind slot = io.github.zombiesaa.core.content.ZombieKind.byId(entry.getKey());
            check(slot != null, "skin override key is a real ZombieKind slot: " + entry.getKey());
            mappedSlots.add(slot);
            check(DeadEndMobRules.isProfileId(entry.getValue()), "skin value is a DE profile id: " + entry.getValue());
            check(ZombieAppearance.byId(entry.getValue()) != null, "skin appearance registered: " + entry.getValue());
            final ZombieAppearance effective = ZombieOverridePolicy.appearance(rules, slot);
            eq(entry.getValue(), effective.id(), "spawn appearance uses the DE profile skin for slot " + entry.getKey());
            eq(entry.getValue(), ZombieOverridePolicy.profileIdFor(rules, slot),
                    "spawn profileId matches the DE skin id for " + entry.getKey());
        }
        eq(14, mappedSlots.size(), "14 distinct ZombieKind slots used (no slot collisions between profiles)");
        for (final String profile : DeadEndMobRules.profileIds()) {
            check(de.zombieSkins().containsValue(profile), "every DE profile id is mapped in zombie-skins: " + profile);
        }
        // AA slots not remapped on DE keep no profile tag.
        eq(null, ZombieOverridePolicy.profileIdFor(rules, io.github.zombiesaa.core.content.ZombieKind.GHAST),
                "unmapped kind on DE has no profile tag");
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
        // Wave times come from zombiesutils mod ticks for ALL tiers.
        final RoundDefinition ezR1 = de.round(1, GameDifficulty.EZ).orElseThrow();
        eq(List.of(10, 20), ezR1.waves().stream().map(WaveDefinition::atSeconds).toList(),
                "DE EZ R1 wave times come from mod ticks [200, 400] = [10, 20]s");
        final RoundDefinition ezR10 = de.round(10, GameDifficulty.EZ).orElseThrow();
        eq(List.of(10, 24, 45), ezR10.waves().stream().map(WaveDefinition::atSeconds).toList(),
                "DE EZ R10 wave times [10, 24, 45]s from mod ticks");
        // EZ per-wave counts come straight from zombiesutils N data (R6 18 / R12 30,
        // vs NamuWiki summary 16 / 26 — documented in yml header).
        eq(18, de.round(6, GameDifficulty.EZ).orElseThrow().totalZombies(), "EZ R6 uses mod exact count 18");
        eq(30, de.round(12, GameDifficulty.EZ).orElseThrow().totalZombies(), "EZ R12 uses mod exact count 30");
        // H/R use NamuWiki B-tier totals (mod counts are -1).
        eq(26, de.round(6, GameDifficulty.NORMAL).orElseThrow().totalZombies(), "NORMAL R6 uses NamuWiki H total 26");
        eq(32, de.round(6, GameDifficulty.RIP).orElseThrow().totalZombies(), "RIP R6 uses NamuWiki R total 32");

        // DE boss profiles: Bombie -> molten_zombie slot, Inferno -> fire_lord slot,
        // Broodmother -> worm_zombie slot.
        final io.github.zombiesaa.core.content.ZombieKind bombieSlot = io.github.zombiesaa.core.content.ZombieKind.MOLTEN_ZOMBIE;
        final io.github.zombiesaa.core.content.ZombieKind infernoSlot = io.github.zombiesaa.core.content.ZombieKind.FIRE_LORD;
        final io.github.zombiesaa.core.content.ZombieKind broodSlot = io.github.zombiesaa.core.content.ZombieKind.WORM_ZOMBIE;
        eq(1L, (long) ezR10.waves().get(2).zombies().getOrDefault(bombieSlot, 0),
                "EZ R10 wave 3 (45s) has Bombie boss profile in its slot");
        check(!ezR10.waves().get(0).zombies().containsKey(bombieSlot)
                        && !ezR10.waves().get(1).zombies().containsKey(bombieSlot),
                "EZ R10 has no early Bombie boss outside its mod BOSS wave");
        check(de.round(20, GameDifficulty.EZ).orElseThrow().waves().get(2).zombies().containsKey(infernoSlot),
                "EZ R20 wave 3 (49s) carries Inferno boss slot");
        final RoundDefinition r10Rip = de.round(10, GameDifficulty.RIP).orElseThrow();
        eq(3, r10Rip.waveCount(), "RIP R10 has the 3 mod waves [10,24,45]");
        eq(1L, (long) r10Rip.waves().get(1).zombies().getOrDefault(bombieSlot, 0), "RIP R10 wave 2 (24s) has 1 Bombie");
        eq(1L, (long) r10Rip.waves().get(2).zombies().getOrDefault(bombieSlot, 0), "RIP R10 wave 3 (45s) has 1 Bombie");
        final RoundDefinition r5Rip = de.round(5, GameDifficulty.RIP).orElseThrow();
        check(r5Rip.waves().get(2).zombies().containsKey(bombieSlot),
                "RIP R5 wave 3 carries Bombie (sourced RIP R5 Bombie spawn)");
        check(!de.round(5, GameDifficulty.EZ).orElseThrow().waves().stream()
                        .anyMatch(w -> w.zombies().containsKey(bombieSlot)),
                "EZ R5 has no Bombie boss (sourced EZ R5 non-boss clear round)");
        check(de.round(15, GameDifficulty.RIP).orElseThrow().waves().get(2).zombies().containsKey(infernoSlot),
                "RIP R15 carries Bombie at w2 and Inferno at w3");
        for (final GameDifficulty difficulty : difficulties) {
            final RoundDefinition r30 = de.round(30, difficulty).orElseThrow();
            check(r30.waves().get(r30.waveCount() - 1).zombies().containsKey(broodSlot),
                    "R30 last wave carries Broodmother boss slot for " + difficulty);
        }
        // Every kind referenced in DE rounds has a DE skin mapping.
        for (final GameDifficulty difficulty : difficulties) {
            for (final RoundDefinition round : de.roundsByDifficulty().get(difficulty)) {
                for (final var wave : round.waves()) {
                    for (final var kind : wave.zombies().keySet()) {
                        check(de.zombieSkins().containsKey(kind.id()),
                                "DE round kind is skin-mapped: " + kind.id() + " in R" + round.number());
                    }
                }
            }
        }
    }

    private static void testDeadEndStatsAndPureRules() throws Exception {
        final MapDefinition de = loadDeadEnd(new ArrayList<>());
        final MapRules rules = MapRuleResolver.forMap(de);
        // Sourced difficulty-scoped boss HP: EZ=N, NORMAL=H, RIP.
        eq(240.0, rules.zombieStat(GameDifficulty.EZ, "molten_zombie").orElseThrow().hp(1).orElseThrow(),
                "Bombie EZ HP 240");
        eq(550.0, rules.zombieStat(GameDifficulty.NORMAL, "molten_zombie").orElseThrow().hp(1).orElseThrow(),
                "Bombie NORMAL HP 550");
        eq(750.0, rules.zombieStat(GameDifficulty.RIP, "molten_zombie").orElseThrow().hp(1).orElseThrow(),
                "Bombie RIP HP 750");
        eq(330.0, rules.zombieStat(GameDifficulty.EZ, "fire_lord").orElseThrow().hp(1).orElseThrow(),
                "Inferno EZ HP 330");
        eq(550.0, rules.zombieStat(GameDifficulty.NORMAL, "fire_lord").orElseThrow().hp(1).orElseThrow(),
                "Inferno NORMAL HP 550");
        eq(750.0, rules.zombieStat(GameDifficulty.RIP, "fire_lord").orElseThrow().hp(1).orElseThrow(),
                "Inferno RIP HP 750");
        eq(520.0, rules.zombieStat(GameDifficulty.EZ, "worm_zombie").orElseThrow().hp(1).orElseThrow(),
                "Broodmother EZ HP 520");
        eq(550.0, rules.zombieStat(GameDifficulty.NORMAL, "worm_zombie").orElseThrow().hp(1).orElseThrow(),
                "Broodmother NORMAL HP 550");
        eq(750.0, rules.zombieStat(GameDifficulty.RIP, "worm_zombie").orElseThrow().hp(1).orElseThrow(),
                "Broodmother RIP HP 750");
        eq(40.0, rules.zombieStat(GameDifficulty.EZ, "blaze").orElseThrow().hp(1).orElseThrow(), "DE Blaze EZ 40 HP");
        eq(48.0, rules.zombieStat(GameDifficulty.NORMAL, "blaze").orElseThrow().hp(1).orElseThrow(), "DE Blaze NORMAL 48 HP");
        eq(55.0, rules.zombieStat(GameDifficulty.RIP, "blaze").orElseThrow().hp(1).orElseThrow(), "DE Blaze RIP 55 HP");
        eq(0.0, rules.zombieStat(GameDifficulty.EZ, "blaze").orElseThrow().speed(10).orElseThrow(),
                "DE Blaze movement speed override 0 (stationary)");
        // Regular DE mob HP uses shared floor table across all difficulties.
        for (final GameDifficulty d : new GameDifficulty[]{GameDifficulty.EZ, GameDifficulty.NORMAL, GameDifficulty.RIP}) {
            eq(20.0, ZombieOverridePolicy.maxHealth(rules, d, io.github.zombiesaa.core.content.ZombieKind.ALIEN, 1, 999.0),
                    "DE Zombie shared R1 HP 20 for " + d);
            eq(45.0, ZombieOverridePolicy.maxHealth(rules, d, io.github.zombiesaa.core.content.ZombieKind.ALIEN, 30, 999.0),
                    "DE Zombie shared floor R30 HP 45 for " + d);
        }
        eq(240.0, ZombieOverridePolicy.maxHealth(rules, GameDifficulty.EZ,
                io.github.zombiesaa.core.content.ZombieKind.MOLTEN_ZOMBIE, 1, 999.0), "policy maxHealth Bombie EZ 240");
        eq(750.0, ZombieOverridePolicy.maxHealth(rules, GameDifficulty.RIP,
                io.github.zombiesaa.core.content.ZombieKind.MOLTEN_ZOMBIE, 1, 999.0), "policy maxHealth Bombie RIP 750");

        // Pure DeadEndMobRules helpers.
        eq(14, DeadEndMobRules.profileIds().size(), "DeadEndMobRules has 14 profiles");
        eq(14, new HashSet<>(DeadEndMobRules.profileIds()).size(), "14 unique profile ids");
        final Set<io.github.zombiesaa.core.content.ZombieKind> slots = new HashSet<>();
        for (final String p : DeadEndMobRules.profileIds()) {
            slots.add(DeadEndMobRules.slotForProfile(p));
        }
        eq(14, slots.size(), "14 distinct slots in DeadEndMobRules");
        eq(io.github.zombiesaa.core.content.ZombieKind.ALIEN, DeadEndMobRules.slotForGameType("Zombie"), "game type Zombie slot");
        eq(io.github.zombiesaa.core.content.ZombieKind.EYE_HUNTER, DeadEndMobRules.slotForGameType("Skelefish"), "Skelefish slot");
        eq(io.github.zombiesaa.core.content.ZombieKind.EYE_HUNTER, DeadEndMobRules.slotForGameType("Skeleton"), "Skeleton alias same slot");
        eq(DeadEndMobRules.P_SKELEFISH, DeadEndMobRules.profileForGameType("Skelefish"), "Skelefish profile id");
        eq(DeadEndMobRules.P_SKELEFISH, DeadEndMobRules.profileForGameType("Skeleton"), "Skeleton alias profile id");
        eq(240.0, DeadEndMobRules.bossHealth(DeadEndMobRules.P_BOMBIE, GameDifficulty.EZ), "rules bossHealth Bombie EZ");
        eq(750.0, DeadEndMobRules.bossHealth(DeadEndMobRules.P_INFERNO, GameDifficulty.RIP), "rules bossHealth Inferno RIP");
        eq(520.0, DeadEndMobRules.bossHealth(DeadEndMobRules.P_BROODMOTHER, GameDifficulty.EZ), "rules bossHealth Broodmother EZ");
        eq(-1.0, DeadEndMobRules.bossHealth(DeadEndMobRules.P_ZOMBIE, GameDifficulty.EZ), "non-boss profile returns -1 boss HP");
        eq(48.0, DeadEndMobRules.blazeHealth(GameDifficulty.NORMAL), "rules blazeHealth NORMAL 48");

        check(DeadEndMobRules.isKnockbackImmuneProfile(DeadEndMobRules.P_BOMBIE), "Bombie knockback immune");
        check(DeadEndMobRules.isKnockbackImmuneProfile(DeadEndMobRules.P_INFERNO), "Inferno knockback immune");
        check(DeadEndMobRules.isKnockbackImmuneProfile(DeadEndMobRules.P_BROODMOTHER), "Broodmother knockback immune");
        check(!DeadEndMobRules.isKnockbackImmuneProfile(DeadEndMobRules.P_ZOMBIE), "DE Zombie not boss knockback immune");
        eq(10.0, DeadEndMobRules.blastDamage(0.0, 4.0, 10.0, 5.0), "blast damage at centre = max");
        eq(5.0, DeadEndMobRules.blastDamage(4.0, 4.0, 10.0, 5.0), "blast damage at edge = min");
        eq(7.5, DeadEndMobRules.blastDamage(2.0, 4.0, 10.0, 5.0), "blast damage linear falloff midpoint");
        eq(0.0, DeadEndMobRules.blastDamage(4.01, 4.0, 10.0, 5.0), "blast damage outside radius = 0");
        check(!DeadEndMobRules.shouldSplitMagma(0.0), "Magma Zombie killed inside window does not split");
        check(!DeadEndMobRules.shouldSplitMagma(4.0), "Magma Zombie killed at window radius boundary does not split");
        check(DeadEndMobRules.shouldSplitMagma(4.1), "Magma Zombie killed outside window radius splits");
        check(!DeadEndMobRules.shouldSplitMagma(Double.NaN), "NaN distance never splits");
        final List<double[]> anchors = DeadEndMobRules.anchorsFromIntTriples(List.of(new int[]{10, 64, 10}, new int[]{20, 64, 10}));
        eq(5.0, DeadEndMobRules.nearestWindowDistance(10, 64, 15, anchors), "nearest window distance to anchor 1");
        check(Double.isInfinite(DeadEndMobRules.nearestWindowDistance(0, 0, 0, List.of())), "no anchors -> infinity distance");
        check(DeadEndMobRules.shouldSplitMagma(DeadEndMobRules.nearestWindowDistance(0, 0, 0, List.of())),
                "no windows -> magma split allowed");
        eq(-8.0, DeadEndMobRules.fanAngleDegrees(0, 5, 16.0), "volley fan shot 0");
        eq(0.0, DeadEndMobRules.fanAngleDegrees(2, 5, 16.0), "volley fan shot 2 centre");
        eq(8.0, DeadEndMobRules.fanAngleDegrees(4, 5, 16.0), "volley fan shot 4");
        eq(0.0, DeadEndMobRules.fanAngleDegrees(0, 1, 16.0), "single-shot volley has 0 spread");

        // ZombieTags profile tag behaviour (pure JDK).
        final var plainTags = ZombieTags.monsterTags(io.github.zombiesaa.core.content.ZombieKind.ALIEN);
        eq(3, plainTags.size(), "AA monsterTags without profile unchanged (3 tags)");
        eq(null, ZombieTags.profileIdFromTags(plainTags), "AA tags carry no profile id");
        final var deTags = ZombieTags.monsterTags(io.github.zombiesaa.core.content.ZombieKind.MOLTEN_ZOMBIE,
                DeadEndMobRules.P_BOMBIE);
        eq(4, deTags.size(), "profile monsterTags has 4 tags");
        eq(DeadEndMobRules.P_BOMBIE, ZombieTags.profileIdFromTags(deTags), "profile tag round-trips");
        eq("zombiesaa_profile_de_bombie", ZombieTags.profileTag("DE-Bombie"), "profile tag normalises case/dashes");
        eq(null, ZombieTags.profileTag("bad tag!"), "invalid profile tag chars rejected");
        eq(null, ZombieTags.profileTag(" "), "blank profile tag rejected");

        // MapLoader schema validation for difficulty-scoped zombie-stats.
        final String baseYaml = """
                id: test_de
                kind: dead_end
                world: TestWorld
                spawn: {x: 0, y: 64, z: 0}
                rounds: [{round: 1, zombies: {alien: 2}}]
                zombie-skins:
                  alien: de_zombie
                zombie-stats:
                """;
        final MapDefinition custom = MapLoader.fromRoot(loadYamlMap(baseYaml + String.join("\n",
                "  - {kind: alien, hp: {1: 50}, speed: {1: 0.3}}",
                "  - {kind: alien, difficulty: rip, hp: {1: 120}}") + "\n"));
        final MapRules cr = MapRuleResolver.forMap(custom);
        eq(50.0, cr.zombieStat(GameDifficulty.EZ, "alien").orElseThrow().hp(1).orElseThrow(), "custom shared EZ hp");
        eq(50.0, cr.zombieStat(GameDifficulty.NORMAL, "alien").orElseThrow().hp(1).orElseThrow(), "custom shared NORMAL hp");
        eq(120.0, cr.zombieStat(GameDifficulty.RIP, "alien").orElseThrow().hp(1).orElseThrow(), "custom RIP override hp");
        check(ZombieOverridePolicy.hasSkinOverride(cr, io.github.zombiesaa.core.content.ZombieKind.ALIEN),
                "custom zombie-skins resolves");
        expectThrows(() -> MapLoader.fromRoot(loadYamlMap(baseYaml + String.join("\n",
                        "  - {kind: alien, difficulty: n, hp: {1: 1}}",
                        "  - {kind: alien, difficulty: ez, hp: {1: 2}}") + "\n")),
                "duplicate difficulty alias n/ez rejected");
        expectThrows(() -> MapLoader.fromRoot(loadYamlMap(baseYaml + "  - {kind: alien, difficulty: banana, hp: {1: 1}}\n")),
                "unknown difficulty key rejected");
    }

    private static java.util.Map<String, Object> loadYamlMap(final String yamlText) {
        final Object raw = new Yaml().load(yamlText);
        if (!(raw instanceof java.util.Map<?, ?> m)) {
            throw new AssertionError("expected YAML map");
        }
        final java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        for (final var e : m.entrySet()) {
            out.put(String.valueOf(e.getKey()), e.getValue());
        }
        return out;
    }

    private static void expectThrows(final Runnable action, final String name) {
        try {
            action.run();
        } catch (final IllegalArgumentException ex) {
            passed++;
            return;
        }
        throw new AssertionError("FAIL (expected IllegalArgumentException): " + name);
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
            check(r30.waves().stream().anyMatch(w -> w.zombies().getOrDefault(
                            io.github.zombiesaa.core.content.ZombieKind.SPACE_GRUNT, 0) > 0),
                    "BB R30 carries mapped HBM minion wave class for " + difficulty);
        }
        // Mod wave times for BB come straight from wavedata__bad_blood ticks ([200,440] -> [10,22]s).
        for (final GameDifficulty difficulty : difficulties) {
            eq(List.of(10, 22), bb.round(1, difficulty).orElseThrow().waves().stream()
                            .map(WaveDefinition::atSeconds).toList(),
                    "BB R1 wave times come from mod ticks [10, 22]s for " + difficulty);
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
        eq(1, r10.waves().get(r10.waveCount() - 1).zombies().size(),
                "PR R10 boss wave spawns the boss ALONE (sourced '末波单独刷', exact mod BOSS-only wave)");
        eq(45, r10.waves().get(r10.waveCount() - 1).atSeconds(),
                "PR R10 boss wave fires at 45s from exact mod ticks [200,500,900]");
        check(pr.round(5, GameDifficulty.EZ).orElseThrow().waves().stream().anyMatch(w ->
                        w.zombies().containsKey(io.github.zombiesaa.core.content.ZombieKind.SPACE_GRUNT)),
                "PR R5 contains mapped POLICE class mobs from mod per-class counts");
        for (final GameDifficulty difficulty : difficulties) {
            eq(List.of(10, 20), pr.round(1, difficulty).orElseThrow().waves().stream()
                            .map(WaveDefinition::atSeconds).toList(),
                    "PR R1 wave times come from mod ticks [10, 20]s for " + difficulty);
        }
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
        testDeadEndStatsAndPureRules();
        testBadBloodStaticImport();
        testBadBloodRounds();
        testPrisonStaticImport();
        testPrisonRounds();
        testConfigEnablesDeadEnd();
        System.out.println("P7_MAP_DATA_SELFTEST_PASS=" + passed);
    }
}
