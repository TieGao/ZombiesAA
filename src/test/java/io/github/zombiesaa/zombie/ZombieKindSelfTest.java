package io.github.zombiesaa.zombie;

import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.WaveDefinition;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.zombie.CubeSpawnSafety;
import io.github.zombiesaa.zombie.DamageReductionRules;
import io.github.zombiesaa.zombie.EndgameRules;
import io.github.zombiesaa.zombie.ElderGuardianWarningSequence;
import io.github.zombiesaa.zombie.FireballRules;
import io.github.zombiesaa.zombie.GiantWarningSequence;
import io.github.zombiesaa.zombie.HeavyMobRules;
import io.github.zombiesaa.zombie.InstaKillRules;
import io.github.zombiesaa.zombie.RainbowArmorPalette;
import io.github.zombiesaa.zombie.RangedVolleyRules;
import io.github.zombiesaa.zombie.SpecialMobRules;
import io.github.zombiesaa.zombie.SpaceBlasterRules;
import io.github.zombiesaa.zombie.StrengthRules;
import io.github.zombiesaa.zombie.UfoDropRules;
import io.github.zombiesaa.zombie.UfoVisualRules;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import io.github.zombiesaa.zombie.ZombieKind;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import io.github.zombiesaa.game.*;

/**
 * Split from {@code M5RoundSelfTest} during the 2026-12-21 src cleanup;
 * same assertions, same PASS accounting.
 */
public final class ZombieKindSelfTest {

    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        // Number-aware equality so int/long/Integer literals and double stats
        // can all be compared with one overload without Java overload ambiguity.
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

    private static <T extends Throwable> void expectThrows(final Class<T> expected, final Runnable action,
                                                           final String name) {
        try {
            action.run();
        } catch (final Throwable thrown) {
            if (expected.isInstance(thrown)) {
                passed++;
                return;
            }
            throw new AssertionError("FAIL: " + name + " threw " + thrown.getClass().getName(), thrown);
        }
        throw new AssertionError("FAIL: " + name + " did not throw " + expected.getName());
    }

    private static void testZombieKindCatalog() {
        eq(31L, ZombieKind.values().length,
                "18 R1-R30 + 4 R31-R60 + 8 R61-R105 round kinds + EARTHWORM summon = 31 ZombieKind constants");
        final List<String> expectedIds = List.of("alien", "eye_hunter", "pig_zombie", "space_grunt",
                "worm_zombie", "space_blaster", "rainbow_zombie", "blob", "sentinel", "clown", "ghast",
                "chagluglu", "iron_golem", "giant", "giant_iron", "giant_diamond", "magma_blob", "mega_blob",
                "the_old_one", "mega_magma", "mini_space_blaster", "charged_creeper",
                "zombie_wolf", "blaze", "fire_lord", "molten_zombie", "rainbow_giant", "da_bomb",
                "guardian_zombie", "world_ender",
                "earthworm");
        final EnumSet<ZombieKind> ranged = EnumSet.of(ZombieKind.EYE_HUNTER, ZombieKind.SPACE_BLASTER,
                ZombieKind.RAINBOW_ZOMBIE, ZombieKind.CLOWN, ZombieKind.GHAST,
                ZombieKind.MINI_SPACE_BLASTER, ZombieKind.BLAZE, ZombieKind.GUARDIAN_ZOMBIE,
                ZombieKind.WORLD_ENDER);
        final List<String> ids = new ArrayList<>();
        for (final ZombieKind kind : ZombieKind.values()) {
            ids.add(kind.id());
            check(kind.displayName() != null && !kind.displayName().isBlank(),
                    kind.id() + " has a display name");
            check(kind.maxHealth() > 0.0, kind.id() + " has positive max health");
            check(kind.attackDamage() >= 0.0, kind.id() + " has non-negative attack damage");
            check(kind.movementSpeed() > 0.0, kind.id() + " has positive movement speed");
            eq(ranged.contains(kind), kind.ranged(), kind.id() + " ranged flag");
            check(ZombieKind.byId(kind.id()) == kind, "byId round-trips " + kind.id());
        }
        eq(expectedIds, ids, "ZombieKind declaration order");
        // byId normalisation (spaces / dashes / case)
        eq(ZombieKind.EYE_HUNTER, ZombieKind.byId("Eye Hunter"), "byId 'Eye Hunter'");
        eq(ZombieKind.GIANT_IRON, ZombieKind.byId("giant-iron"), "byId 'giant-iron'");
        eq(ZombieKind.GIANT_DIAMOND, ZombieKind.byId(" GIANT_DIAMOND "), "byId trimmed upper-case");
        eq(ZombieKind.SPACE_GRUNT, ZombieKind.byId("space grunt"), "byId 'space grunt'");
        eq(null, ZombieKind.byId("no_such_kind"), "byId rejects an unknown id");
        eq(null, ZombieKind.byId(null), "byId accepts null");
        // 2026-12-20 xAlign authoritative table: Zombie (= ALIEN) 3.0 attack /
        // 0.38 speed; the other kinds' defaults are their first anchors where
        // they only appear late, otherwise a low round-1 baseline.
        eq(20.0, ZombieKind.ALIEN.maxHealth(), "Alien keeps 20 HP");
        eq(3.0, ZombieKind.ALIEN.attackDamage(), "Zombie (alien) Attack Power 3.0");
        eq(0.38, ZombieKind.ALIEN.movementSpeed(), "Zombie (alien) speed 0.38 (xAlign)");
        eq(20.0, ZombieKind.EYE_HUNTER.maxHealth(), "Eye Hunter keeps 20 HP");
        eq(2.0, ZombieKind.EYE_HUNTER.attackDamage(), "Eye Hunter Attack Power 2.0");
        eq(0.37, ZombieKind.EYE_HUNTER.movementSpeed(),
                "Eye Hunter late speed default 0.37 (task-51 table; R1 0.33 via ZombieRoundStats)");
        check(ZombieKind.EYE_HUNTER.ranged(), "Eye Hunter is ranged (skeleton bow)");
        // R61-R105 additions: ids parse and the xAlign stats stay pinned.
        eq(ZombieKind.ZOMBIE_WOLF, ZombieKind.byId("Zombie Wolf"), "byId 'Zombie Wolf' -> zombie_wolf");
        eq(ZombieKind.RAINBOW_GIANT, ZombieKind.byId("rainbow-giant"), "byId 'rainbow-giant' -> rainbow_giant");
        eq(ZombieKind.GUARDIAN_ZOMBIE, ZombieKind.byId("guardian_zombie"), "byId guardian_zombie");
        eq(ZombieKind.WORLD_ENDER, ZombieKind.byId("world_ender"), "byId world_ender");
        eq(200.0, ZombieKind.ZOMBIE_WOLF.maxHealth(), "Zombie Wolf default HP 200 (R61 anchor)");
        eq(80.0, ZombieKind.BLAZE.maxHealth(), "Blaze default HP 80 (R64 anchor)");
        eq(6.0, ZombieKind.BLAZE.attackDamage(), "Blaze Attack Power 6.0 (xAlign)");
        eq(120.0, ZombieKind.FIRE_LORD.maxHealth(), "Fire Lord default HP 120 (R65 anchor)");
        eq(120.0, ZombieKind.MOLTEN_ZOMBIE.maxHealth(), "Molten Zombie default HP 120 (R65 anchor)");
        eq(650.0, ZombieKind.RAINBOW_GIANT.maxHealth(),
                "Rainbow Giant default HP 650 (R54 anchor; per-round values via ZombieRoundStats)");
        eq(50.0, ZombieKind.DA_BOMB.maxHealth(), "Da Bomb default HP 50 (R66 anchor)");
        eq(100.0, ZombieKind.GUARDIAN_ZOMBIE.maxHealth(), "Guardian Zombie default HP 100 (R89 anchor)");
        eq(500.0, ZombieKind.WORLD_ENDER.maxHealth(), "World Ender HP 500 (archived NamuWiki cross-check)");
        eq(2.0, ZombieKind.WORLD_ENDER.attackDamage(), "World Ender Attack Power 2.0 (xAlign)");
        // Giant family base Attack Power 50.0 with Weakness 8 -> effective 18.0.
        for (final ZombieKind giant : new ZombieKind[] {ZombieKind.GIANT, ZombieKind.GIANT_IRON,
                ZombieKind.GIANT_DIAMOND, ZombieKind.RAINBOW_GIANT}) {
            eq(50.0, giant.attackDamage(), giant.id() + " base Attack Power 50.0 (xAlign)");
            eq(18.0, ZombieRoundStats.effectiveAttackDamage(giant),
                    giant.id() + " effective melee 18.0 after Weakness 8 (50 - 8 x 4)");
        }
        eq(18.0, ZombieRoundStats.GIANT_MELEE_DAMAGE, "Giant Weakness 8 formula constant 18.0");
        // Full 2026-12-20 xAlign Attack Power column, one assertion per kind.
        final Object[] xalignAttack = {
                ZombieKind.ALIEN, 3.0, ZombieKind.EYE_HUNTER, 2.0, ZombieKind.PIG_ZOMBIE, 5.0,
                ZombieKind.WORM_ZOMBIE, 3.0, ZombieKind.EARTHWORM, 3.0,
                ZombieKind.SPACE_BLASTER, 3.0, ZombieKind.RAINBOW_ZOMBIE, 3.0,
                ZombieKind.BLOB, 0.0, ZombieKind.SENTINEL, 3.0, ZombieKind.CLOWN, 3.0,
                ZombieKind.GHAST, 0.0, ZombieKind.CHAGLUGLU, 3.0, ZombieKind.IRON_GOLEM, 0.0,
                ZombieKind.GIANT, 50.0, ZombieKind.GIANT_IRON, 50.0,
                ZombieKind.GIANT_DIAMOND, 50.0, ZombieKind.RAINBOW_GIANT, 50.0,
                ZombieKind.MAGMA_BLOB, 0.0, ZombieKind.THE_OLD_ONE, 9.0,
                ZombieKind.MEGA_BLOB, 0.0, ZombieKind.MEGA_MAGMA, 0.0,
                ZombieKind.MINI_SPACE_BLASTER, 3.0, ZombieKind.CHARGED_CREEPER, 2.0,
                ZombieKind.ZOMBIE_WOLF, 4.0, ZombieKind.BLAZE, 6.0,
                ZombieKind.FIRE_LORD, 3.0, ZombieKind.MOLTEN_ZOMBIE, 3.0,
                ZombieKind.DA_BOMB, 3.0, ZombieKind.GUARDIAN_ZOMBIE, 3.0,
                ZombieKind.WORLD_ENDER, 2.0,
        };
        for (int i = 0; i < xalignAttack.length; i += 2) {
            final ZombieKind k = (ZombieKind) xalignAttack[i];
            eq((Double) xalignAttack[i + 1], k.attackDamage(), k.id() + " Attack Power (xAlign table)");
        }
        eq(4.0, ZombieKind.SPACE_GRUNT.attackDamage(),
                "Space Grunt is not in the xAlign table and keeps attack 4.0");
        eq(0.0, ZombieKind.IRON_GOLEM.attackDamage(), "Iron Golem Attack Power 0.0 (xAlign)");
        eq(0.0, ZombieRoundStats.effectiveAttackDamage(ZombieKind.IRON_GOLEM),
                "Iron Golem ATTACK_DAMAGE 0.0; task-21 manual melee uses Strength instead");
        // xAlign speed column: Zombie 0.38, Worm Zombie 0.36. Earthworm's enum
        // field is the legacy 0.465 fallback; its live spawn speed is 0.345
        // (see the ZombieRoundStats.movementSpeed checks below).
        eq(0.38, ZombieKind.ALIEN.movementSpeed(), "Zombie speed 0.38 (xAlign)");
        eq(0.36, ZombieKind.WORM_ZOMBIE.movementSpeed(), "Worm Zombie speed 0.36 (xAlign)");
        eq(0.465, ZombieKind.EARTHWORM.movementSpeed(),
                "Earthworm enum fallback 0.465 (live spawn speed is ZombieRoundStats 0.345)");
        check(ZombieKind.RAINBOW_GIANT.movementSpeed() > 0.0, "Rainbow Giant has positive speed");
        // 2026-12-23 split collision teams: cubes share aa_slime, Giants alone
        // in aa_giant (which keeps the default ALWAYS collision rule).
        check(ZombieCollisionTeams.SLIME_TEAM_NAME.length() <= 16
                        && ZombieCollisionTeams.GIANT_TEAM_NAME.length() <= 16,
                "both collision team names fit the scoreboard 16-character limit");
        check(!ZombieCollisionTeams.SLIME_TEAM_NAME.equals(ZombieCollisionTeams.GIANT_TEAM_NAME),
                "slime and Giant collision teams are separate");
        for (final ZombieKind k : new ZombieKind[] {ZombieKind.BLOB, ZombieKind.MAGMA_BLOB,
                ZombieKind.MEGA_BLOB, ZombieKind.MEGA_MAGMA}) {
            check(ZombieCollisionTeams.usesSlimeTeam(k),
                    k.id() + " belongs to the slime/Magma Cube collision team");
            check(!ZombieCollisionTeams.usesGiantTeam(k),
                    k.id() + " is not in the Giant-only collision team");
        }
        for (final ZombieKind k : new ZombieKind[] {ZombieKind.GIANT, ZombieKind.GIANT_IRON,
                ZombieKind.GIANT_DIAMOND, ZombieKind.RAINBOW_GIANT}) {
            check(ZombieCollisionTeams.usesGiantTeam(k),
                    k.id() + " belongs to the Giant-only collision team");
            check(!ZombieCollisionTeams.usesSlimeTeam(k),
                    k.id() + " is not in the slime/Magma Cube collision team");
        }
        for (final ZombieKind k : new ZombieKind[] {ZombieKind.ALIEN, ZombieKind.CLOWN,
                ZombieKind.BLAZE, ZombieKind.CHARGED_CREEPER, ZombieKind.IRON_GOLEM}) {
            check(!ZombieCollisionTeams.usesSlimeTeam(k)
                            && !ZombieCollisionTeams.usesGiantTeam(k),
                    k.id() + " does not join either collision team");
        }
        check(!ZombieCollisionTeams.usesSlimeTeam(null)
                        && !ZombieCollisionTeams.usesGiantTeam(null),
                "null kind is rejected by both collision-team predicates");
    }

    public static void main(final String[] args) throws Exception {
        testZombieKindCatalog();
        System.out.println("ZOMBIE_KIND_SELFTEST_PASS=" + passed);
    }
}
