package io.github.zombiesaa.map;

import io.github.zombiesaa.core.map.AreaDefinition;
import io.github.zombiesaa.core.map.HotbarPolicy;
import io.github.zombiesaa.core.map.MapIntroProfile;
import io.github.zombiesaa.core.map.MapKind;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.core.map.PowerUpKind;
import io.github.zombiesaa.core.map.PowerUpPattern;
import io.github.zombiesaa.core.map.PowerUpPolicy;
import io.github.zombiesaa.core.map.StartArea;
import io.github.zombiesaa.core.map.ZombieStatOverride;
import io.github.zombiesaa.core.map.rules.AlienArcadiumPowerUpPolicy;
import io.github.zombiesaa.core.map.rules.AlienArcadiumRules;
import io.github.zombiesaa.core.map.rules.Standard30MapRules;
import io.github.zombiesaa.core.map.rules.Standard30PowerUpPolicy;
import io.github.zombiesaa.core.session.GameIntroText;
import io.github.zombiesaa.core.session.HotbarLayout;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

/**
 * Pure-JDK self-test for the P2 map-rules layer (R2-01～R2-03; task-5):
 *
 * <ul>
 *   <li>{@code AlienArcadiumRules}: kind, max round, UFO/Endgame flags,
 *       three gun slots, the full AA power-up schedule (all 12 lock
 *       combinations, boss rounds, exact drop lists, schedule map),
 *       random-drop pool, intro texts identical to the historical
 *       {@code GameIntroText}, AA {@code park_entrance} start-area
 *       fallback;</li>
 *   <li>{@code Standard30MapRules}: DE/BB/PR shared 30-round rule set —
 *       no UFO / no Endgame, the §0.3 two-pattern table, clear rounds
 *       (multiples of 5) vs core boss rounds (10/20/30), no Shopping Spree,
 *       schedule map, 2/3 gun slots with a fixed skill slot, displayName in
 *       both languages for the intro (no AA Chinese name), no start-area
 *       fallback;</li>
 *   <li>{@code MapRuleSet} data: area lookup (first match / nearest centre /
 *       empty), start-area matching, zombie-stat/skin override lookup with
 *       normalised keys, immutability and argument validation;</li>
 *   <li>source purity: the P2 core files import only {@code java.*} and
 *       {@code io.github.zombiesaa.core.map.*} (no Bukkit, Adventure, i18n,
 *       game, legacy map, components, zombie, hud, command or runtime).</li>
 * </ul>
 *
 * <p>Prints {@code MAP_RULES_SELFTEST_PASS=<n>}; any failed check throws
 * {@link AssertionError} (non-zero exit).</p>
 */
public final class MapRulesSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        final boolean ok;
        if (expected instanceof Number a && actual instanceof Number b) {
            ok = (expected instanceof Double || expected instanceof Float || actual instanceof Double
                    || actual instanceof Float)
                    ? Double.compare(a.doubleValue(), b.doubleValue()) == 0
                    : a.longValue() == b.longValue();
        } else {
            ok = Objects.equals(expected, actual);
        }
        if (!ok) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static <T extends Throwable> void expectThrows(final Class<T> type, final Runnable body,
                                                           final String name) {
        try {
            body.run();
        } catch (final Throwable thrown) {
            if (type.isInstance(thrown)) {
                passed++;
                return;
            }
            throw new AssertionError("FAIL: " + name + " (expected " + type.getSimpleName()
                    + ", got " + thrown.getClass().getSimpleName() + ": " + thrown.getMessage() + ")", thrown);
        }
        throw new AssertionError("FAIL: " + name + " (expected " + type.getSimpleName() + " but nothing was thrown)");
    }

    // ============================================================ AA rules

    private static void testAlienArcadiumRules() {
        final AlienArcadiumRules aa = AlienArcadiumRules.create();
        eq(MapKind.AA, aa.kind(), "AA kind");
        eq("aa", aa.mapId(), "AA default map id");
        eq("Alien Arcadium", aa.displayName(), "AA default display name");
        check(aa.ufoEnabled(), "AA enables the central-UFO R10+ airdrop");
        check(aa.endgameEnabled(), "AA enables the World Ender / Endgame system");
        eq(105, aa.maxRound(), "AA max round 105");
        check(aa.areas().isEmpty(), "AA default rules carry no hard-coded geometry (resolver passes yml areas)");
        check(aa.startAreas().isEmpty(), "AA default rules carry no configured start-areas");
        check(aa.areaAt(0.0, 0.0).isEmpty(), "AA default rules with no areas return no area (legacy fallback is adapter-side)");
        eq("", aa.areaNameAt(0.0, 0.0, "en"), "AA default area name empty without areas");
        check(aa.isStartArea("park_entrance"), "AA empty start-areas keep the park_entrance fallback");
        check(aa.isStartArea("Park Entrance"), "AA park_entrance fallback is case/space tolerant");
        check(!aa.isStartArea("bumper_cars"), "AA fallback is only park_entrance");
        check(!aa.isStartArea(null) && !aa.isStartArea(""), "AA blank start-area lookup is false");
        check(aa.zombieStat("alien").isEmpty(), "AA default has no zombie-stat override");
        check(aa.zombieSkin("alien").isEmpty(), "AA default has no zombie-skin override");

        // ----- hotbar: three gun slots always, fixed skill slot
        final HotbarPolicy hotbar = aa.hotbar();
        eq(3, hotbar.gunSlotCount(false), "AA gun slots without Extra Weapon = 3");
        eq(3, hotbar.gunSlotCount(true), "AA gun slots with Extra Weapon = 3 (unchanged)");
        eq(3, hotbar.lastGunSlot(false), "AA last gun slot = 3");
        eq(3, hotbar.lastGunSlot(true), "AA last gun slot with Extra Weapon = 3");
        for (int slot = 1; slot <= 3; slot++) {
            check(hotbar.isGunSlot(slot, false) && hotbar.isGunSlot(slot, true), "AA slot " + slot + " is a gun slot");
        }
        check(!hotbar.isGunSlot(0, false) && !hotbar.isGunSlot(4, false) && !hotbar.isGunSlot(5, false),
                "AA slots 0/4/5 are not gun slots");
        check(hotbar.isWeaponSlot(0, false), "AA slot 0 is the melee weapon slot");
        check(!hotbar.isWeaponSlot(4, false), "AA slot 4 is not a weapon slot");
        check(hotbar.isSkillSlot(HotbarLayout.SKILL_SLOT) && HotbarLayout.SKILL_SLOT == 4,
                "AA skill slot is fixed at index 4");
        check(hotbar.isPerkSlot(6) && hotbar.isPerkSlot(7) && hotbar.isPerkSlot(8) && !hotbar.isPerkSlot(5)
                        && !hotbar.isPerkSlot(9),
                "AA Perk display slots are 6..8");
        eq(HotbarLayout.MELEE_SLOT, HotbarPolicy.MELEE_SLOT, "HotbarPolicy.MELEE_SLOT matches HotbarLayout");
        eq(HotbarLayout.FIRST_GUN_SLOT, HotbarPolicy.FIRST_GUN_SLOT, "HotbarPolicy.FIRST_GUN_SLOT matches HotbarLayout");
        eq(HotbarLayout.LAST_GUN_SLOT, HotbarPolicy.MAX_GUN_SLOT, "HotbarPolicy.MAX_GUN_SLOT matches HotbarLayout");
        eq(HotbarLayout.SKILL_SLOT, HotbarPolicy.SKILL_SLOT, "HotbarPolicy.SKILL_SLOT matches HotbarLayout");
        eq(HotbarLayout.UNUSED_SLOT, HotbarPolicy.UNUSED_SLOT, "HotbarPolicy.UNUSED_SLOT matches HotbarLayout");
        eq(HotbarLayout.FIRST_PERK_SLOT, HotbarPolicy.FIRST_PERK_SLOT,
                "HotbarPolicy.FIRST_PERK_SLOT matches HotbarLayout");
        eq(HotbarLayout.LAST_PERK_SLOT, HotbarPolicy.LAST_PERK_SLOT, "HotbarPolicy.LAST_PERK_SLOT matches HotbarLayout");
        eq(HotbarLayout.PERK_DISPLAY_SLOT_COUNT, HotbarPolicy.PERK_DISPLAY_SLOT_COUNT,
                "HotbarPolicy.PERK_DISPLAY_SLOT_COUNT matches HotbarLayout");
        eq(HotbarLayout.GUN_SLOT_COUNT, HotbarPolicy.alienArcadium().gunSlotCount(false),
                "AA legacy GUN_SLOT_COUNT = rules gunSlotCount(false) = 3");

        // ----- AA intro is byte-for-byte the historical GameIntroText
        final MapIntroProfile intro = aa.intro();
        eq("Alien Arcadium", intro.mapName("en"), "AA English map name = displayName");
        eq("外星游乐园", intro.mapName("zh"), "AA Chinese map name = 外星游乐园");
        eq("外星游乐园", intro.mapName("zh_CN"), "AA Chinese map name for zh_CN");
        eq("Alien Arcadium", intro.mapName("fr"), "AA non-Chinese map name = displayName");
        for (final String lang : new String[] {"en", "zh", "zh_CN", "zh-TW", "fr", "", null}) {
            eq(GameIntroText.title(lang), intro.title(lang), "AA title identical to GameIntroText [" + lang + "]");
            eq(GameIntroText.lobbyHeader(lang), intro.lobbyHeader(lang),
                    "AA lobbyHeader identical to GameIntroText [" + lang + "]");
            eq(GameIntroText.bossBarText(lang), intro.bossBarText(lang),
                    "AA bossBarText identical to GameIntroText [" + lang + "]");
            eq(GameIntroText.quotes(lang), intro.quotes(lang),
                    "AA quotes identical to GameIntroText [" + lang + "]");
            eq(GameIntroText.mapNameFor(lang, "aa", "Alien Arcadium"), intro.mapName(lang),
                    "AA mapName identical to GameIntroText.mapNameFor [" + lang + "]");
            for (final int index : new int[] {-3, -1, 0, 1, 2, 3, 5}) {
                eq(GameIntroText.quoteFor(lang, index), intro.quoteFor(lang, index),
                        "AA quoteFor identical [" + lang + "," + index + "]");
            }
            for (final int seconds : new int[] {-5, 0, 1, 5, 10, 20, 30}) {
                eq(GameIntroText.startBroadcast(lang, seconds), intro.startBroadcast(lang, seconds),
                        "AA startBroadcast identical [" + lang + "," + seconds + "]");
            }
            eq(GameIntroText.waitingLobbyBodyLines(lang, "12/19/26", "aa", "Alien Arcadium", 4, 4, 17),
                    intro.waitingLobbyBodyLines(lang, "12/19/26", 4, 4, 17),
                    "AA waitingLobbyBodyLines identical [" + lang + "]");
        }
        eq(GameIntroText.quoteCount(), intro.quoteCount(), "AA quoteCount identical to GameIntroText");

        // ----- AA profile flexes only the English map name
        final MapIntroProfile renamed = AlienArcadiumRules.of("aa", "My Arcadium", List.of(), List.of(),
                Map.of(), Map.of()).intro();
        eq("My Arcadium", renamed.mapName("en"), "AA profile English map name follows the map display name");
        eq("外星游乐园", renamed.mapName("zh"), "AA profile Chinese map name stays 外星游乐园");
        final AreaDefinition big = new AreaDefinition("big", "Big", "大", -100, 100, -100, 100);
        eq(big, AlienArcadiumRules.of("aa", "Alien Arcadium", List.of(big), List.of(),
                Map.of(), Map.of()).areas().get(0), "AlienArcadiumRules.of passes areas through");
    }

    // ============================================================ AA power-ups

    private static void testAlienArcadiumPowerUps() {
        final PowerUpPolicy policy = AlienArcadiumRules.create().powerUps();
        check(policy instanceof AlienArcadiumPowerUpPolicy, "AA rules use the AA power-up policy");
        eq(1, policy.minRound(), "AA power-up min round 1");
        eq(105, policy.maxRound(), "AA power-up max round 105");
        eq(12, policy.patternCount(), "AA has 12 equally likely lock combinations");
        eq(12, policy.patterns().size(), "AA patterns() has 12 entries");
        eq(12, new HashSet<>(policy.patterns()).size(), "AA patterns() are 12 distinct combinations");
        final Set<String> combos = policy.patterns().stream()
                .map(p -> p.instaKillPattern() + "/" + p.maxAmmoPattern() + "/" + p.shoppingPattern())
                .collect(Collectors.toSet());
        for (int ik = 1; ik <= 2; ik++) {
            for (int ma = 1; ma <= 2; ma++) {
                for (int shop = 1; shop <= 3; shop++) {
                    check(combos.contains(ik + "/" + ma + "/" + shop),
                            "AA patterns() contains IK" + ik + "/MA" + ma + "/Shop" + shop);
                }
            }
        }
        final PowerUpPattern p111 = new PowerUpPattern(1, 1, 1);
        final PowerUpPattern p223 = new PowerUpPattern(2, 2, 3);
        final PowerUpPattern p122 = new PowerUpPattern(1, 2, 2);
        final PowerUpPattern p121 = new PowerUpPattern(1, 2, 1);
        final PowerUpPattern p222 = new PowerUpPattern(2, 2, 2);
        for (final PowerUpPattern p : policy.patterns()) {
            check(policy.isLegalPattern(p), "AA pattern " + p + " is legal");
        }
        check(!policy.isLegalPattern(null), "AA null pattern is not legal");
        check(!policy.isLegalPattern(new PowerUpPattern(1, 1, 0)), "AA pattern without Shopping Spree is illegal");

        // Tables moved verbatim from PowerUpScheduleRules.
        eq(List.of(2, 5, 8, 11, 14, 17, 20, 23), policy.instaKillRounds(p111),
                "AA Insta Kill pattern 1 = [2,5,8,11,14,17,20,23]");
        eq(List.of(3, 6, 9, 12, 15, 18, 21), policy.instaKillRounds(p223),
                "AA Insta Kill pattern 2 = [3,6,9,12,15,18,21] (no R24)");
        eq(List.of(2, 5, 8, 12, 16, 21, 26, 31, 36, 41, 46, 51, 61, 66, 71, 76, 81, 86, 91, 96, 102),
                policy.maxAmmoRounds(p111), "AA Max Ammo pattern 1 table unchanged");
        eq(List.of(3, 6, 9, 13, 17, 22, 27, 32, 37, 42, 47, 52, 62, 67, 72, 77, 82, 87, 92, 97, 102),
                policy.maxAmmoRounds(p223), "AA Max Ammo pattern 2 table unchanged");
        eq(List.of(5, 15, 45, 55, 65, 75, 85, 95, 105), policy.shoppingSpreeRounds(p111),
                "AA Shopping Spree variant 1 table unchanged");
        eq(List.of(6, 16, 26, 36, 46, 66, 76, 86, 96), policy.shoppingSpreeRounds(p122),
                "AA Shopping Spree variant 2 table unchanged");
        eq(List.of(7, 17, 27, 37, 47, 67, 77, 87, 97), policy.shoppingSpreeRounds(p223),
                "AA Shopping Spree variant 3 table unchanged");
        // The three fields are independent: IK field picks IK, MA field picks MA, SHOP field picks SH.
        eq(policy.instaKillRounds(p111), policy.instaKillRounds(p121),
                "AA Insta Kill depends only on the Insta Kill field");
        eq(policy.maxAmmoRounds(p121), policy.maxAmmoRounds(p223), "AA Max Ammo depends only on the Max Ammo field");
        eq(policy.shoppingSpreeRounds(p111), policy.shoppingSpreeRounds(p121),
                "AA Shopping Spree depends only on the Shopping field");

        eq(List.of(25, 35, 56, 57, 101), policy.bossRounds(), "AA boss rounds [25,35,56,57,101]");
        eq(List.of(25, 35, 56, 57, 101), policy.clearRounds(), "AA clear rounds = the same five boss rounds");
        for (final int boss : List.of(25, 35, 56, 57, 101)) {
            check(policy.isBossRound(boss), "AA R" + boss + " is a boss round");
            check(policy.clearsPowerUps(boss), "AA R" + boss + " clears power-ups");
            for (final PowerUpPattern p : policy.patterns()) {
                check(policy.dropsForRound(boss, p).isEmpty(), "AA R" + boss + " schedules nothing for " + p);
            }
        }
        for (int round = 0; round <= 106; round++) {
            final boolean boss = List.of(25, 35, 56, 57, 101).contains(round);
            check(policy.isBossRound(round) == boss, "AA isBossRound(" + round + ") == " + boss);
            check(policy.clearsPowerUps(round) == boss, "AA clearsPowerUps(" + round + ") == " + boss);
        }

        // Drop lists: order Insta Kill -> Max Ammo -> Shopping Spree.
        eq(List.of(PowerUpKind.INSTA_KILL, PowerUpKind.MAX_AMMO), policy.dropsForRound(2, p111),
                "AA R2 IK1/MA1/Shop1 = [Insta Kill, Max Ammo]");
        eq(List.of(PowerUpKind.INSTA_KILL, PowerUpKind.MAX_AMMO, PowerUpKind.SHOPPING_SPREE),
                policy.dropsForRound(5, p111), "AA R5 IK1/MA1/Shop1 = all three in table order");
        eq(List.of(PowerUpKind.INSTA_KILL, PowerUpKind.MAX_AMMO, PowerUpKind.SHOPPING_SPREE),
                policy.dropsForRound(6, p222), "AA R6 IK2/MA2/Shop2 = all three in table order");
        eq(List.of(PowerUpKind.INSTA_KILL), policy.dropsForRound(12, p223), "AA R12 IK2 = Insta Kill");
        eq(List.of(PowerUpKind.MAX_AMMO), policy.dropsForRound(102, p111), "AA R102 Max Ammo p1 kept");
        eq(List.of(PowerUpKind.MAX_AMMO), policy.dropsForRound(102, p223), "AA R102 Max Ammo p2 kept");
        eq(List.of(PowerUpKind.SHOPPING_SPREE), policy.dropsForRound(105, p111), "AA R105 Shop variant 1");
        eq(List.of(PowerUpKind.SHOPPING_SPREE), policy.dropsForRound(55, p111), "AA R55 Shop variant 1 [remake]");
        eq(List.of(PowerUpKind.SHOPPING_SPREE), policy.dropsForRound(45, new PowerUpPattern(2, 2, 1)),
                "AA R45 Shop variant 1 regardless of IK/MA pattern");
        eq(List.of(PowerUpKind.SHOPPING_SPREE), policy.dropsForRound(66, new PowerUpPattern(2, 2, 2)),
                "AA R66 Shop variant 2");
        eq(List.of(), policy.dropsForRound(24, p223), "AA R24 schedules nothing for IK2/MA2 (IK2 ends at R21)");
        eq(List.of(), policy.dropsForRound(0, p111), "AA R0 schedules nothing");
        eq(List.of(), policy.dropsForRound(106, p111), "AA R106 schedules nothing");
        eq(List.of(), policy.dropsForRound(-7, p111), "AA negative round schedules nothing");
        eq(List.of(PowerUpKind.MAX_AMMO), policy.dropsForRound(31, p111), "AA R31 Max Ammo pattern 1");
        eq(List.of(PowerUpKind.INSTA_KILL), policy.dropsForRound(23, p111), "AA R23 Insta Kill pattern 1 (last)");
        eq(List.of(), policy.dropsForRound(23, p223), "AA R23 has no Insta Kill for pattern 2");

        // Never the per-kill trio in a fixed-round drop list.
        final Set<PowerUpKind> forbidden = EnumSet.of(PowerUpKind.DOUBLE_GOLD, PowerUpKind.CARPENTER,
                PowerUpKind.BONUS_GOLD);
        for (final PowerUpPattern p : policy.patterns()) {
            for (final Map.Entry<Integer, List<PowerUpKind>> e : policy.schedule(p).entrySet()) {
                for (final PowerUpKind kind : e.getValue()) {
                    check(!forbidden.contains(kind),
                            "AA R" + e.getKey() + " fixed schedule never includes random-drop " + kind);
                }
            }
        }

        // Schedule map: 105 rounds, exact mapping, sum of drops 8 + 21 + 9 = 38 for p111.
        final Map<Integer, List<PowerUpKind>> s111 = policy.schedule(p111);
        eq(105, s111.size(), "AA schedule(p111) has 105 rounds");
        eq(1, s111.keySet().stream().min(Integer::compareTo).orElse(-1), "AA schedule starts at R1");
        eq(105, s111.keySet().stream().max(Integer::compareTo).orElse(-1), "AA schedule ends at R105");
        int total = 0;
        for (int round = 1; round <= 105; round++) {
            final List<PowerUpKind> expected = policy.dropsForRound(round, p111);
            eq(expected, s111.get(round), "AA schedule(p111) R" + round + " matches dropsForRound");
            total += expected.size();
        }
        eq(38, total, "AA p111 total scheduled drops = 8 IK + 21 MA + 9 Shopping");
        expectThrows(UnsupportedOperationException.class, () -> s111.put(1, List.of()),
                "AA schedule map is unmodifiable");
        expectThrows(UnsupportedOperationException.class, () -> policy.instaKillRounds(p111).add(99),
                "AA round lists are unmodifiable");
        expectThrows(UnsupportedOperationException.class, () -> policy.patterns().add(p111),
                "AA patterns list is unmodifiable");

        eq(List.of(PowerUpKind.DOUBLE_GOLD, PowerUpKind.CARPENTER, PowerUpKind.BONUS_GOLD),
                policy.randomDropPool(), "AA random-drop pool = [Double Gold, Carpenter, Bonus Gold]");
        eq(policy.randomDropPool(), AlienArcadiumPowerUpPolicy.RANDOM_DROP_POOL,
                "AA randomDropPool exposes the documented constant");

        // Illegal arguments.
        expectThrows(IllegalArgumentException.class, () -> policy.rollPattern(null),
                "AA rollPattern(null) throws IllegalArgumentException");
        expectThrows(IllegalArgumentException.class, () -> policy.instaKillRounds(null),
                "AA instaKillRounds(null) throws");
        expectThrows(IllegalArgumentException.class, () -> policy.instaKillRounds(new PowerUpPattern(1, 1, 0)),
                "AA pattern without Shopping Spree rejected by instaKillRounds");
        expectThrows(IllegalArgumentException.class, () -> policy.dropsForRound(2, null),
                "AA dropsForRound(round, null) throws");
        expectThrows(IllegalArgumentException.class, () -> policy.dropsForRound(2, new PowerUpPattern(1, 1, 0)),
                "AA dropsForRound rejects a no-Shopping-Spree pattern");
        expectThrows(IllegalArgumentException.class, () -> policy.shoppingSpreeRounds(new PowerUpPattern(1, 1, 0)),
                "AA shoppingSpreeRounds rejects shoppingPattern 0");
        expectThrows(IllegalArgumentException.class, () -> new PowerUpPattern(0, 1, 1),
                "PowerUpPattern rejects Insta Kill 0");
        expectThrows(IllegalArgumentException.class, () -> new PowerUpPattern(3, 1, 1),
                "PowerUpPattern rejects Insta Kill 3");
        expectThrows(IllegalArgumentException.class, () -> new PowerUpPattern(1, 0, 1),
                "PowerUpPattern rejects Max Ammo 0");
        expectThrows(IllegalArgumentException.class, () -> new PowerUpPattern(1, 1, 4),
                "PowerUpPattern rejects Shopping Spree 4");
        expectThrows(IllegalArgumentException.class, () -> new PowerUpPattern(1, 1, -1),
                "PowerUpPattern rejects Shopping Spree -1");

        // Roll determinism / draw order (IK, MA, SHOP) and coverage of all 12 combos.
        final long seed = 20261223L;
        final PowerUpPattern rolled = policy.rollPattern(new Random(seed));
        final Random mirror = new Random(seed);
        eq(new PowerUpPattern(mirror.nextInt(2) + 1, mirror.nextInt(2) + 1, mirror.nextInt(3) + 1), rolled,
                "AA rollPattern draws IK, MA, Shopping in the historical order");
        final Set<PowerUpPattern> seen = new HashSet<>();
        final RandomGenerator stream = new Random(0x5EEDL);
        for (int i = 0; i < 500; i++) {
            final PowerUpPattern p = policy.rollPattern(stream);
            check(policy.isLegalPattern(p), "AA roll #" + i + " gives a legal pattern");
            seen.add(p);
        }
        eq(12, seen.size(), "AA rollPattern can produce all 12 combinations");
    }

    // ============================================================ Standard30

    private static void testStandard30Rules() {
        for (final MapKind kind : new MapKind[] {MapKind.DE, MapKind.BB, MapKind.PR}) {
            check(Standard30MapRules.supports(kind), "Standard30 supports " + kind);
            final Standard30MapRules rules = Standard30MapRules.forKind(kind);
            eq(kind, rules.kind(), "Standard30 kind = " + kind);
            check(!rules.ufoEnabled(), "Standard30 " + kind + " disables the AA UFO airdrop");
            check(!rules.endgameEnabled(), "Standard30 " + kind + " disables the AA World Ender / Endgame");
            eq(30, rules.maxRound(), "Standard30 " + kind + " max round 30");
            eq(30, rules.powerUps().maxRound(), "Standard30 " + kind + " power-up policy max round 30");
            eq(1, rules.powerUps().minRound(), "Standard30 " + kind + " power-up policy min round 1");
            final PowerUpPolicy up = rules.powerUps();
            check(up instanceof Standard30PowerUpPolicy, "Standard30 " + kind + " uses the Standard30 power-up policy");
            eq(Standard30PowerUpPolicy.create().patterns(), up.patterns(),
                    "Standard30 " + kind + " uses the shared Standard30 pattern table");
            eq(Standard30PowerUpPolicy.create().clearRounds(),
                    Standard30MapRules.forKind(MapKind.BB).powerUps().clearRounds(),
                    "DE/BB/PR power-up policy data is shared");
            eq(List.of(10, 20, 30), rules.bossRounds(), "Standard30 " + kind + " core boss rounds [10,20,30]");
            eq(List.of(5, 10, 15, 20, 25, 30), rules.clearRounds(),
                    "Standard30 " + kind + " clear rounds = multiples of 5");
            eq(2, rules.hotbar().gunSlotCount(false), "Standard30 " + kind + " uses the 2/3-gun hotbar policy");
            eq(3, rules.hotbar().gunSlotCount(true), "Standard30 " + kind + " uses the 2/3-gun hotbar policy (extra)");
            eq(HotbarPolicy.standard30().gunSlotCount(false), HotbarPolicy.standard30().gunSlotCount(false),
                    "Standard30 hotbar policy factory is stable");
            check(!rules.kind().equals(MapKind.AA), "Standard30 is never kind AA");
            eq(30, rules.powerUps().schedule(rules.powerUps().patterns().get(0)).size(),
                    "Standard30 " + kind + " schedule has 30 rounds");
        }
        eq("deadend", Standard30MapRules.forKind(MapKind.DE).mapId(), "DE default map id");
        eq("Dead End", Standard30MapRules.forKind(MapKind.DE).displayName(), "DE default display name");
        eq("badblood", Standard30MapRules.forKind(MapKind.BB).mapId(), "BB default map id");
        eq("Bad Blood", Standard30MapRules.forKind(MapKind.BB).displayName(), "BB default display name");
        eq("prison", Standard30MapRules.forKind(MapKind.PR).mapId(), "PR default map id");
        eq("Prison", Standard30MapRules.forKind(MapKind.PR).displayName(), "PR default display name");

        check(!Standard30MapRules.supports(MapKind.AA), "Standard30 does not support AA");
        check(!Standard30MapRules.supports(MapKind.UNKNOWN), "Standard30 does not support UNKNOWN");
        check(!Standard30MapRules.supports(null), "Standard30 does not support null kind");
        expectThrows(IllegalArgumentException.class, () -> Standard30MapRules.forKind(MapKind.AA),
                "Standard30.forKind(AA) throws IllegalArgumentException");
        expectThrows(IllegalArgumentException.class, () -> Standard30MapRules.forKind(MapKind.UNKNOWN),
                "Standard30.forKind(UNKNOWN) throws IllegalArgumentException");
        expectThrows(IllegalArgumentException.class, () -> Standard30MapRules.forKind(null),
                "Standard30.forKind(null) throws IllegalArgumentException");
        expectThrows(IllegalArgumentException.class,
                () -> Standard30MapRules.of(MapKind.AA, "aa", "Alien Arcadium", List.of(), List.of(), Map.of(), Map.of()),
                "Standard30.of(AA, ...) throws IllegalArgumentException");
        expectThrows(IllegalArgumentException.class,
                () -> Standard30MapRules.of(MapKind.DE, "deadend", " ", List.of(), List.of(), Map.of(), Map.of()),
                "Standard30.of rejects a blank display name");
        expectThrows(IllegalArgumentException.class,
                () -> AlienArcadiumRules.of(" ", "Alien Arcadium", List.of(), List.of(), Map.of(), Map.of()),
                "AlienArcadiumRules.of rejects a blank map id");

        // ----- Standard30 intro uses displayName in both languages, generic texts
        final Standard30MapRules deadEnd = Standard30MapRules.forKind(MapKind.DE);
        final MapIntroProfile deIntro = deadEnd.intro();
        final MapIntroProfile aaIntro = AlienArcadiumRules.create().intro();
        eq("Dead End", deIntro.mapName("en"), "DE intro English map name = displayName");
        eq("Dead End", deIntro.mapName("zh"), "DE intro Chinese map name = displayName (no AA override)");
        eq("Bad Blood", Standard30MapRules.forKind(MapKind.BB).intro().mapName("zh"),
                "BB intro Chinese map name = displayName");
        eq("Prison", Standard30MapRules.forKind(MapKind.PR).intro().mapName("zh"),
                "PR intro Chinese map name = displayName");
        eq(aaIntro.title("en"), deIntro.title("en"), "DE generic English title unchanged from AA");
        eq(aaIntro.title("zh"), deIntro.title("zh"), "DE generic Chinese title unchanged from AA");
        eq(aaIntro.lobbyHeader("en"), deIntro.lobbyHeader("en"), "DE lobby header EN unchanged");
        eq(aaIntro.lobbyHeader("zh"), deIntro.lobbyHeader("zh"), "DE lobby header ZH unchanged");
        eq(aaIntro.bossBarText("en"), deIntro.bossBarText("en"), "DE bossbar EN unchanged");
        eq(aaIntro.bossBarText("zh"), deIntro.bossBarText("zh"), "DE bossbar ZH unchanged");
        eq(aaIntro.quotes("en"), deIntro.quotes("en"), "DE English quotes unchanged");
        eq(aaIntro.quotes("zh"), deIntro.quotes("zh"), "DE Chinese quotes unchanged");
        eq(aaIntro.quoteCount(), deIntro.quoteCount(), "DE quote count unchanged");
        for (final int i : new int[] {0, 1, 2, 3, -1}) {
            eq(aaIntro.quoteFor("en", i), deIntro.quoteFor("en", i), "DE quote rotation EN " + i);
            eq(aaIntro.quoteFor("zh", i), deIntro.quoteFor("zh", i), "DE quote rotation ZH " + i);
        }
        for (final int seconds : new int[] {0, 5, 30}) {
            eq(aaIntro.startBroadcast("en", seconds), deIntro.startBroadcast("en", seconds),
                    "DE startBroadcast EN " + seconds);
            eq(aaIntro.startBroadcast("zh", seconds), deIntro.startBroadcast("zh", seconds),
                    "DE startBroadcast ZH " + seconds);
        }
        final List<String> deBodyZh = deIntro.waitingLobbyBodyLines("zh", "12/19/26", 2, 4, 20);
        eq(6, deBodyZh.size(), "DE waiting-lobby body has 6 rows");
        eq("\u00a77" + "12/19/26", deBodyZh.get(0), "DE body row 0 date");
        eq("\u00a7r", deBodyZh.get(1), "DE body row 1 spacer");
        eq("\u00a7f地图: \u00a7aDead End", deBodyZh.get(2), "DE Chinese body row 2 uses displayName");
        eq("\u00a7f玩家: \u00a7a2/4", deBodyZh.get(3), "DE Chinese body row 3 players");
        eq("\u00a7r\u00a7r", deBodyZh.get(4), "DE body row 4 spacer");
        eq("\u00a7f即将开始: \u00a7a20秒", deBodyZh.get(5), "DE Chinese body row 5 countdown");
        check(!deBodyZh.contains("\u00a7f地图: \u00a7a外星游乐园"), "DE Chinese body never uses the AA Chinese map name");
        final List<String> deBodyEn = deIntro.waitingLobbyBodyLines("en", "12/19/26", 2, 4, 20);
        eq("\u00a7fMap: \u00a7aDead End", deBodyEn.get(2), "DE English body row 2 uses displayName");
        eq("\u00a7fPlayers: \u00a7a2/4", deBodyEn.get(3), "DE English body row 3 players");
        eq("\u00a7fStarting in \u00a7a20s", deBodyEn.get(5), "DE English body row 5 countdown");
        for (final String row : deBodyEn) {
            check(!row.contains("外星游乐园"), "DE English body never contains the AA Chinese map name");
        }
        // Unknown / mismatched profile input validation.
        expectThrows(IllegalArgumentException.class,
                () -> new MapIntroProfile("a", "b", "c", "d", "e", "f", List.of("x"), List.of("x", "y"), "", ""),
                "MapIntroProfile rejects mismatched EN/ZH quote sizes");
        expectThrows(IllegalArgumentException.class,
                () -> new MapIntroProfile("a", "b", "c", "d", "e", "f", List.of(), List.of(), "", ""),
                "MapIntroProfile rejects empty quotes");
        expectThrows(IllegalArgumentException.class,
                () -> new MapIntroProfile(" ", "b", "c", "d", "e", "f", List.of("x"), List.of("x"), "", ""),
                "MapIntroProfile rejects a blank title");
        check(MapIntroProfile.isChinese("zh") && MapIntroProfile.isChinese("zh_CN")
                        && MapIntroProfile.isChinese("ZH-TW") && MapIntroProfile.isChinese(" zh-Hans "),
                "MapIntroProfile language rule: zh/zh_*/zh-* select Chinese");
        check(!MapIntroProfile.isChinese("en") && !MapIntroProfile.isChinese("fr")
                        && !MapIntroProfile.isChinese("zhx") && !MapIntroProfile.isChinese("")
                        && !MapIntroProfile.isChinese(null),
                "MapIntroProfile language rule: others (including null/blank) select English");
        eq("Be afraid.", aaIntro.quoteFor("en", 0), "AA quoteFor(0) = Be afraid.");
        eq("你最该害怕的是什么？是死者……还是生者？", aaIntro.quoteFor("zh", -1), "quoteFor wraps negative indices (zh)");
        eq("Be afraid.", aaIntro.quoteFor("en", 3), "quoteFor wraps positive indices (en)");
        eq("The game starts in 30 seconds!", aaIntro.startBroadcast("en", 30), "AA startBroadcast EN 30s");
        eq("游戏将在30秒后开始！", aaIntro.startBroadcast("zh", 30), "AA startBroadcast ZH 30s");
        eq("The game starts in 0 seconds!", aaIntro.startBroadcast("en", -5), "startBroadcast clamps negatives to 0");

        // ----- Standard30 hotbar: 2 by default, 3 with Extra Weapon, skill fixed at 4
        final HotbarPolicy hotbar = deadEnd.hotbar();
        eq(2, hotbar.gunSlotCount(false), "Standard30 gun slots without Extra Weapon = 2");
        eq(3, hotbar.gunSlotCount(true), "Standard30 gun slots with Extra Weapon = 3");
        eq(2, hotbar.baseGunSlotCount(), "Standard30 base gun slot count = 2");
        eq(3, hotbar.maxGunSlotCount(), "Standard30 max gun slot count = 3");
        eq(2, hotbar.lastGunSlot(false), "Standard30 last gun slot without Extra Weapon = 2");
        eq(3, hotbar.lastGunSlot(true), "Standard30 last gun slot with Extra Weapon = 3");
        check(hotbar.isGunSlot(1, false) && hotbar.isGunSlot(2, false), "Standard30 slots 1/2 are gun slots");
        check(!hotbar.isGunSlot(3, false), "Standard30 slot 3 is locked without Extra Weapon");
        check(hotbar.isGunSlot(3, true), "Standard30 slot 3 unlocks with Extra Weapon");
        check(!hotbar.isGunSlot(4, true), "Standard30 slot 4 is never a gun slot");
        check(!hotbar.isWeaponSlot(3, false) && hotbar.isWeaponSlot(3, true),
                "Standard30 slot 3 counts as a weapon slot only with Extra Weapon");
        check(hotbar.isWeaponSlot(0, false), "Standard30 slot 0 is melee");
        check(hotbar.isSkillSlot(4) && !hotbar.isSkillSlot(3),
                "Standard30 skill slot stays at absolute index 4 with 2 or 3 guns");
        for (final boolean extra : new boolean[] {false, true}) {
            check(hotbar.isSkillSlot(HotbarPolicy.SKILL_SLOT)
                            && !hotbar.isGunSlot(HotbarPolicy.SKILL_SLOT, extra),
                    "Standard30 skill slot 4 is fixed for hasExtraWeapon=" + extra);
        }
        check(hotbar.isPerkSlot(6) && hotbar.isPerkSlot(7) && hotbar.isPerkSlot(8),
                "Standard30 Perk display slots remain 6..8");

        // ----- Standard30 data: no start-area fallback, overrides pass through
        final Standard30MapRules bare = Standard30MapRules.forKind(MapKind.DE);
        check(bare.areas().isEmpty() && bare.startAreas().isEmpty(), "Standard30 forKind has no configured areas");
        check(!bare.isStartArea("park_entrance"), "Standard30 empty start-areas has no AA park_entrance fallback");
        check(bare.areaAt(0, 0).isEmpty(), "Standard30 empty areas return no area");
        eq("", bare.areaNameAt(0, 0, "zh"), "Standard30 areaNameAt empty without areas");
        check(bare.zombieStat("alien").isEmpty() && bare.zombieSkin("alien").isEmpty(),
                "Standard30 bare rules have no zombie overrides");
    }

    // ============================================================ Standard30 power-ups

    private static void testStandard30PowerUps() {
        final PowerUpPolicy policy = Standard30PowerUpPolicy.create();
        eq(1, policy.minRound(), "Standard30 min round 1");
        eq(30, policy.maxRound(), "Standard30 max round 30");
        eq(2, policy.patternCount(), "Standard30 has exactly 2 shared patterns");
        eq(List.of(new PowerUpPattern(1, 1, 0), new PowerUpPattern(2, 2, 0)), policy.patterns(),
                "Standard30 patterns are (1,1,no Shopping) and (2,2,no Shopping)");
        eq(new PowerUpPattern(1, 1, 0), Standard30PowerUpPolicy.patternFor(1), "Standard30 patternFor(1)");
        eq(new PowerUpPattern(2, 2, 0), Standard30PowerUpPolicy.patternFor(2), "Standard30 patternFor(2)");
        expectThrows(IllegalArgumentException.class, () -> Standard30PowerUpPolicy.patternFor(0),
                "Standard30 patternFor(0) throws");
        expectThrows(IllegalArgumentException.class, () -> Standard30PowerUpPolicy.patternFor(3),
                "Standard30 patternFor(3) throws");
        check(policy.isLegalPattern(new PowerUpPattern(1, 1, 0)), "Standard30 (1,1,0) is legal");
        check(policy.isLegalPattern(new PowerUpPattern(2, 2, 0)), "Standard30 (2,2,0) is legal");
        check(!policy.isLegalPattern(null), "Standard30 null pattern is not legal");
        check(!policy.isLegalPattern(new PowerUpPattern(1, 2, 0)), "Standard30 mixed IK/MA is illegal");
        check(!policy.isLegalPattern(new PowerUpPattern(2, 1, 0)), "Standard30 mixed IK/MA is illegal (2)");
        check(!policy.isLegalPattern(new PowerUpPattern(1, 1, 1)), "Standard30 Shopping Spree pattern is illegal");
        check(!policy.isLegalPattern(new PowerUpPattern(2, 2, 2)), "Standard30 Shopping Spree pattern is illegal (2)");

        final PowerUpPattern p1 = new PowerUpPattern(1, 1, 0);
        final PowerUpPattern p2 = new PowerUpPattern(2, 2, 0);
        eq(List.of(2, 8, 11, 14, 17, 23), policy.instaKillRounds(p1), "Standard30 pattern 1 Insta Kill table");
        eq(List.of(2, 8, 12, 16, 21, 26), policy.maxAmmoRounds(p1), "Standard30 pattern 1 Max Ammo table");
        eq(List.of(3, 6, 9, 12, 18, 21, 24), policy.instaKillRounds(p2), "Standard30 pattern 2 Insta Kill table");
        eq(List.of(3, 6, 9, 13, 17, 22, 27), policy.maxAmmoRounds(p2), "Standard30 pattern 2 Max Ammo table");
        eq(List.of(), policy.shoppingSpreeRounds(p1), "Standard30 pattern 1 never schedules Shopping Spree");
        eq(List.of(), policy.shoppingSpreeRounds(p2), "Standard30 pattern 2 never schedules Shopping Spree");
        eq(List.of(2, 8, 11, 14, 17, 23), Standard30PowerUpPolicy.INSTA_KILL_PATTERN_1, "pattern 1 IK constant");
        eq(List.of(2, 8, 12, 16, 21, 26), Standard30PowerUpPolicy.MAX_AMMO_PATTERN_1, "pattern 1 MA constant");
        eq(List.of(3, 6, 9, 12, 18, 21, 24), Standard30PowerUpPolicy.INSTA_KILL_PATTERN_2, "pattern 2 IK constant");
        eq(List.of(3, 6, 9, 13, 17, 22, 27), Standard30PowerUpPolicy.MAX_AMMO_PATTERN_2, "pattern 2 MA constant");

        // Boss vs clear rounds.
        eq(List.of(10, 20, 30), policy.bossRounds(), "Standard30 core boss rounds [10,20,30]");
        eq(List.of(5, 10, 15, 20, 25, 30), policy.clearRounds(), "Standard30 clear rounds [5,10,15,20,25,30]");
        for (int round = 0; round <= 31; round++) {
            final boolean boss = round == 10 || round == 20 || round == 30;
            final boolean clear = round >= 5 && round <= 30 && round % 5 == 0;
            check(policy.isBossRound(round) == boss, "Standard30 isBossRound(" + round + ") == " + boss);
            check(policy.clearsPowerUps(round) == clear, "Standard30 clearsPowerUps(" + round + ") == " + clear);
        }
        for (final int pseudo : new int[] {5, 15, 25}) {
            check(policy.clearsPowerUps(pseudo) && !policy.isBossRound(pseudo),
                    "Standard30 R" + pseudo + " clears power-ups but is not a core boss round");
        }
        for (final int clear : List.of(5, 10, 15, 20, 25, 30)) {
            check(policy.dropsForRound(clear, p1).isEmpty(), "Standard30 R" + clear + " clears (pattern 1)");
            check(policy.dropsForRound(clear, p2).isEmpty(), "Standard30 R" + clear + " clears (pattern 2)");
        }

        // Exact drops (IK -> MA).
        eq(List.of(PowerUpKind.INSTA_KILL, PowerUpKind.MAX_AMMO), policy.dropsForRound(2, p1),
                "Standard30 R2 pattern 1 = [Insta Kill, Max Ammo]");
        eq(List.of(), policy.dropsForRound(2, p2), "Standard30 R2 pattern 2 = nothing");
        eq(List.of(PowerUpKind.INSTA_KILL, PowerUpKind.MAX_AMMO), policy.dropsForRound(3, p2),
                "Standard30 R3 pattern 2 = [Insta Kill, Max Ammo]");
        eq(List.of(), policy.dropsForRound(3, p1), "Standard30 R3 pattern 1 = nothing");
        eq(List.of(PowerUpKind.MAX_AMMO), policy.dropsForRound(12, p1),
                "Standard30 R12 pattern 1 = Max Ammo only");
        eq(List.of(PowerUpKind.INSTA_KILL), policy.dropsForRound(12, p2),
                "Standard30 R12 pattern 2 = Insta Kill only");
        eq(List.of(PowerUpKind.MAX_AMMO), policy.dropsForRound(13, p2),
                "Standard30 R13 pattern 2 = Max Ammo only");
        eq(List.of(), policy.dropsForRound(13, p1), "Standard30 R13 pattern 1 = nothing");
        eq(List.of(PowerUpKind.INSTA_KILL), policy.dropsForRound(17, p1),
                "Standard30 R17 pattern 1 = Insta Kill only (not in MA p1)");
        eq(List.of(PowerUpKind.MAX_AMMO), policy.dropsForRound(17, p2),
                "Standard30 R17 pattern 2 = Max Ammo only (not in IK p2)");
        eq(List.of(PowerUpKind.INSTA_KILL, PowerUpKind.MAX_AMMO), policy.dropsForRound(8, p1),
                "Standard30 R8 pattern 1 = both");
        eq(List.of(PowerUpKind.MAX_AMMO), policy.dropsForRound(21, p1),
                "Standard30 R21 pattern 1 = Max Ammo only (IK p1 is 17/23)");
        eq(List.of(PowerUpKind.INSTA_KILL, PowerUpKind.MAX_AMMO), policy.dropsForRound(6, p2),
                "Standard30 R6 pattern 2 = both");
        eq(List.of(PowerUpKind.MAX_AMMO), policy.dropsForRound(26, p1), "Standard30 R26 pattern 1 = Max Ammo only");
        eq(List.of(PowerUpKind.MAX_AMMO), policy.dropsForRound(27, p2), "Standard30 R27 pattern 2 = Max Ammo only");
        eq(List.of(PowerUpKind.INSTA_KILL), policy.dropsForRound(24, p2), "Standard30 R24 pattern 2 = Insta Kill only");
        eq(List.of(), policy.dropsForRound(24, p1), "Standard30 R24 pattern 1 = nothing");
        eq(List.of(), policy.dropsForRound(0, p1), "Standard30 R0 schedules nothing");
        eq(List.of(), policy.dropsForRound(31, p1), "Standard30 R31 schedules nothing");
        eq(List.of(), policy.dropsForRound(-1, p1), "Standard30 negative round schedules nothing");
        eq(policy.dropsForRound(14, p1), Standard30PowerUpPolicy.create().dropsForRound(14, 1),
                "Standard30 dropsForRound(round, int) overload");
        eq(policy.dropsForRound(24, p2), Standard30PowerUpPolicy.create().dropsForRound(24, 2),
                "Standard30 dropsForRound(round, int) overload (2)");
        expectThrows(IllegalArgumentException.class, () -> Standard30PowerUpPolicy.create().dropsForRound(2, 0),
                "Standard30 dropsForRound(round, 0) throws");
        expectThrows(IllegalArgumentException.class, () -> Standard30PowerUpPolicy.create().dropsForRound(2, 3),
                "Standard30 dropsForRound(round, 3) throws");

        // Every drop in R1–R30 never includes Shopping Spree / per-kill trio, and round multiples of 5 are empty.
        final Set<PowerUpKind> allowed = EnumSet.of(PowerUpKind.INSTA_KILL, PowerUpKind.MAX_AMMO);
        for (final PowerUpPattern p : policy.patterns()) {
            final Map<Integer, List<PowerUpKind>> schedule = policy.schedule(p);
            eq(30, schedule.size(), "Standard30 schedule(" + p + ") has 30 rounds");
            eq(1, schedule.keySet().stream().min(Integer::compareTo).orElse(-1), "Standard30 schedule starts at R1");
            eq(30, schedule.keySet().stream().max(Integer::compareTo).orElse(-1), "Standard30 schedule ends at R30");
            int total = 0;
            for (int round = 1; round <= 30; round++) {
                final List<PowerUpKind> drops = policy.dropsForRound(round, p);
                eq(drops, schedule.get(round), "Standard30 schedule(" + p + ") R" + round + " matches dropsForRound");
                total += drops.size();
                if (round % 5 == 0) {
                    check(drops.isEmpty(), "Standard30 R" + round + " is a clear round for " + p);
                } else {
                    for (final PowerUpKind kind : drops) {
                        check(allowed.contains(kind),
                                "Standard30 R" + round + " only schedules IK/MA, got " + kind);
                    }
                }
            }
            eq(p.equals(p1) ? 12 : 14, total,
                    "Standard30 " + p + " schedules all its IK/MA rounds in R1–R30 (12 for p1, 14 for p2)");
        }
        expectThrows(UnsupportedOperationException.class,
                () -> policy.schedule(p1).put(1, List.of()), "Standard30 schedule map is unmodifiable");
        expectThrows(UnsupportedOperationException.class, () -> policy.patterns().add(p1),
                "Standard30 patterns list is unmodifiable");
        expectThrows(UnsupportedOperationException.class, () -> policy.bossRounds().add(5),
                "Standard30 bossRounds list is unmodifiable");

        // Illegal arguments.
        expectThrows(IllegalArgumentException.class, () -> policy.rollPattern(null),
                "Standard30 rollPattern(null) throws");
        expectThrows(IllegalArgumentException.class, () -> policy.instaKillRounds(null),
                "Standard30 instaKillRounds(null) throws");
        expectThrows(IllegalArgumentException.class, () -> policy.instaKillRounds(new PowerUpPattern(1, 2, 0)),
                "Standard30 instaKillRounds rejects mixed IK/MA");
        expectThrows(IllegalArgumentException.class, () -> policy.maxAmmoRounds(new PowerUpPattern(1, 1, 1)),
                "Standard30 maxAmmoRounds rejects Shopping Spree pattern");
        expectThrows(IllegalArgumentException.class, () -> policy.shoppingSpreeRounds(new PowerUpPattern(1, 2, 0)),
                "Standard30 shoppingSpreeRounds rejects mixed IK/MA");
        expectThrows(IllegalArgumentException.class, () -> policy.dropsForRound(2, null),
                "Standard30 dropsForRound(round, null) throws");
        expectThrows(IllegalArgumentException.class, () -> policy.dropsForRound(2, new PowerUpPattern(1, 2, 0)),
                "Standard30 dropsForRound rejects mixed IK/MA");
        expectThrows(IllegalArgumentException.class, () -> policy.dropsForRound(2, new PowerUpPattern(1, 1, 1)),
                "Standard30 dropsForRound rejects Shopping Spree pattern");
        expectThrows(IllegalArgumentException.class, () -> policy.schedule(new PowerUpPattern(1, 1, 1)),
                "Standard30 schedule rejects Shopping Spree pattern");

        eq(List.of(PowerUpKind.DOUBLE_GOLD, PowerUpKind.CARPENTER, PowerUpKind.BONUS_GOLD),
                policy.randomDropPool(), "Standard30 random-drop pool placeholder = the AA trio in order");
        eq(policy.randomDropPool(), Standard30PowerUpPolicy.RANDOM_DROP_POOL,
                "Standard30 randomDropPool exposes the documented placeholder constant");
        eq(List.of(PowerUpKind.DOUBLE_GOLD, PowerUpKind.CARPENTER, PowerUpKind.BONUS_GOLD),
                AlienArcadiumRules.create().powerUps().randomDropPool(),
                "Standard30 placeholder pool matches AA's pool today");

        // Roll: one uniform 1–2, shared by IK and MA; both outcomes reachable.
        for (long s = 0; s < 64; s++) {
            final PowerUpPolicy up = Standard30PowerUpPolicy.create();
            final PowerUpPattern rolled = up.rollPattern(new Random(s));
            final int number = new Random(s).nextInt(2) + 1;
            eq(Standard30PowerUpPolicy.patternFor(number), rolled,
                    "Standard30 rollPattern uses one nextInt(2) draw (seed " + s + ")");
            eq(rolled.instaKillPattern(), rolled.maxAmmoPattern(),
                    "Standard30 rolled pattern locks IK and MA together (seed " + s + ")");
            check(!rolled.hasShoppingSpree(), "Standard30 rolled pattern has no Shopping Spree (seed " + s + ")");
            check(up.isLegalPattern(rolled), "Standard30 rolled pattern is legal (seed " + s + ")");
        }
        final Set<PowerUpPattern> seen = new HashSet<>();
        final RandomGenerator stream = new Random(0x5EEDL);
        for (int i = 0; i < 64; i++) {
            seen.add(Standard30PowerUpPolicy.create().rollPattern(stream));
        }
        eq(Set.of(p1, p2), seen, "Standard30 rollPattern can produce both shared patterns");
    }

    // ============================================================ MapRuleSet data

    private static void testRuleSetData() {
        final AreaDefinition a = new AreaDefinition("room_a", "Room A", "房间A", 0, 10, 0, 10);
        final AreaDefinition b = new AreaDefinition("room_b", "Room B", "房间B", 5, 15, 5, 15);
        final AreaDefinition c = new AreaDefinition("room_c", "Room C", "房间C", -20, -16, -20, -16);
        final List<AreaDefinition> areas = List.of(a, b, c);
        final List<StartArea> starts = List.of(new StartArea("park_entrance"), new StartArea("lobby"));

        final TreeMap<Integer, Double> hp = new TreeMap<>();
        hp.put(1, 100.0);
        hp.put(10, 250.0);
        final TreeMap<Integer, Double> speed = new TreeMap<>();
        speed.put(1, 2.5);
        final ZombieStatOverride alienStat = new ZombieStatOverride("alien", hp, speed, 3.0, "Alien");
        final Map<String, ZombieStatOverride> stats = new LinkedHashMap<>();
        stats.put("Alien", alienStat);
        final Map<String, String> skins = new LinkedHashMap<>();
        skins.put("Space-Grunt", "custom_space_grunt_skin");

        final MapRules rules = Standard30MapRules.of(MapKind.DE, "deadend", "Dead End", areas, starts, stats, skins);
        eq("deadend", rules.mapId(), "rule set map id");
        eq("Dead End", rules.displayName(), "rule set display name");
        eq(areas, rules.areas(), "rule set carries configured areas in order");
        eq(starts, rules.startAreas(), "rule set carries configured start-areas");

        // areaAt: containment in list order, then nearest centre, floor semantics.
        eq(a, rules.areaAt(6.0, 6.0).orElseThrow(), "areaAt prefers the first containing area in YAML order");
        eq(a, rules.areaAt(6.9, 6.9).orElseThrow(), "areaAt(6.9,6.9) floors to block 6 and hits room_a first");
        eq(b, rules.areaAt(12.0, 12.0).orElseThrow(), "areaAt returns room_b where only room_b contains the block");
        eq(b, rules.areaAt(15.9, 15.9).orElseThrow(), "areaAt floor keeps 15.9 inside room_b [5..15]");
        eq(b, rules.areaAt(25.0, 25.0).orElseThrow(), "areaAt falls back to the nearest centre (room_b)");
        eq(c, rules.areaAt(-30.0, -30.0).orElseThrow(), "areaAt falls back to the nearest centre (room_c)");
        eq("房间A", rules.areaNameAt(6.0, 6.0, "zh_CN"), "areaNameAt localises to Chinese");
        eq("Room A", rules.areaNameAt(6.0, 6.0, "en"), "areaNameAt localises to English");
        eq("Room A", rules.areaNameAt(6.0, 6.0, "fr"), "areaNameAt non-Chinese falls back to English name");
        eq("房间B", rules.areaAt(12.0, 12.0).orElseThrow().displayName("zh-TW"), "area displayName zh-TW");
        eq(a, rules.areaById(" ROOM_A ").orElseThrow(), "areaById is trimmed/case/separator tolerant");
        eq(b, rules.areaById("room-b").orElseThrow(), "areaById folds hyphen to underscore");
        check(rules.areaById("missing").isEmpty(), "areaById unknown id is empty");
        check(rules.areaById(null).isEmpty() && rules.areaById("").isEmpty(), "areaById null/blank is empty");

        // Start areas: configured list wins, normalised matching.
        check(rules.isStartArea("park_entrance") && rules.isStartArea("Park Entrance")
                        && rules.isStartArea("PARK-ENTRANCE"),
                "isStartArea matches configured start area (normalised)");
        check(rules.isStartArea("lobby") && rules.isStartArea("LOBBY"), "isStartArea matches every configured entry");
        check(!rules.isStartArea("room_a") && !rules.isStartArea(null) && !rules.isStartArea(""),
                "isStartArea rejects non-start/blank areas");
        final MapRules aaWithAreas = AlienArcadiumRules.of("aa", "Alien Arcadium", List.of(a), List.of(),
                Map.of(), Map.of());
        check(aaWithAreas.isStartArea("park_entrance"),
                "AA with explicit areas but no start-areas still falls back to park_entrance");
        final MapRules s30OtherStarts = Standard30MapRules.of(MapKind.DE, "deadend", "Dead End",
                List.of(a), List.of(new StartArea("lobby")), Map.of(), Map.of());
        check(!s30OtherStarts.isStartArea("park_entrance"),
                "Standard30 with configured start-areas does NOT include park_entrance implicitly");

        // Zombie overrides: same normalisation as MapDefinition; optional lookups.
        eq(alienStat, rules.zombieStat("alien").orElseThrow(), "zombieStat finds 'alien'");
        eq(alienStat, rules.zombieStat(" ALIEN ").orElseThrow(), "zombieStat matches upper/whitespace");
        eq(alienStat, rules.zombieStat("Alien").orElseThrow(), "zombieStat matches the original-case query");
        eq(250.0, rules.zombieStat("alien").orElseThrow().hp(12).orElseThrow(),
                "zombieStat carries P1 floor-table semantics (hp@12 -> 250)");
        check(rules.zombieStat("space_grunt").isEmpty() && rules.zombieStat("missing").isEmpty()
                        && rules.zombieStat(null).isEmpty() && rules.zombieStat(" ").isEmpty(),
                "zombieStat unknown/null/blank is empty");
        eq("custom_space_grunt_skin", rules.zombieSkin("space-grunt").orElseThrow(),
                "zombieSkin normalises the lookup key (hyphen -> underscore)");
        eq("custom_space_grunt_skin", rules.zombieSkin(" SPACE_GRUNT ").orElseThrow(),
                "zombieSkin matches upper/space/underscore");
        check(rules.zombieSkin("alien").isEmpty() && rules.zombieSkin("missing").isEmpty()
                        && rules.zombieSkin(null).isEmpty(), "zombieSkin unknown/null is empty");

        // Defensive copies: mutating the caller's inputs afterwards has no effect.
        final List<AreaDefinition> mutableAreas = new ArrayList<>(List.of(a));
        final Map<String, String> mutableSkins = new LinkedHashMap<>();
        mutableSkins.put("alien", "skin_a");
        final MapRules copied = Standard30MapRules.of(MapKind.BB, "badblood", "Bad Blood", mutableAreas,
                List.of(), Map.of(), mutableSkins);
        mutableAreas.clear();
        mutableSkins.put("alien", "skin_b");
        mutableSkins.put("new_kind", "skin_c");
        eq(List.of(a), copied.areas(), "rules defensively copy areas");
        eq("skin_a", copied.zombieSkin("alien").orElseThrow(), "rules defensively copy zombie skins");
        check(copied.zombieSkin("new_kind").isEmpty(), "rules do not see later map mutations");
        expectThrows(UnsupportedOperationException.class, () -> copied.areas().add(b),
                "areas() list is unmodifiable");
        expectThrows(UnsupportedOperationException.class,
                () -> Standard30MapRules.of(MapKind.DE, "deadend", "Dead End", List.of(a), List.of(), Map.of(), Map.of())
                        .startAreas().add(new StartArea("x")),
                "startAreas() list is unmodifiable");

        // Validation in the shared base.
        final Map<String, ZombieStatOverride> nullStat = new LinkedHashMap<>();
        nullStat.put("alien", null);
        expectThrows(IllegalArgumentException.class,
                () -> Standard30MapRules.of(MapKind.DE, "deadend", "Dead End", List.of(a), List.of(), nullStat, Map.of()),
                "MapRuleSet rejects a null zombie-stat override");
        final Map<String, String> blankSkin = new LinkedHashMap<>();
        blankSkin.put("alien", " ");
        expectThrows(IllegalArgumentException.class,
                () -> Standard30MapRules.of(MapKind.DE, "deadend", "Dead End", List.of(a), List.of(), Map.of(), blankSkin),
                "MapRuleSet rejects a blank zombie-skin override");
        expectThrows(IllegalArgumentException.class,
                () -> Standard30MapRules.of(MapKind.DE, "deadend", "Dead End",
                        java.util.Arrays.asList(a, null), List.of(), Map.of(), Map.of()),
                "MapRuleSet rejects a null area entry");
    }

    // ============================================================ resolver adapter

    private static void testResolverAdapter() {
        // null active map -> AA default rules (legacy single-map runtime safety).
        final MapRules noMap = MapRuleResolver.forMap(null);
        eq(MapKind.AA, noMap.kind(), "resolver(null) -> AA kind");
        eq("aa", noMap.mapId(), "resolver(null) -> AA map id");
        check(noMap.ufoEnabled() && noMap.endgameEnabled(), "resolver(null) -> AA UFO + Endgame enabled");
        eq(105, noMap.maxRound(), "resolver(null) -> AA max round 105");
        eq(3, noMap.hotbar().gunSlotCount(false), "resolver(null) -> AA 3 gun slots");
        eq("外星游乐园", noMap.intro().mapName("zh"), "resolver(null) -> AA Chinese map name");
        check(noMap.powerUps() instanceof AlienArcadiumPowerUpPolicy, "resolver(null) -> AA power-up policy");
        eq(12, noMap.powerUps().patternCount(), "resolver(null) -> 12 AA power-up patterns");
        eq(MapKind.AA, MapRuleResolver.defaultRules().kind(), "resolver.defaultRules() -> AA kind");
        eq(3, MapRuleResolver.defaultRules().hotbar().gunSlotCount(false), "resolver.defaultRules() -> AA gun slots");

        // Legacy AA-constructed definition (no areas / overrides) keeps AA behaviour.
        final MapDefinition aaMap = new MapDefinition("aa", "Alien Arcadium", "ZombiesAA",
                new SpawnPos(0.5, 72.0, 8.9, 0.0f, 0.0f), true, "legacy", 4,
                List.of(), List.of(), List.of(), List.of());
        eq(MapKind.AA, aaMap.kind(), "legacy aa MapDefinition infers AA kind");
        final MapRules aaRules = MapRuleResolver.forMap(aaMap);
        eq(MapKind.AA, aaRules.kind(), "resolver(AA) -> AA rules");
        eq("aa", aaRules.mapId(), "resolver(AA) keeps the map id");
        eq("Alien Arcadium", aaRules.displayName(), "resolver(AA) keeps the display name");
        check(aaRules.ufoEnabled() && aaRules.endgameEnabled(), "resolver(AA) enables UFO + Endgame");
        eq(105, aaRules.maxRound(), "resolver(AA) max round 105");
        eq(3, aaRules.hotbar().gunSlotCount(false), "resolver(AA) keeps 3 AA gun slots");
        eq("外星游乐园", aaRules.intro().mapName("zh"), "resolver(AA) intro Chinese map name");
        eq("Alien Arcadium", aaRules.intro().mapName("en"), "resolver(AA) intro English map name");
        eq(12, aaRules.powerUps().patternCount(), "resolver(AA) uses the 12-lock AA power-up policy");
        check(aaRules.areas().isEmpty(), "resolver(AA legacy no-area map) has no rule areas (runtime keeps AARegions fallback)");

        // Full P1 definition for a Standard30 map, with areas / start areas / overrides.
        final AreaDefinition alley = new AreaDefinition("alley", "Alley", "小巷", 0, 10, 0, 10);
        final TreeMap<Integer, Double> hp = new TreeMap<>();
        hp.put(1, 80.0);
        final ZombieStatOverride alienOverride = new ZombieStatOverride("alien", hp, new TreeMap<>(), null, "");
        final MapDefinition deMap = new MapDefinition("deadend", "Dead End", "ZombiesDeadEnd",
                new SpawnPos(0.5, 64.0, 0.5, 0.0f, 0.0f), false, "test", 4,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                MapKind.DE, List.of(alley), List.of(new StartArea("alley")), Map.of(),
                Map.of("alien", alienOverride), Map.of("alien", "de_alien_skin"));
        final MapRules deRules = MapRuleResolver.forMap(deMap);
        eq(MapKind.DE, deRules.kind(), "resolver(DE) -> DE kind");
        eq("deadend", deRules.mapId(), "resolver(DE) keeps the map id");
        eq("Dead End", deRules.displayName(), "resolver(DE) keeps the display name");
        check(!deRules.ufoEnabled(), "resolver(DE) disables UFO");
        check(!deRules.endgameEnabled(), "resolver(DE) disables Endgame");
        eq(30, deRules.maxRound(), "resolver(DE) max round 30");
        eq(2, deRules.powerUps().patternCount(), "resolver(DE) uses the 2-pattern Standard30 policy");
        eq(List.of(10, 20, 30), deRules.bossRounds(), "resolver(DE) boss rounds [10,20,30]");
        eq(List.of(5, 10, 15, 20, 25, 30), deRules.clearRounds(), "resolver(DE) clear rounds multiples of 5");
        eq(2, deRules.hotbar().gunSlotCount(false), "resolver(DE) default 2 gun slots");
        eq(3, deRules.hotbar().gunSlotCount(true), "resolver(DE) 3 gun slots with Extra Weapon");
        eq(List.of(alley), deRules.areas(), "resolver(DE) carries MapDefinition areas");
        eq(alley, deRules.areaAt(5.0, 5.0).orElseThrow(), "resolver(DE) area lookup uses the carried areas");
        eq("小巷", deRules.areaNameAt(5.0, 5.0, "zh"), "resolver(DE) area lookup localises");
        check(deRules.isStartArea("alley") && !deRules.isStartArea("park_entrance"),
                "resolver(DE) start areas come from the map, no AA park_entrance fallback");
        eq(alienOverride, deRules.zombieStat("alien").orElseThrow(), "resolver(DE) carries zombie-stats overrides");
        eq("de_alien_skin", deRules.zombieSkin("alien").orElseThrow(), "resolver(DE) carries zombie-skins overrides");
        eq("Dead End", deRules.intro().mapName("zh"), "resolver(DE) intro Chinese map name = displayName (no AA override)");
        eq("Dead End", deRules.intro().mapName("en"), "resolver(DE) intro English map name = displayName");
        eq(3, deRules.intro().quoteCount(), "resolver(DE) intro generic quote count = 3 paired EN/ZH quotes");

        // UNKNOWN-kind legacy definitions keep the historical AA behaviour.
        final MapDefinition mystery = new MapDefinition("mystery", "Mystery", "World",
                new SpawnPos(0.5, 64.0, 0.5, 0.0f, 0.0f), true, "", 4,
                List.of(), List.of(), List.of(), List.of());
        eq(MapKind.UNKNOWN, mystery.kind(), "legacy constructor with an unknown id yields UNKNOWN kind");
        final MapRules legacyRules = MapRuleResolver.forMap(mystery);
        eq(MapKind.AA, legacyRules.kind(), "resolver(UNKNOWN) uses the AA legacy fallback");
        eq("mystery", legacyRules.mapId(), "resolver(UNKNOWN) keeps the definition's map id");
        check(legacyRules.ufoEnabled() && legacyRules.endgameEnabled(),
                "resolver(UNKNOWN) keeps historical AA UFO + Endgame behaviour");
        eq("外星游乐园", legacyRules.intro().mapName("zh"), "resolver(UNKNOWN) keeps AA intro texts");
    }

    // ============================================================ source purity

    private static final List<String> P2_CORE_SOURCES = List.of(
            "src/main/java/io/github/zombiesaa/core/map/MapRules.java",
            "src/main/java/io/github/zombiesaa/core/map/MapRuleSet.java",
            "src/main/java/io/github/zombiesaa/core/map/MapIntroProfile.java",
            "src/main/java/io/github/zombiesaa/core/map/HotbarPolicy.java",
            "src/main/java/io/github/zombiesaa/core/map/PowerUpPolicy.java",
            "src/main/java/io/github/zombiesaa/core/map/PowerUpPattern.java",
            "src/main/java/io/github/zombiesaa/core/map/PowerUpKind.java",
            "src/main/java/io/github/zombiesaa/core/map/rules/AlienArcadiumRules.java",
            "src/main/java/io/github/zombiesaa/core/map/rules/AlienArcadiumPowerUpPolicy.java",
            "src/main/java/io/github/zombiesaa/core/map/rules/Standard30MapRules.java",
            "src/main/java/io/github/zombiesaa/core/map/rules/Standard30PowerUpPolicy.java");

    private static String readSource(final String relative) {
        final Path start = Paths.get("").toAbsolutePath();
        Path dir = start;
        while (dir != null) {
            final Path[] candidates = {
                    dir.resolve(relative),
                    dir.resolve("plugin").resolve(relative),
                    dir.resolve("09_AA复刻").resolve("plugin").resolve(relative)
            };
            for (final Path candidate : candidates) {
                if (Files.isRegularFile(candidate)) {
                    try {
                        return Files.readString(candidate);
                    } catch (final IOException ex) {
                        throw new IllegalStateException("cannot read " + candidate, ex);
                    }
                }
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("cannot locate source '" + relative + "' from " + start);
    }

    private static void testCoreSourcePurity() {
        for (final String source : P2_CORE_SOURCES) {
            final String content = readSource(source);
            final List<String> imports = content.lines().map(String::trim)
                    .filter(line -> line.startsWith("import ")).collect(Collectors.toList());
            for (final String line : imports) {
                final String target = line.substring("import ".length()).replace("static ", "").trim();
                check(target.startsWith("java.") || target.startsWith("io.github.zombiesaa.core.map."),
                        source + " only imports java.* / core.map.*, found: " + line);
            }
            for (final String forbidden : List.of("org.bukkit", "net.kyori", "io.github.zombiesaa.components",
                    "io.github.zombiesaa.game", "io.github.zombiesaa.map.", "io.github.zombiesaa.zombie",
                    "io.github.zombiesaa.hud", "io.github.zombiesaa.command", "io.github.zombiesaa.runtime",
                    "io.github.zombiesaa.i18n", "io.github.zombiesaa.weapon")) {
                final boolean imported = imports.stream()
                        .anyMatch(line -> line.substring("import ".length()).replace("static ", "").trim()
                                .startsWith(forbidden));
                check(!imported, source + " must not import " + forbidden);
            }
        }
        // The core rule packages must not be owned by legacy packages either.
        final String rules = readSource("src/main/java/io/github/zombiesaa/core/map/rules/AlienArcadiumRules.java");
        check(rules.contains("package io.github.zombiesaa.core.map.rules;"),
                "AlienArcadiumRules lives in core.map.rules");
        check(rules.contains("extends MapRuleSet"), "AlienArcadiumRules extends the shared MapRuleSet");
        final String s30 = readSource("src/main/java/io/github/zombiesaa/core/map/rules/Standard30MapRules.java");
        check(s30.contains("package io.github.zombiesaa.core.map.rules;"),
                "Standard30MapRules lives in core.map.rules");
        check(s30.contains("extends MapRuleSet"), "Standard30MapRules extends the shared MapRuleSet");
    }

    // ============================================================ main

    public static void main(final String[] args) {
        testAlienArcadiumRules();
        testAlienArcadiumPowerUps();
        testStandard30Rules();
        testStandard30PowerUps();
        testRuleSetData();
        testResolverAdapter();
        testCoreSourcePurity();
        System.out.println("MAP_RULES_SELFTEST_PASS=" + passed);
    }
}
