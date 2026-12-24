package io.github.zombiesaa.selftest.runtime;
import io.github.zombiesaa.core.content.LuckyReward;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.platform.ItemLore;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameIntroText;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.CombatRules;

import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.compat.SoundCompat;
import io.github.zombiesaa.core.session.*;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapInterfaceText;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapRuntime;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.components.ComponentHologramText;
import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.components.PowerUpDisplayRules;
import io.github.zombiesaa.components.PowerUpWindowRules;
import io.github.zombiesaa.components.ReviveHologramRules;
import io.github.zombiesaa.components.ReviveService;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponCombat;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.zombie.CubeSpawnSafety;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.zombie.CubeGroundMovement;
import io.github.zombiesaa.zombie.CubeGroundRules;
import io.github.zombiesaa.zombie.DamageReductionRules;
import io.github.zombiesaa.zombie.ElderGuardianWarningSequence;
import io.github.zombiesaa.zombie.ZombieCollisionTeams;
import io.github.zombiesaa.zombie.GiantWarningSequence;
import io.github.zombiesaa.zombie.HiddenNameTagTeams;
import io.github.zombiesaa.zombie.InstaKillRules;
import io.github.zombiesaa.zombie.UfoDropRules;
import io.github.zombiesaa.zombie.UfoOpeningAnimation;
import io.github.zombiesaa.zombie.UfoVisualRules;
import io.github.zombiesaa.zombie.VanillaMobVariants;
import io.github.zombiesaa.zombie.ZombieAppearance;
import io.github.zombiesaa.zombie.ZombieHead;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.zombie.ZombieManager;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import io.github.zombiesaa.zombie.ZombieTags;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.UseEffects;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Squid;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Admin-only, player-free server-side self-test for the M2 Bukkit runtime.
 *
 * <p>It verifies everything that can be checked without a connected client:
 * the loaded map config and safe floor cells, item PDC round-trip, block
 * snapshot/restore, a real zombie spawn with attributes/equipment/PDC, a
 * scoreboard objective, and a block ray trace. It never claims to replace
 * client verification of HUD rendering, clicks, inventory UI or death screens.</p>
 */
public final class RuntimeSelfTest {
    private RuntimeSelfTest() {
    }

    public static List<String> run(final MapDefinition map, final World world,
                            final WeaponItemFactory weapons, final NamespacedKey zombieKey) {
        final List<String> lines = new ArrayList<>();
        final int[] counts = {0, 0}; // pass, fail

        check(lines, counts, "map.id", "aa".equals(map.id()), "map.id=" + map.id());
        check(lines, counts, "map.world", world.getName().equals(map.world()),
                "configured=" + map.world() + " loaded=" + world.getName());
        check(lines, counts, "map.rounds", map.maxRound() >= 1,
                "maxRound=" + map.maxRound() + " rounds=" + map.rounds().size());
        check(lines, counts, "map.doors.nonempty", !map.doors().isEmpty(), "doors=" + map.doors().size());
        check(lines, counts, "map.windows.nonempty", !map.windows().isEmpty(), "windows=" + map.windows().size());
        check(lines, counts, "map.spawnpoints.nonempty", !map.spawnPoints().isEmpty(),
                "spawnPoints=" + map.spawnPoints().size());
        if (map.spawnPoints().isEmpty()) {
            // A malformed config must produce FAIL lines, not an uncaught
            // IndexOutOfBoundsException from the spawn/raytrace sections.
            counts[1]++;
            lines.add("RUNTIME_SELFTEST_PASS=" + counts[0] + " FAIL=" + counts[1]);
            return lines;
        }

        // ---- M5: rounds 1–30, transcribed from 02_数值表/AA全回合刷怪表.md ----
        // expected round totals, then expected wave offsets (seconds from round start)
        // 17:30: totals from the zombiesutils-core 2.7.1 wave data (R2 13, R15 36, R18 49;
        // the other 27 rounds match the old NamuWiki-derived draft).
        final int[] m5Totals = {12, 13, 14, 17, 16, 18, 18, 21, 24, 23,
                25, 30, 33, 48, 36, 39, 44, 49, 58, 41, 51, 38, 49, 45, 1, 45, 51, 54, 60, 52};
        final int[][] m5Delays = {
                {10, 13, 16, 19}, {10, 14, 18, 22}, {10, 13, 16, 19}, {10, 14, 17, 21, 25, 28},
                {10, 14, 18, 22, 26, 30}, {10, 14, 19, 23, 28, 32}, {10, 15, 19, 23, 27, 31},
                {10, 15, 20, 25, 30, 35}, {10, 14, 19, 23, 28, 32}, {10, 16, 22, 27, 33, 38},
                {10, 16, 21, 27, 32, 38}, {10, 16, 22, 28, 34, 40}, {10, 16, 22, 28, 34, 40},
                {10, 16, 21, 26, 31, 36}, {10, 17, 24, 31, 38, 46}, {10, 16, 22, 27, 33, 38},
                {10, 14, 19, 23, 28, 32}, {10, 14, 19, 23, 28, 32}, {10, 14, 18, 22, 26, 30},
                {10, 15, 21, 26, 31, 36}, {10, 14, 19, 23, 28, 32}, {10, 14, 19, 23, 28, 34},
                {10, 14, 18, 22, 26, 30}, {10, 14, 19, 23, 28, 32}, {10},
                {10, 23, 36}, {10, 22, 34}, {10, 20, 30}, {10, 24, 38}, {10, 22, 34}};
        boolean structureOk = map.maxRound() >= 30;
        final StringBuilder structureProblems = new StringBuilder();
        final EnumSet<ZombieKind> usedKinds = EnumSet.noneOf(ZombieKind.class);
        for (int r = 1; r <= 30; r++) {
            final RoundDefinition rd = map.round(r).orElse(null);
            if (rd == null) {
                structureOk = false;
                structureProblems.append('R').append(r).append(":missing ");
                continue;
            }
            usedKinds.addAll(rd.zombies().keySet());
            if (rd.totalZombies() != m5Totals[r - 1] || rd.waveCount() != m5Delays[r - 1].length) {
                structureOk = false;
                structureProblems.append('R').append(r).append(":total/waves=")
                        .append(rd.totalZombies()).append('/').append(rd.waveCount()).append(' ');
                continue;
            }
            final List<io.github.zombiesaa.map.WaveDefinition> waves = rd.waves();
            for (int w = 0; w < waves.size(); w++) {
                if (waves.get(w).atSeconds() != m5Delays[r - 1][w]) {
                    structureOk = false;
                    structureProblems.append('R').append(r).append(":at[").append(w).append("]=")
                            .append(waves.get(w).atSeconds()).append(' ');
                }
            }
        }
        check(lines, counts, "rounds.r1_30.structure", structureOk,
                "maxRound=" + map.maxRound() + " checked=30"
                        + (structureProblems.length() == 0 ? "" : " problems=" + structureProblems));
        // R1–R30 use 18 round kinds; ZombieKind also contains EARTHWORM (the
        // Worm Zombie death summon), which is deliberately not in any round table.
        check(lines, counts, "rounds.r1_30.kinds", usedKinds.size() == 18
                        && !usedKinds.contains(ZombieKind.EARTHWORM),
                "used=" + usedKinds.size() + "/18 round kinds (ZombieKind total=" + ZombieKind.values().length + ")");

        // Explicit per-kind / per-wave numbers written in the archived source:
        // R5/R7 counts, R25 boss, R26 magma, and the giant placements annotated
        // as "(巨人)" in the wave-delay column (R15/R20 gold, R22/R24 iron, R30 diamond).
        boolean explicitOk = waveCount(map, 15, 5, ZombieKind.GIANT) == 1
                && roundKindTotal(map, 15, ZombieKind.GIANT) == 1
                && waveCount(map, 20, 2, ZombieKind.GIANT) == 1
                && waveCount(map, 20, 4, ZombieKind.GIANT) == 1
                && roundKindTotal(map, 20, ZombieKind.GIANT) == 2
                && waveCount(map, 22, 3, ZombieKind.GIANT_IRON) == 1
                && waveCount(map, 22, 5, ZombieKind.GIANT_IRON) == 1
                && roundKindTotal(map, 22, ZombieKind.GIANT_IRON) == 2
                && waveCount(map, 24, 1, ZombieKind.GIANT_IRON) == 1
                && waveCount(map, 24, 3, ZombieKind.GIANT_IRON) == 1
                && waveCount(map, 24, 5, ZombieKind.GIANT_IRON) == 1
                && roundKindTotal(map, 24, ZombieKind.GIANT_IRON) == 3
                && waveCount(map, 30, 0, ZombieKind.GIANT_DIAMOND) == 1
                && waveCount(map, 30, 1, ZombieKind.GIANT_DIAMOND) == 1
                && waveCount(map, 30, 2, ZombieKind.GIANT_DIAMOND) == 2
                && roundKindTotal(map, 30, ZombieKind.GIANT_DIAMOND) == 4
                && roundKindTotal(map, 25, ZombieKind.MEGA_BLOB) == 1
                && waveCount(map, 25, 0, ZombieKind.MEGA_BLOB) == 1
                && roundKindTotal(map, 5, ZombieKind.SPACE_GRUNT) == 7
                && roundKindTotal(map, 5, ZombieKind.WORM_ZOMBIE) == 9
                && roundKindTotal(map, 7, ZombieKind.PIG_ZOMBIE) == 6
                && roundKindTotal(map, 7, ZombieKind.WORM_ZOMBIE) == 12
                && roundKindTotal(map, 26, ZombieKind.MAGMA_BLOB) == 45
                && waveCount(map, 26, 0, ZombieKind.MAGMA_BLOB) == 15
                && waveCount(map, 26, 1, ZombieKind.MAGMA_BLOB) == 15
                && waveCount(map, 26, 2, ZombieKind.MAGMA_BLOB) == 15;
        check(lines, counts, "rounds.r1_30.explicit_counts", explicitOk,
                "giants R15/R20/R22/R24/R30 + R25 + R26 + R5/R7");

        // ---- M5 R31-R60: zombiesutils-core 2.7.1 wave data ----
        // Expected round totals and wave offsets (seconds from round start) for
        // R31-R60, plus the four new kinds that only appear from R31 on. The
        // per-wave species split inside WINDOW/SLIME is the documented estimate;
        // totals/waves/spawn-class counts come straight from the mod data.
        final int[] m5Totals31 = {68, 66, 68, 64, 1, 75, 66, 75, 69, 86, 82, 105, 96, 75, 81, 55,
                65, 73, 108, 88, 91, 82, 71, 80, 97, 25, 25, 87, 13, 62};
        final int[][] m5Delays31 = {
                {10, 22, 34}, {10, 21, 32}, {10, 22, 34}, {10, 22, 34}, {10},
                {10, 22, 34}, {10, 20, 31}, {10, 22, 34}, {10, 22, 34}, {10, 22, 34, 37, 45},
                {10, 21, 32}, {10, 22, 34}, {10, 13, 22, 25, 34, 37}, {10, 22, 34}, {10, 22, 34, 35},
                {10, 21, 32, 35}, {10, 20, 30}, {10, 20, 30, 33}, {10, 21, 32}, {10, 22, 34, 37},
                {10, 20, 30, 33}, {10, 22, 34, 37}, {10, 22, 34, 37}, {10, 20, 32, 35, 39},
                {10, 16, 22, 28, 34, 40}, {10, 14, 18}, {10, 14, 18}, {10, 22, 34, 37, 38},
                {10, 14, 18, 22, 26, 30}, {10, 20, 30, 33}};
        boolean structureOk31 = map.maxRound() >= 60;
        final StringBuilder structureProblems31 = new StringBuilder();
        final EnumSet<ZombieKind> usedKinds31 = EnumSet.noneOf(ZombieKind.class);
        for (int r = 31; r <= 60; r++) {
            final RoundDefinition rd = map.round(r).orElse(null);
            if (rd == null) {
                structureOk31 = false;
                structureProblems31.append('R').append(r).append(":missing ");
                continue;
            }
            usedKinds31.addAll(rd.zombies().keySet());
            if (rd.totalZombies() != m5Totals31[r - 31] || rd.waveCount() != m5Delays31[r - 31].length) {
                structureOk31 = false;
                structureProblems31.append('R').append(r).append(":total/waves=")
                        .append(rd.totalZombies()).append('/').append(rd.waveCount()).append(' ');
                continue;
            }
            final List<io.github.zombiesaa.map.WaveDefinition> waves = rd.waves();
            for (int w = 0; w < waves.size(); w++) {
                if (waves.get(w).atSeconds() != m5Delays31[r - 31][w]) {
                    structureOk31 = false;
                    structureProblems31.append('R').append(r).append(":at[").append(w).append("]=")
                            .append(waves.get(w).atSeconds()).append(' ');
                }
            }
        }
        check(lines, counts, "rounds.r31_60.structure", structureOk31,
                "maxRound=" + map.maxRound() + " checked=31..60"
                        + (structureProblems31.length() == 0 ? "" : " problems=" + structureProblems31));
        final EnumSet<ZombieKind> expectedNewKinds = EnumSet.of(ZombieKind.THE_OLD_ONE,
                ZombieKind.MEGA_MAGMA, ZombieKind.MINI_SPACE_BLASTER, ZombieKind.CHARGED_CREEPER);
        final boolean newKindsOk = usedKinds31.containsAll(expectedNewKinds)
                && !usedKinds31.contains(ZombieKind.EARTHWORM);
        check(lines, counts, "rounds.r31_60.kinds", newKindsOk,
                "used=" + usedKinds31.size() + " newKinds(the_old_one/mega_magma/mini_space_blaster/"
                        + "charged_creeper)=" + usedKinds31.containsAll(expectedNewKinds));

        // ---- M5 R61-R105: zombiesutils-core 2.7.1 wave data (appended 2026-12-20) ----
        // Expected round totals and wave offsets (mod ticks/20) for R61-R105.
        // Totals/waves/offsets/spawn classes come straight from the mod data
        // (the archive's R71/R74/R87/R99 totals and X0 wave counts differ; the
        // mod wins).  R61-R100 include the eight new kinds (zombie_wolf, blaze,
        // fire_lord, molten_zombie, rainbow_giant, da_bomb, guardian_zombie,
        // world_ender); R101 is the World Ender BOSS and R102-R105 are the
        // paper-holding the_old_one welfare rounds that end in victory.
        final int[] m5Totals61 = {90, 70, 90, 92, 87, 89, 86, 87, 87, 84, 95, 73, 92, 90, 86, 91, 89, 90, 89, 89,
                95, 75, 95, 96, 93, 94, 94, 93, 92, 91, 97, 77, 97, 98, 95, 95, 94, 95, 95, 97, 1, 1, 1, 1, 1};
        final int[][] m5Delays61 = {
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 27, 32}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
                {10, 14, 18, 22, 26, 30}, {5}, {5}, {5}, {5}, {5}};
        boolean structureOk61 = map.maxRound() == 105 && map.rounds().size() == 105;
        final StringBuilder structureProblems61 = new StringBuilder();
        final EnumSet<ZombieKind> usedKinds61 = EnumSet.noneOf(ZombieKind.class);
        for (int r = 61; r <= 105; r++) {
            final RoundDefinition rd = map.round(r).orElse(null);
            if (rd == null) {
                structureOk61 = false;
                structureProblems61.append('R').append(r).append(":missing ");
                continue;
            }
            usedKinds61.addAll(rd.zombies().keySet());
            if (rd.totalZombies() != m5Totals61[r - 61] || rd.waveCount() != m5Delays61[r - 61].length) {
                structureOk61 = false;
                structureProblems61.append('R').append(r).append(":total/waves=")
                        .append(rd.totalZombies()).append('/').append(rd.waveCount()).append(' ');
                continue;
            }
            final List<io.github.zombiesaa.map.WaveDefinition> waves = rd.waves();
            for (int w = 0; w < waves.size(); w++) {
                if (waves.get(w).atSeconds() != m5Delays61[r - 61][w]) {
                    structureOk61 = false;
                    structureProblems61.append('R').append(r).append(":at[").append(w).append("]=")
                            .append(waves.get(w).atSeconds()).append(' ');
                }
            }
        }
        check(lines, counts, "rounds.r61_105.structure", structureOk61,
                "maxRound=" + map.maxRound() + " rounds=" + map.rounds().size() + " checked=61..105"
                        + (structureProblems61.length() == 0 ? "" : " problems=" + structureProblems61));
        final EnumSet<ZombieKind> expectedNewKinds61 = EnumSet.of(ZombieKind.ZOMBIE_WOLF,
                ZombieKind.BLAZE, ZombieKind.FIRE_LORD, ZombieKind.MOLTEN_ZOMBIE,
                ZombieKind.RAINBOW_GIANT, ZombieKind.DA_BOMB, ZombieKind.GUARDIAN_ZOMBIE,
                ZombieKind.WORLD_ENDER);
        final boolean newKindsOk61 = usedKinds61.containsAll(expectedNewKinds61)
                && usedKinds61.size() == 17
                && !usedKinds61.contains(ZombieKind.EARTHWORM)
                && !usedKinds61.contains(ZombieKind.GIANT_DIAMOND);
        check(lines, counts, "rounds.r61_105.kinds", newKindsOk61,
                "used=" + usedKinds61.size() + "/17 newKinds(zombie_wolf/blaze/fire_lord/molten_zombie/"
                        + "rainbow_giant/da_bomb/guardian_zombie/world_ender)="
                        + usedKinds61.containsAll(expectedNewKinds61));
        final boolean finalRoundsOk = map.round(101).map(rd -> rd.totalZombies() == 1
                        && rd.waveCount() == 1 && rd.waves().get(0).atSeconds() == 5
                        && rd.zombies().size() == 1
                        && rd.zombies().getOrDefault(ZombieKind.WORLD_ENDER, 0) == 1).orElse(false)
                && map.round(102).map(rd -> rd.totalZombies() == 1
                        && rd.zombies().getOrDefault(ZombieKind.THE_OLD_ONE, 0) == 1).orElse(false)
                && map.round(105).map(rd -> rd.totalZombies() == 1 && rd.waveCount() == 1
                        && rd.waves().get(0).atSeconds() == 5
                        && rd.zombies().size() == 1
                        && rd.zombies().getOrDefault(ZombieKind.THE_OLD_ONE, 0) == 1).orElse(false)
                && map.round(106).isEmpty();
        check(lines, counts, "rounds.r61_105.final_rounds", finalRoundsOk,
                "R101=world_ender@5s, R102..R105=the_old_one@5s, R106 absent, maxRound=" + map.maxRound());
        // Victory path: onRoundCleared() marks victory when the just-cleared
        // round >= maxRound; with maxRound=105 and R105 total=1, killing R105's
        // last zombie (remaining -> 0) reaches markGameOver(true) and never
        // starts a round 106.  This pins the data prerequisite for that path.
        final int lastRound = map.maxRound();
        final boolean lastKillWins = lastRound == 105
                && map.round(lastRound).map(rd -> rd.totalZombies() == 1).orElse(false)
                && map.round(lastRound + 1).isEmpty();
        check(lines, counts, "rounds.r61_105.last_round_victory_data", lastKillWins,
                "maxRound=" + lastRound + " R105 total=1, round 106 absent");

        for (final DoorDefinition door : map.doors()) {
            check(lines, counts, "door." + door.id() + ".trigger_near_body",
                    door.blocks().stream().anyMatch(b -> Math.abs(b.x() - door.trigger().x()) <= 2
                            && Math.abs(b.z() - door.trigger().z()) <= 2), "trigger=" + door.trigger());
        }
        for (final WindowDefinition window : map.windows()) {
            check(lines, counts, "window." + window.id() + ".trigger_not_in_blocks",
                    !window.blocks().contains(window.trigger()), "trigger=" + window.trigger());
            final BlockPos triggerPos = window.trigger();
            final Material triggerMaterial = world.getBlockAt(
                    triggerPos.x(), triggerPos.y(), triggerPos.z()).getType();
            check(lines, counts, "window." + window.id() + ".trigger_is_repair_carpet",
                    triggerMaterial == Material.LIGHT_GRAY_CARPET,
                    "trigger=" + triggerPos + " block=" + triggerMaterial);
            final java.util.Optional<PowerUpWindowRules.Relocation> triggerRelocation =
                    PowerUpWindowRules.findRelocation(triggerPos.centerX(), triggerPos.y() + 0.6,
                            triggerPos.centerZ(), map.windows());
            final boolean triggerRelocationOk = triggerRelocation.isPresent()
                    && window.id().equals(triggerRelocation.get().windowId())
                    && Math.abs(triggerRelocation.get().x() - triggerPos.centerX()) < 1e-9
                    && Math.abs(triggerRelocation.get().y() - (triggerPos.y() + 0.5)) < 1e-9
                    && Math.abs(triggerRelocation.get().z() - triggerPos.centerZ()) < 1e-9;
            check(lines, counts, "powerup.window." + window.id() + ".relocation_targets_carpet",
                    triggerRelocationOk, "relocation=" + triggerRelocation);
            double minBoardX = Double.POSITIVE_INFINITY;
            double maxBoardX = Double.NEGATIVE_INFINITY;
            double minBoardY = Double.POSITIVE_INFINITY;
            double minBoardZ = Double.POSITIVE_INFINITY;
            double maxBoardZ = Double.NEGATIVE_INFINITY;
            for (final BlockPos board : window.blocks()) {
                minBoardX = Math.min(minBoardX, board.x());
                maxBoardX = Math.max(maxBoardX, board.x() + 1.0);
                minBoardY = Math.min(minBoardY, board.y());
                minBoardZ = Math.min(minBoardZ, board.z());
                maxBoardZ = Math.max(maxBoardZ, board.z() + 1.0);
            }
            final double openingCenterX = (minBoardX + maxBoardX) / 2.0;
            final double openingCenterZ = (minBoardZ + maxBoardZ) / 2.0;
            final java.util.Optional<PowerUpWindowRules.Relocation> openingRelocation =
                    PowerUpWindowRules.findRelocation(openingCenterX, minBoardY + 0.5,
                            openingCenterZ, map.windows());
            check(lines, counts, "powerup.window." + window.id() + ".opening_center_relocates",
                    openingRelocation.isPresent() && window.id().equals(openingRelocation.get().windowId()),
                    "openingCenter=(" + openingCenterX + "," + (minBoardY + 0.5) + "," + openingCenterZ
                            + ") relocation=" + openingRelocation);
            // 2026-12-19 20:0x: zombies could not break the other windows' bottom
            // board row when it was modelled as a decorative sill. Every normal
            // window is back to 6 breakable boards (no sill); only the player-
            // marked special win_parkentrance_n1 keeps 6 boards + 3 sill blocks.
            final int expectedBoards = 6;
            final boolean specialWindow = "win_parkentrance_n1".equals(window.id());
            check(lines, counts, "window." + window.id() + ".boards",
                    window.blocks().size() == expectedBoards, "boards=" + window.blocks().size());
            final java.util.List<BlockPos> sill = window.sill();
            final boolean sillOk = specialWindow
                    ? sill.size() == 3
                        && !sill.contains(window.trigger())
                        && java.util.Collections.disjoint(sill, window.blocks())
                        && new java.util.HashSet<>(sill).size() == sill.size()
                    : sill.isEmpty();
            check(lines, counts, "window." + window.id() + ".sill_present", sillOk,
                    "sill=" + sill.size() + " boards=" + window.blocks().size()
                            + (sill.isEmpty() ? " (missing)" : ""));
        }

        final Block spawnBlock = world.getBlockAt(floor(map.spawn().x()), floor(map.spawn().y()), floor(map.spawn().z()));
        check(lines, counts, "spawn.feet_air", spawnBlock.getType().isAir(), "block=" + spawnBlock.getType());
        final Block spawnHead = world.getBlockAt(floor(map.spawn().x()), floor(map.spawn().y()) + 1, floor(map.spawn().z()));
        check(lines, counts, "spawn.head_air", spawnHead.getType().isAir(), "block=" + spawnHead.getType());
        final Block spawnBelow = world.getBlockAt(floor(map.spawn().x()), floor(map.spawn().y()) - 1, floor(map.spawn().z()));
        check(lines, counts, "spawn.floor_solid", !spawnBelow.getType().isAir(), "block=" + spawnBelow.getType());

        for (int i = 0; i < map.spawnPoints().size(); i++) {
            final SpawnPointDefinition point = map.spawnPoints().get(i);
            final int bx = floor(point.x());
            final int by = floor(point.y());
            final int bz = floor(point.z());
            final Block feet = world.getBlockAt(bx, by, bz);
            final Block head = world.getBlockAt(bx, by + 1, bz);
            final Block below = world.getBlockAt(bx, by - 1, bz);
            check(lines, counts, "spawnpoint." + i + ".feet_air", feet.getType().isAir(),
                    point.x() + "," + point.y() + "," + point.z() + " block=" + feet.getType());
            check(lines, counts, "spawnpoint." + i + ".head_air", head.getType().isAir(), "block=" + head.getType());
            check(lines, counts, "spawnpoint." + i + ".floor_solid", !below.getType().isAir(),
                    "block=" + below.getType());
        }

        // Item PDC / material / display round-trip.
        boolean noVanillaCooldownOk = true;
        final StringBuilder noVanillaCooldownProblems = new StringBuilder();
        for (final WeaponType type : WeaponType.values()) {
            final ItemStack item = weapons.create(type);
            final Material expectedMaterial = WeaponItemFactory.materialFor(type);
            final boolean material = item.getType() == expectedMaterial;
            check(lines, counts, "item." + type.getId() + ".material", material, "material=" + item.getType());
            check(lines, counts, "item." + type.getId() + ".pdc_roundtrip",
                    weapons.weaponOf(item) == type, "weaponOf=" + weapons.weaponOf(item));
            final ItemMeta meta = item.getItemMeta();
            check(lines, counts, "item." + type.getId() + ".meta",
                    meta != null && meta.hasDisplayName() && meta.hasLore()
                            && !meta.isUnbreakable() && meta instanceof Damageable,
                    meta == null ? "meta=null" : "display=" + meta.hasDisplayName()
                            + " lore=" + meta.hasLore() + " unbreakable=" + meta.isUnbreakable()
                            + " damageable=" + (meta instanceof Damageable));
            // 2026-12-19 feedback: upgraded (Ultimate Machine output) weapons
            // glint; base forms do not. The override carries no enchantment
            // data and must not leak onto unupgraded forms.
            // getEnchantmentGlintOverride() throws when the override is absent;
            // the has...() guard is required.
            final Boolean glint = meta != null && meta.hasEnchantmentGlintOverride()
                    ? meta.getEnchantmentGlintOverride() : null;
            final boolean glintOk = type.getUpgradeLevel() > 0
                    ? Boolean.TRUE.equals(glint) : glint == null;
            check(lines, counts, "item." + type.getId() + ".upgrade_glint", glintOk,
                    "upgradeLevel=" + type.getUpgradeLevel() + " glintOverride=" + glint);
            // 2026-12-19 feedback ("看武器描述 把描述都补上"): every weapon
            // tooltip starts with its in-game flavor description.
            final java.util.List<Component> itemLore = meta == null ? null : meta.lore();
            final String firstDescription =
                    io.github.zombiesaa.weapon.WeaponDescriptions.forType(type).get(0);
            final boolean descriptionOk = itemLore != null && itemLore.size() >= 8
                    && itemLore.get(0).equals(ItemLore.plain(Component.text(firstDescription, NamedTextColor.WHITE)));
            check(lines, counts, "item." + type.getId() + ".description", descriptionOk,
                    itemLore == null ? "lore=null" : "first=" + itemLore.get(0)
                            + " lines=" + itemLore.size());
            // 2026-12-20 feedback ("把lore的斜体属性都删了 换成正常的"):
            // every lore line must explicitly opt out of the vanilla italic
            // tooltip default (the display name stays untouched).
            final boolean loreUpright = itemLore != null && !itemLore.isEmpty()
                    && itemLore.stream().allMatch(line -> line.decoration(
                            net.kyori.adventure.text.format.TextDecoration.ITALIC)
                            == net.kyori.adventure.text.format.TextDecoration.State.FALSE);
            check(lines, counts, "item." + type.getId() + ".lore_upright", loreUpright,
                    itemLore == null ? "lore=null" : "lines=" + itemLore.size()
                            + " firstItalic=" + itemLore.get(0).decoration(
                                    net.kyori.adventure.text.format.TextDecoration.ITALIC));
            // 2026-12-19 feedback ("枪上的数值不是要有吗"): the 26.2-style stat
            // block and the control hints must be present in every tooltip.
            final java.util.List<String> stats =
                    io.github.zombiesaa.weapon.WeaponDescriptions.statLines(type);
            final java.util.List<String> controls =
                    io.github.zombiesaa.weapon.WeaponDescriptions.controlLines(type);
            final boolean statsOk = itemLore != null
                    && itemLore.contains(ItemLore.plain(Component.text(stats.get(0), NamedTextColor.GRAY)))
                    && itemLore.contains(ItemLore.plain(Component.text(controls.get(0), NamedTextColor.YELLOW)));
            check(lines, counts, "item." + type.getId() + ".stats_and_controls", statsOk,
                    itemLore == null ? "lore=null"
                            : "damageLine=" + Component.text(stats.get(0), NamedTextColor.GRAY)
                            + " control=" + controls.get(0));
            // M3: item stack count carries the magazine ammo; durability bar is
            // reserved for reload progress (must be writable, hence not Unbreakable).
            final ItemStack countItem = weapons.create(type);
            final int expectedCount = type.isInfiniteAmmo() ? 1 : Math.min(64, type.getMagazineSize());
            countItem.setAmount(expectedCount);
            check(lines, counts, "item." + type.getId() + ".ammo_count",
                    countItem.getAmount() == expectedCount,
                    "amount=" + countItem.getAmount() + " expected=" + expectedCount);
            // M3 hold-to-fire: firearms carry the silent consumable state so
            // the client keeps using the item while right-click is held;
            // melee items must not.
            final Consumable consumable = item.hasData(DataComponentTypes.CONSUMABLE)
                    ? item.getData(DataComponentTypes.CONSUMABLE) : null;
            final UseEffects useEffects = item.hasData(DataComponentTypes.USE_EFFECTS)
                    ? item.getData(DataComponentTypes.USE_EFFECTS) : null;
            final boolean holdUse = type.isFirearm()
                    ? consumable != null
                            && consumable.animation() == ItemUseAnimation.NONE
                            && consumable.consumeSeconds() >= WeaponItemFactory.HOLD_USE_SECONDS
                            && !consumable.hasConsumeParticles()
                            && useEffects != null
                            && useEffects.speedMultiplier() >= 1.0f
                            && useEffects.canSprint()
                    : consumable == null;
            check(lines, counts, "item." + type.getId() + ".hold_use", holdUse,
                    "firearm=" + type.isFirearm()
                            + " consumable=" + (consumable != null)
                            + " animation=" + (consumable == null ? "none" : consumable.animation())
                            + " seconds=" + (consumable == null ? 0 : consumable.consumeSeconds())
                            + " speed=" + (useEffects == null ? "n/a" : useEffects.speedMultiplier())
                            + " sprint=" + (useEffects != null && useEffects.canSprint()));
            final ItemStack barItem = weapons.create(type);
            final int maxDurability = expectedMaterial.getMaxDurability();
            final int barDamage = Math.max(1, maxDurability - 1);
            boolean barOk = false;
            if (barItem.getItemMeta() instanceof Damageable damageable && maxDurability > 1) {
                damageable.setDamage(barDamage);
                barItem.setItemMeta(damageable);
                final ItemMeta barMeta = barItem.getItemMeta();
                barOk = barMeta instanceof Damageable after && after.getDamage() == barDamage;
            }
            check(lines, counts, "item." + type.getId() + ".durability_bar",
                    barOk, "maxDurability=" + maxDurability + " damage=" + barDamage);
            final ItemMeta barMetaForGlint = barItem.getItemMeta();
            final Boolean barGlint = barMetaForGlint != null && barMetaForGlint.hasEnchantmentGlintOverride()
                    ? barMetaForGlint.getEnchantmentGlintOverride() : null;
            check(lines, counts, "item." + type.getId() + ".upgrade_glint_after_meta_roundtrip",
                    type.getUpgradeLevel() > 0 ? Boolean.TRUE.equals(barGlint) : barGlint == null,
                    "upgradeLevel=" + type.getUpgradeLevel() + " glintOverride=" + barGlint);
            // The ammo/damage sync clones and rewrites ItemMeta every time a
            // shot or reload tick changes the stack; the hold-use data must
            // survive that round-trip.
            final boolean holdAfterMeta = type.isFirearm()
                    ? barItem.hasData(DataComponentTypes.CONSUMABLE)
                            && barItem.hasData(DataComponentTypes.USE_EFFECTS)
                            && barItem.getData(DataComponentTypes.CONSUMABLE).animation() == ItemUseAnimation.NONE
                    : !barItem.hasData(DataComponentTypes.CONSUMABLE);
            check(lines, counts, "item." + type.getId() + ".hold_use_after_meta_roundtrip",
                    holdAfterMeta, "firearm=" + type.isFirearm()
                            + " consumable=" + barItem.hasData(DataComponentTypes.CONSUMABLE)
                            + " use_effects=" + barItem.hasData(DataComponentTypes.USE_EFFECTS));
            // 2026-12-22 rewrite: NO weapon may carry minecraft:use_cooldown.
            // That vanilla component gates useItem/useItemOn while cooling;
            // the plugin fires from PlayerInteractEvent before gameMode.useItem,
            // so it killed held-right-click auto fire and all right-click
            // machine/door interactions. The cooldown is HUD-driven instead.
            if (barItem.hasData(DataComponentTypes.USE_COOLDOWN)) {
                noVanillaCooldownOk = false;
                noVanillaCooldownProblems.append(type.getId()).append(' ');
            }
        }
        check(lines, counts, "item.no_vanilla_use_cooldown", noVanillaCooldownOk,
                noVanillaCooldownProblems.length() == 0
                        ? "all weapons avoid minecraft:use_cooldown (hold-fire/right-click unblocked)"
                        : "problems=" + noVanillaCooldownProblems);
        // 2026-12-21 19:4x user: "给剑加一个可以格挡的数据组件，抵挡50%伤害
        // (盾牌的components)". Knife (iron sword) carries the shield-style
        // BLOCKS_ATTACKS component; blocked = clamp(base + factor*damage, 0, damage)
        // with base 0 / factor 0.5 / horizontal angle 90 => 50% damage reduction.
        final ItemStack swordItem = weapons.create(WeaponType.KNIFE);
        final io.papermc.paper.datacomponent.item.BlocksAttacks swordBlock =
                swordItem.hasData(DataComponentTypes.BLOCKS_ATTACKS)
                        ? swordItem.getData(DataComponentTypes.BLOCKS_ATTACKS) : null;
        boolean swordBlockOk = swordBlock != null && swordBlock.damageReductions().size() == 1;
        float swordBase = Float.NaN;
        float swordFactor = Float.NaN;
        float swordAngle = Float.NaN;
        if (swordBlockOk) {
            final io.papermc.paper.datacomponent.item.blocksattacks.DamageReduction reduction =
                    swordBlock.damageReductions().get(0);
            swordBase = reduction.base();
            swordFactor = reduction.factor();
            swordAngle = reduction.horizontalBlockingAngle();
            swordBlockOk = Math.abs(swordBase) < 1.0e-6f && Math.abs(swordFactor - 0.5f) < 1.0e-6f
                    && Math.abs(swordAngle - 90.0f) < 1.0e-6f
                    && Math.abs(swordBlock.disableCooldownScale() - 0.3f) < 1.0e-6f;
        }
        check(lines, counts, "item.knife.sword_block", swordBlockOk,
                "blocks_attacks=" + (swordBlock != null)
                        + " reductions=" + (swordBlock == null ? 0 : swordBlock.damageReductions().size())
                        + " base=" + swordBase + " factor=" + swordFactor + " angle=" + swordAngle
                        + " disableScale=" + (swordBlock == null ? Float.NaN
                                : swordBlock.disableCooldownScale())
                        + " (blocked=clamp(base+factor*damage,0,damage) => 50%; axe disable 1.5 s)");
        final boolean swordOnly = !weapons.create(WeaponType.PISTOL).hasData(DataComponentTypes.BLOCKS_ATTACKS)
                && !weapons.create(WeaponType.PUNCHER).hasData(DataComponentTypes.BLOCKS_ATTACKS);
        check(lines, counts, "item.sword_block.only_knife", swordOnly,
                "pistol/puncher have BLOCKS_ATTACKS=false");
        // Preparation-phase Guide + role tags must construct on the real Paper
        // item stack implementation (not just compile in the pure test suite).
        final ItemStack guideBook = io.github.zombiesaa.hud.HotbarPlaceholders.guide("zh");
        final boolean guideMetaOk = guideBook.getType() == Material.WRITTEN_BOOK
                && guideBook.getItemMeta() instanceof org.bukkit.inventory.meta.BookMeta bookMeta
                && bookMeta.pages().size() == 2
                && bookMeta.title() != null
                && io.github.zombiesaa.hud.HotbarPlaceholders.tagOf(guideBook)
                        == io.github.zombiesaa.hud.HotbarPlaceholders.Tag.GUIDE;
        check(lines, counts, "item.pregame.guide_book", guideMetaOk,
                "type=" + guideBook.getType() + " tag="
                        + io.github.zombiesaa.hud.HotbarPlaceholders.tagOf(guideBook));
        // Sound API bridge: the silent equip sound must survive the real
        // ItemMeta/DataComponent round-trip on both API families. 26.1.x–26.3
        // use Sound.INTENTIONALLY_EMPTY with Adventure-Key data-component
        // fields; 26.4+ use an inlined Sound.create(Key, 0.0f) Sound object.
        final ItemStack silentEquip = new ItemStack(Material.LEATHER_HELMET);
        final ItemMeta silentEquipMeta = silentEquip.getItemMeta();
        boolean silentEquipOk = false;
        String silentEquipDetail = "meta=null";
        if (silentEquipMeta != null) {
            // hasEquippable() is only true for an explicitly set component;
            // getEquippable() on fresh armour returns the default helmet
            // component, which becomes explicit via setEquippable below.
            final org.bukkit.inventory.meta.components.EquippableComponent equippable =
                    silentEquipMeta.getEquippable();
            SoundCompat.muteEquipSound(equippable);
            silentEquipMeta.setEquippable(equippable);
            silentEquip.setItemMeta(silentEquipMeta);
            final ItemMeta readBack = silentEquip.getItemMeta();
            final org.bukkit.Sound readSound = readBack == null || !readBack.hasEquippable()
                    ? null : readBack.getEquippable().getEquipSound();
            silentEquipOk = readSound != null
                    && readSound.key().equals(SoundCompat.silentSound().key());
            silentEquipDetail = "sound=" + (readSound == null ? "null" : readSound.key().asString())
                    + " expected=" + SoundCompat.silentSound().key().asString()
                    + " keyFields=" + SoundCompat.usesKeySoundFields();
        }
        check(lines, counts, "compat.equip_sound_mute", silentEquipOk, silentEquipDetail);
        final ItemStack returnBed = io.github.zombiesaa.hud.HotbarPlaceholders.lobbyBed("zh");
        check(lines, counts, "item.pregame.return_bed",
                returnBed.getType() == Material.RED_BED
                        && io.github.zombiesaa.hud.HotbarPlaceholders.tagOf(returnBed)
                                == io.github.zombiesaa.hud.HotbarPlaceholders.Tag.BED,
                "type=" + returnBed.getType() + " tag="
                        + io.github.zombiesaa.hud.HotbarPlaceholders.tagOf(returnBed));
        final ItemStack gunPlaceholder = io.github.zombiesaa.hud.HotbarPlaceholders.gunSlot(2, "zh");
        final ItemStack skillPlaceholder = io.github.zombiesaa.hud.HotbarPlaceholders.skillSlot("zh");
        final ItemStack perkPlaceholder = io.github.zombiesaa.hud.HotbarPlaceholders.perkSlot(1, "zh");
        check(lines, counts, "item.hotbar.role_tags",
                io.github.zombiesaa.hud.HotbarPlaceholders.tagOf(gunPlaceholder)
                        == io.github.zombiesaa.hud.HotbarPlaceholders.Tag.GUN
                        && io.github.zombiesaa.hud.HotbarPlaceholders.tagOf(skillPlaceholder)
                                == io.github.zombiesaa.hud.HotbarPlaceholders.Tag.SKILL
                        && io.github.zombiesaa.hud.HotbarPlaceholders.tagOf(perkPlaceholder)
                                == io.github.zombiesaa.hud.HotbarPlaceholders.Tag.PERK,
                "gun/skill/perk placeholder role tags present");
        // Explicit family→material lock so a future refactor cannot silently
        // revert the user's visual corrections (especially Gold Digger, which
        // was a golden hoe placeholder until 2026-12-18 23:41).
        boolean explicitMaterials = true;
        final StringBuilder materialMismatch = new StringBuilder();
        for (final WeaponType type : WeaponType.values()) {
            final Material want = switch (type.getFamily()) {
                case GOLD_DIGGER -> Material.GOLDEN_PICKAXE;
                case RAINBOW_RIFLE -> Material.GOLDEN_SHOVEL;
                case DOUBLE_BARREL_SHOTGUN -> Material.FLINT_AND_STEEL;
                case FLAMETHROWER -> Material.GOLDEN_HOE;
                case ZAPPER -> Material.DIAMOND_PICKAXE;
                case PUNCHER -> Material.DIAMOND_AXE;
                case KNIFE -> Material.IRON_SWORD;
                case PISTOL -> Material.WOODEN_HOE;
                case RIFLE -> Material.STONE_HOE;
                case SHOTGUN -> Material.IRON_HOE;
                // P7 R7-02 map-only Standard30 Sniper stand-in ([remake] crossbow).
                case SNIPER -> Material.CROSSBOW;
                // Map-only Rocket Launcher uses its A-level stone shovel.
                case ROCKET_LAUNCHER -> Material.STONE_SHOVEL;
                case ELDER_GUN -> Material.SHEARS;
                case ZOMBIE_SOAKER -> Material.DIAMOND_HOE;
                case BLOW_DART -> Material.STONE_SHOVEL;
                case NAIL_GUN -> Material.IRON_SHOVEL;
                case RAIL_GUN -> Material.DIAMOND_SHOVEL;
                case BLACK_HOLE_GUN -> Material.NETHERITE_SHOVEL;
                case BOWLER -> Material.WOODEN_SHOVEL;
            };
            if (WeaponItemFactory.materialFor(type) != want) {
                explicitMaterials = false;
                if (materialMismatch.length() > 0) {
                    materialMismatch.append(',');
                }
                materialMismatch.append(type.getId()).append('=').append(WeaponItemFactory.materialFor(type))
                        .append(" expected=").append(want);
            }
        }
        check(lines, counts, "m3.material.family_expected", explicitMaterials,
                explicitMaterials ? "all 27 forms match user-corrected family materials"
                        : "mismatches=" + materialMismatch);

        // M3 reload completion animation: damage must shrink monotonically as
        // progress goes 0 -> 1, so the durability bar fills toward full.
        final ItemStack reloadProbe = weapons.create(WeaponType.PISTOL);
        final int reloadMax = reloadProbe.getType().getMaxDurability();
        final int d0 = WeaponCombat.reloadBarDamage(reloadProbe, 0.0);
        final int d25 = WeaponCombat.reloadBarDamage(reloadProbe, 0.25);
        final int d50 = WeaponCombat.reloadBarDamage(reloadProbe, 0.50);
        final int d75 = WeaponCombat.reloadBarDamage(reloadProbe, 0.75);
        final int d100 = WeaponCombat.reloadBarDamage(reloadProbe, 1.0);
        check(lines, counts, "m3.reload_bar.fill_progress",
                reloadMax > 1 && d0 == reloadMax - 1 && d0 > d25 && d25 > d50
                        && d50 > d75 && d75 > d100 && d100 >= 1,
                "max=" + reloadMax + " damage@0/25/50/75/100=" + d0 + "/" + d25
                        + "/" + d50 + "/" + d75 + "/" + d100);

        // Block snapshot -> AIR -> exact BlockData restore (one window board and one door block).
        final List<BlockPos> blockTargets = new ArrayList<>();
        if (!map.windows().isEmpty()) {
            blockTargets.add(map.windows().get(0).blocks().get(0));
        }
        if (!map.doors().isEmpty()) {
            blockTargets.add(map.doors().get(0).blocks().get(0));
        }
        for (int i = 0; i < blockTargets.size(); i++) {
            final BlockPos pos = blockTargets.get(i);
            final Block block = world.getBlockAt(pos.x(), pos.y(), pos.z());
            final BlockData before = block.getBlockData().clone();
            final boolean wasAir = block.getType().isAir();
            try {
                block.setBlockData(Material.AIR.createBlockData(), false);
                final boolean cleared = block.getType().isAir();
                block.setBlockData(before.clone(), false);
                final boolean restored = block.getBlockData().equals(before);
                check(lines, counts, "block." + i + ".snapshot_restore",
                        !wasAir && cleared && restored,
                        pos + " before=" + before.getMaterial() + " cleared=" + cleared + " restored=" + restored);
            } catch (final RuntimeException ex) {
                block.setBlockData(before.clone(), false);
                check(lines, counts, "block." + i + ".snapshot_restore", false, ex.toString());
            }
        }

        // Zombie skin table (docs/AA僵尸实体与头颅方案表.md): 12 head textures and per-kind appearance.
        try {
            final ZombieAppearance alienSkin = ZombieAppearance.of(ZombieKind.ALIEN);
            check(lines, counts, "skin.alien.head",
                    alienSkin != null && alienSkin.head() == ZombieHead.GREEN_ALIEN_PLUSHIE
                            && alienSkin.entityType() == EntityType.ZOMBIE && !alienSkin.baby(),
                    "appearance=" + (alienSkin == null ? "null" : alienSkin.id()));
            final ZombieAppearance eyeSkin = ZombieAppearance.of(ZombieKind.EYE_HUNTER);
            check(lines, counts, "skin.eye_hunter.head",
                    eyeSkin != null && eyeSkin.head() == ZombieHead.EYE_OF_ENDER
                            && eyeSkin.entityType() == EntityType.SKELETON,
                    "appearance=" + (eyeSkin == null ? "null" : eyeSkin.id()));
            check(lines, counts, "skin.table.kinds", ZombieAppearance.all().size() >= 27,
                    "kinds=" + ZombieAppearance.all().size() + " heads=" + ZombieHead.values().length);
            boolean headsOk = true;
            for (final ZombieHead h : ZombieHead.values()) {
                final ItemStack headItem = h.createItem();
                final ItemMeta hm = headItem.getItemMeta();
                final boolean ok = headItem.getType() == Material.PLAYER_HEAD && hm instanceof SkullMeta sm
                        && sm.getPlayerProfile() != null && sm.getPlayerProfile().getProperties().stream()
                        .anyMatch(pr -> "textures".equals(pr.getName()) && h.textureValue().equals(pr.getValue()));
                if (!ok) {
                    headsOk = false;
                }
            }
            check(lines, counts, "skin.heads.textures", headsOk, "heads=" + ZombieHead.values().length);
        } catch (final RuntimeException ex) {
            check(lines, counts, "skin.heads.textures", false, ex.toString());
        }

        // M5: every ZombieKind spawned by rounds 1–30 must resolve to a skin
        // entry and to a Paper-spawnable entity type.
        boolean allSkins = true;
        final Set<EntityType> kindEntityTypes = EnumSet.noneOf(EntityType.class);
        final StringBuilder missingSkins = new StringBuilder();
        for (final ZombieKind kind : ZombieKind.values()) {
            final ZombieAppearance skin = ZombieAppearance.of(kind);
            if (skin == null) {
                allSkins = false;
                missingSkins.append(kind.id()).append(' ');
            } else {
                kindEntityTypes.add(skin.entityType());
            }
        }
        check(lines, counts, "kinds.appearance.all", allSkins,
                "kinds=" + ZombieKind.values().length + " appearances=" + ZombieAppearance.all().size()
                        + (missingSkins.length() == 0 ? "" : " missing=" + missingSkins));
        boolean allSpawnable = true;
        final StringBuilder notSpawnable = new StringBuilder();
        for (final EntityType type : kindEntityTypes) {
            if (!type.isSpawnable()) {
                allSpawnable = false;
                notSpawnable.append(type.name()).append(' ');
            }
        }
        check(lines, counts, "kinds.entity_types.spawnable", allSpawnable,
                "types=" + kindEntityTypes.size()
                        + (notSpawnable.length() == 0 ? "" : " not_spawnable=" + notSpawnable));

        // M5 cube rules — task-40 authority (Mega 7-stage chain) + task-37
        // authority (ordinary blob growth):
        //   Mega Blob / Mega Magma are the 7-stage kings (NBT Size 23 → 15 → 11
        //   → 7 → 3 → 1 → 0) with HP 900 / 324 / 144 / 64 / 16 / 4 / 1 (first 3
        //   plugin-specified, last 4 (Size+1)^2); each non-terminal death rolls
        //   2–4 children and Size 0 is terminal. Mega Magma defense is
        //   90 / 48 / 36 / 24 / 12 / 6 / 3 (stage-1 extra 90, else (Size+1)*3;
        //   the old 54 is retired).
        //   Ordinary blob / magma_blob are NOT part of the split chain: task-37
        //   has them spawn at NBT Size 0 and grow to Slime cap Size 8 / Magma
        //   cap Size 9 in ~25 s, HP Slime 25→150 / Magma 50→250. ZombieKind's
        //   maxHealth() defaults are those full-size anchors 150/250 (the old
        //   140/206 capture values are retired); the appearance slimeSize 9 is
        //   only the skin template, spawnWaveZombieAt overrides it to 0.
        final ZombieAppearance blobSkin = ZombieAppearance.byId("blob");
        final ZombieAppearance magmaSkin = ZombieAppearance.byId("magma_blob");
        final ZombieAppearance megaSkin = ZombieAppearance.byId("mega_blob");
        final ZombieAppearance megaMagmaSkin = ZombieAppearance.byId("mega_magma");
        final boolean cubeSkins = blobSkin != null && magmaSkin != null && megaSkin != null
                && megaMagmaSkin != null
                && blobSkin.entityType() == EntityType.SLIME && blobSkin.slimeSize() == 9
                && magmaSkin.entityType() == EntityType.MAGMA_CUBE && magmaSkin.slimeSize() == 9
                && megaSkin.entityType() == EntityType.SLIME && megaSkin.slimeSize() == 23
                && megaMagmaSkin.entityType() == EntityType.MAGMA_CUBE && megaMagmaSkin.slimeSize() == 23;
        final boolean splitRules = CubeSplitRules.KING_SIZE == 23
                && CubeSplitRules.TERMINAL_SIZE == 0
                && CubeSplitRules.SPLIT_CHAIN_SIZES.length == 7
                && CubeSplitRules.SPLIT_CHAIN_HEALTH.length == 7
                && CubeSplitRules.nextSplitSize(23) == 15
                && CubeSplitRules.nextSplitSize(15) == 11
                && CubeSplitRules.nextSplitSize(11) == 7
                && CubeSplitRules.nextSplitSize(7) == 3
                && CubeSplitRules.nextSplitSize(3) == 1
                && CubeSplitRules.nextSplitSize(1) == 0
                && CubeSplitRules.nextSplitSize(0) == -1
                && CubeSplitRules.nbtSize(1) == 0
                && CubeSplitRules.nbtSize(24) == 23
                && CubeSplitRules.apiSize(0) == 1
                && CubeSplitRules.apiSize(23) == 24
                && CubeSplitRules.nbtSize(CubeSplitRules.apiSize(0)) == 0
                && CubeSplitRules.nextSplitSize(CubeSplitRules.nbtSize(CubeSplitRules.apiSize(0))) == -1
                && !CubeSplitRules.splits(CubeSplitRules.nbtSize(CubeSplitRules.apiSize(0)))
                && CubeSplitRules.nextSplitSize(24) == -1
                && CubeSplitRules.nextSplitSize(4) == -1
                && CubeSplitRules.splits(1) && !CubeSplitRules.splits(0)
                && CubeSplitRules.chainStageIndex(23) == 0 && CubeSplitRules.chainStageIndex(0) == 6
                && CubeSplitRules.chainStageIndex(4) == -1
                && CubeSplitRules.splitHealth(23) == 900.0 && CubeSplitRules.splitHealth(15) == 324.0
                && CubeSplitRules.splitHealth(11) == 144.0 && CubeSplitRules.splitHealth(7) == 64.0
                && CubeSplitRules.splitHealth(3) == 16.0
                && CubeSplitRules.splitHealth(1) == 4.0 && CubeSplitRules.splitHealth(0) == 1.0
                && CubeSplitRules.MIN_CHILDREN == 2 && CubeSplitRules.MAX_CHILDREN == 4
                && CubeSplitRules.CHILD_ROLL_BOUND == 3
                && CubeSplitRules.childCount(0) == 2 && CubeSplitRules.childCount(1) == 3
                && CubeSplitRules.childCount(2) == 4
                && CubeSplitRules.splitsOnDeath(ZombieKind.MEGA_BLOB)
                && CubeSplitRules.splitsOnDeath(ZombieKind.MEGA_MAGMA)
                && !CubeSplitRules.splitsOnDeath(ZombieKind.BLOB)
                && !CubeSplitRules.splitsOnDeath(ZombieKind.MAGMA_BLOB)
                && CubeSplitRules.splitChildKind(ZombieKind.MEGA_BLOB) == ZombieKind.BLOB
                && CubeSplitRules.splitChildKind(ZombieKind.MEGA_MAGMA) == ZombieKind.MAGMA_BLOB
                && CubeSplitRules.splitChildKind(ZombieKind.BLOB) == null;
        // Mega Magma defense table 90 / 48 / 36 / 24 / 12 / 6 / 3 (old 54 retired).
        final boolean megaMagmaArmorRules = CubeSplitRules.MEGA_MAGMA_KING_ARMOR == 90.0
                && CubeSplitRules.SPLIT_CHAIN_MEGA_MAGMA_ARMOR.length == 7
                && CubeSplitRules.megaMagmaArmor(23) == 90.0
                && CubeSplitRules.megaMagmaArmor(15) == 48.0
                && CubeSplitRules.megaMagmaArmor(11) == 36.0
                && CubeSplitRules.megaMagmaArmor(7) == 24.0
                && CubeSplitRules.megaMagmaArmor(3) == 12.0
                && CubeSplitRules.megaMagmaArmor(1) == 6.0
                && CubeSplitRules.megaMagmaArmor(0) == 3.0
                && CubeSplitRules.megaMagmaArmor(30) == 90.0
                && CubeSplitRules.megaMagmaArmor(18) == 57.0
                && CubeSplitRules.megaMagmaArmor(-5) == 3.0
                && DamageReductionRules.megaMagmaArmor(15) == 48.0;
        final boolean growthRules = CubeSplitRules.FULL_SIZE == 9
                && CubeSplitRules.INITIAL_GROWTH_SIZE == 0
                && CubeSplitRules.BLOB_FULL_SIZE == 8
                && CubeSplitRules.MAGMA_BLOB_FULL_SIZE == 9
                && CubeSplitRules.BLOB_GROWTH_SIZES.length == 9
                && CubeSplitRules.MAGMA_BLOB_GROWTH_SIZES.length == 10
                && CubeSplitRules.GROWTH_SIZES.length == 10
                && CubeSplitRules.nextGrowthSize(ZombieKind.BLOB, 0) == 1
                && CubeSplitRules.nextGrowthSize(ZombieKind.BLOB, 7) == 8
                && CubeSplitRules.nextGrowthSize(ZombieKind.BLOB, 8) == -1
                && CubeSplitRules.nextGrowthSize(ZombieKind.MAGMA_BLOB, 0) == 1
                && CubeSplitRules.nextGrowthSize(ZombieKind.MAGMA_BLOB, 8) == 9
                && CubeSplitRules.nextGrowthSize(ZombieKind.MAGMA_BLOB, 9) == -1
                && CubeSplitRules.nextGrowthSize(ZombieKind.MEGA_BLOB, 0) == -1
                && CubeSplitRules.growthHealth(ZombieKind.BLOB, 0) == 25.0
                && CubeSplitRules.growthHealth(ZombieKind.BLOB, 8) == 150.0
                && CubeSplitRules.growthHealth(ZombieKind.MAGMA_BLOB, 0) == 50.0
                && CubeSplitRules.growthHealth(ZombieKind.MAGMA_BLOB, 9) == 250.0
                && CubeSplitRules.growthDefensePoints(ZombieKind.BLOB, 8) == 0.0
                && CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 0) == 3.0
                && CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 9) == 30.0
                && ZombieKind.BLOB.maxHealth() == 150.0
                && ZombieKind.MAGMA_BLOB.maxHealth() == 250.0
                && ZombieKind.MEGA_BLOB.maxHealth() == 900.0
                && ZombieKind.MEGA_MAGMA.maxHealth() == 900.0
                && ZombieKind.BLOB.movementSpeed() == 0.30
                && ZombieKind.MAGMA_BLOB.movementSpeed() == 0.30;
        check(lines, counts, "cube.split.rules",
                cubeSkins && splitRules && megaMagmaArmorRules && growthRules,
                "mega=SLIME/23 HP900 mega_magma=MAGMA_CUBE/23 HP900 chain 23>15>11>7>3>1>0 "
                        + "chainHP 900/324/144/64/16/4/1 armor 90/48/36/24/12/6/3 children 2-4 "
                        + "size0 terminal (API size 1 -> NBT 0); blob full Size8 HP25->150, "
                        + "magma full Size9 HP50->250 speed=0.30");

        // Mega Magma armor table → flat 1.8 reduction (task-40): 90/48/36/24
        // are capped at 80% (6 dmg -> 1.2), 12 -> 48% (3.12), 6 -> 24% (4.56),
        // 3 -> 12% (5.28); the ×1.5 critical share ignores the layer (9 -> 9).
        final boolean megaStageArmorDamageOk =
                Math.abs(DamageReductionRules.applyArmor(90.0, 6.0, 0.0) - 1.2) < 1e-9
                && Math.abs(DamageReductionRules.applyArmor(48.0, 6.0, 0.0) - 1.2) < 1e-9
                && Math.abs(DamageReductionRules.applyArmor(36.0, 6.0, 0.0) - 1.2) < 1e-9
                && Math.abs(DamageReductionRules.applyArmor(24.0, 6.0, 0.0) - 1.2) < 1e-9
                && Math.abs(DamageReductionRules.applyArmor(12.0, 6.0, 0.0) - 3.12) < 1e-9
                && Math.abs(DamageReductionRules.applyArmor(6.0, 6.0, 0.0) - 4.56) < 1e-9
                && Math.abs(DamageReductionRules.applyArmor(3.0, 6.0, 0.0) - 5.28) < 1e-9
                && Math.abs(DamageReductionRules.applyArmorWithBypass(48.0, 9.0, 0.0, 9.0) - 9.0) < 1e-9
                && Math.abs(DamageReductionRules.applyArmorWithBypass(3.0, 9.0, 0.0, 9.0) - 9.0) < 1e-9;
        check(lines, counts, "mega.magma.armor_table", megaStageArmorDamageOk,
                "stages 90/48/36/24/12/6/3 -> 6 dmg 1.2/1.2/1.2/1.2/3.12/4.56/5.28; crit 9 ignores armor");

        // Real spawn probe for the two 12-block kings: size 23 + stage-1 HP 900;
        // Mega Magma also gets the 90 armour cap. Spawned high in open air and
        // removed again immediately.
        final Location megaProbeLoc = new Location(world, 0.5, 95.0, 12.5);
        final StringBuilder megaProblems = new StringBuilder();
        boolean megaOk = true;
        for (final ZombieKind megaKind : new ZombieKind[] {ZombieKind.MEGA_BLOB, ZombieKind.MEGA_MAGMA}) {
            LivingEntity megaProbe = null;
            try {
                world.getChunkAt(megaProbeLoc);
                final ZombieAppearance mSkin = ZombieAppearance.of(megaKind);
                final Entity created = VanillaMobVariants.spawnUnrandomized(
                        world, megaProbeLoc, mSkin.entityType());
                if (!(created instanceof LivingEntity living)) {
                    created.remove();
                    megaOk = false;
                    megaProblems.append(megaKind.id()).append(":not_living ");
                    continue;
                }
                megaProbe = living;
                mSkin.applyBody(living);
                final AttributeInstance hp = living.getAttribute(Attribute.MAX_HEALTH);
                if (hp != null) {
                    hp.setBaseValue(megaKind.maxHealth());
                }
                living.setHealth(megaKind.maxHealth());
                final AttributeInstance armor = living.getAttribute(Attribute.ARMOR);
                // G-07 (2026-12-20): the vanilla ARMOR attribute stays 0 for
                // Mega Magma (it would otherwise stack with the custom layer);
                // the documented 90 armor is applied once by
                // GameManager.applySessionArmorRules via DamageReductionRules
                // under the flat 1.8 rule (90 -> capped 80%). The probe asserts
                // ARMOR == 0 and the "mega.magma.reduction" check below asserts
                // the numbers.
                final double expectedMegaArmor = 0.0;
                if (megaKind == ZombieKind.MEGA_MAGMA && armor != null) {
                    armor.setBaseValue(expectedMegaArmor);
                }
                final int megaApiSize = CubeMobCompat.isCube(living)
                        ? CubeMobCompat.getApiSize(living) : -1;
                final boolean sizeOk = megaApiSize >= 0
                        && megaApiSize == CubeSplitRules.apiSize(23)
                        && CubeSplitRules.nbtSize(megaApiSize) == 23;
                final boolean hpOk = Math.abs(living.getHealth() - 900.0) < 0.01;
                final boolean armorOk = megaKind != ZombieKind.MEGA_MAGMA
                        || (armor != null && Math.abs(armor.getValue() - expectedMegaArmor) < 0.01);
                if (!(sizeOk && hpOk && armorOk)) {
                    megaOk = false;
                    megaProblems.append(megaKind.id())
                            .append("(apiSize=").append(megaApiSize)
                            .append(",nbtSize=").append(megaApiSize >= 0
                                    ? CubeSplitRules.nbtSize(megaApiSize) : -1)
                            .append(",hp=").append(living.getHealth())
                            .append(",armor=").append(armor == null ? "null" : armor.getValue()).append(") ");
                }
            } catch (final RuntimeException ex) {
                megaOk = false;
                megaProblems.append(megaKind.id()).append(':').append(ex.getMessage()).append(' ');
            } finally {
                if (megaProbe != null && megaProbe.isValid()) {
                    megaProbe.remove();
                }
            }
        }
        check(lines, counts, "mega.split.spawn", megaOk,
                "mega NBT size 23 (Paper API 24) / hp 900 / mega_magma vanilla ARMOR=0 + custom 90-armor reduction"
                        + (megaProblems.length() == 0 ? "" : " problems=" + megaProblems));

        // Real-entity proof of Paper 26.2's size convention (AbstractCubeMob
        // getSize() = internal 1..127 = NBT Size + 1): a terminal NBT Size-0
        // cube must read API size 1, convert back to NBT 0, and have no next
        // split stage. Also pin the NBT 23 king → API 24 mapping and the API
        // setSize(0) clamp. Both Slime and MagmaCube share the wrapper.
        final Location sizeProbeLoc = new Location(world, 0.5, 95.0, 12.5);
        final StringBuilder sizeProblems = new StringBuilder();
        boolean sizeMappingOk = true;
        for (final ZombieKind cubeKind : new ZombieKind[] {ZombieKind.BLOB, ZombieKind.MAGMA_BLOB}) {
            LivingEntity sizeProbe = null;
            try {
                world.getChunkAt(sizeProbeLoc);
                final Entity created = VanillaMobVariants.spawnUnrandomized(world, sizeProbeLoc,
                        ZombieAppearance.of(cubeKind).entityType());
                if (!(created instanceof LivingEntity living) || !CubeMobCompat.isCube(living)) {
                    created.remove();
                    sizeMappingOk = false;
                    sizeProblems.append(cubeKind.id()).append(":not_cube ");
                    continue;
                }
                sizeProbe = living;
                CubeMobCompat.setApiSize(living, CubeSplitRules.apiSize(0));
                final int terminalApiSize = CubeMobCompat.getApiSize(living);
                final int terminalNbtSize = CubeSplitRules.nbtSize(terminalApiSize);
                final boolean terminalOk = terminalApiSize == CubeSplitRules.MIN_API_SIZE
                        && terminalNbtSize == CubeSplitRules.TERMINAL_SIZE
                        && CubeSplitRules.nextSplitSize(terminalNbtSize) == -1
                        && !CubeSplitRules.splits(terminalNbtSize);
                CubeMobCompat.setApiSize(living, CubeSplitRules.apiSize(CubeSplitRules.KING_SIZE));
                final int kingApiSize = CubeMobCompat.getApiSize(living);
                final boolean kingOk = kingApiSize == 24
                        && CubeSplitRules.nbtSize(kingApiSize) == CubeSplitRules.KING_SIZE;
                CubeMobCompat.setApiSize(living, 0);
                final int clampedApiSize = CubeMobCompat.getApiSize(living);
                final boolean clampOk = clampedApiSize == CubeSplitRules.MIN_API_SIZE;
                if (!(terminalOk && kingOk && clampOk)) {
                    sizeMappingOk = false;
                    sizeProblems.append(cubeKind.id())
                            .append("(terminalApi=").append(terminalApiSize)
                            .append(",terminalNbt=").append(terminalNbtSize)
                            .append(",kingApi=").append(kingApiSize)
                            .append(",clampedApi=").append(clampedApiSize)
                            .append(",terminalOk=").append(terminalOk)
                            .append(",kingOk=").append(kingOk)
                            .append(",clampOk=").append(clampOk).append(") ");
                }
            } catch (final RuntimeException ex) {
                sizeMappingOk = false;
                sizeProblems.append(cubeKind.id()).append(':')
                        .append(ex.getClass().getSimpleName()).append(':').append(ex.getMessage()).append(' ');
            } finally {
                if (sizeProbe != null && sizeProbe.isValid()) {
                    sizeProbe.remove();
                }
            }
        }
        check(lines, counts, "cube.size_mapping.terminal", sizeMappingOk,
                "Paper API size 1 = NBT Size 0 terminal (no next split), API 24 = NBT 23 king, setSize(0) clamps to API 1"
                        + (sizeProblems.length() == 0 ? "" : " problems=" + sizeProblems));

        // 2026-12-22 user ("完全重写史莱姆和岩浆怪走路系统 应当类似僵尸 在xy移动
        // 不可跳跃 可上一格台阶") + follow-up ("史莱姆/岩浆怪移动上台阶时会瞬移
        // 而正确的应当为僵尸正常走路那样走上去"): real Slime + MagmaCube spawn
        // probes for the ground-walk installer. Verifies the NMS MoveControl
        // replacement (the base walking controller, not CubeMobMoveControl),
        // cleared cube goals, STEP_HEIGHT = zombie default 0.6 (NOT 1.0, which
        // made vanilla collide() snap a full block in one tick), the step-up
        // hop power equal to a zombie's JUMP_STRENGTH (0.42), and that
        // PathNavigation accepts a ground path.
        // Arena centre (0.5,72,12.5) is the Mega-king spawn: a verified 13×13
        // open floor, so the path assertion is not defeated by the narrow Park
        // Entrance spawn corridor.
        final Location groundProbeLoc = new Location(world, 0.5, 72.0, 12.5);
        // Reference zombie: read the live server's default step height / jump
        // strength so the cube rules are tied to the actual zombie attributes.
        double zombieStepHeight = -1.0;
        double zombieJumpStrength = -1.0;
        LivingEntity refZombie = null;
        try {
            world.getChunkAt(groundProbeLoc);
            final Entity created = VanillaMobVariants.spawnUnrandomized(world,
                    groundProbeLoc.clone().add(0.0, 0.0, 2.0), EntityType.ZOMBIE);
            if (created instanceof LivingEntity livingZombie) {
                refZombie = livingZombie;
                final AttributeInstance zs = livingZombie.getAttribute(Attribute.STEP_HEIGHT);
                final AttributeInstance zj = livingZombie.getAttribute(Attribute.JUMP_STRENGTH);
                zombieStepHeight = zs == null ? -1.0 : zs.getValue();
                zombieJumpStrength = zj == null ? -1.0 : zj.getValue();
            } else {
                created.remove();
            }
        } catch (final RuntimeException ex) {
            zombieStepHeight = -1.0;
        } finally {
            if (refZombie != null && refZombie.isValid()) {
                refZombie.remove();
            }
        }
        // JUMP_STRENGTH is stored as a float (0.42f -> 0.41999998688697815 as
        // a double), so compare the zombie reference with a float tolerance.
        final boolean zombieParity = Math.abs(CubeGroundRules.STEP_HEIGHT - zombieStepHeight) < 1e-6
                && Math.abs(CubeGroundRules.STEP_UP_JUMP_POWER - zombieJumpStrength) < 1e-6;
        final StringBuilder groundProblems = new StringBuilder();
        boolean groundOk = zombieParity;
        if (!zombieParity) {
            groundProblems.append("zombieParity(zombieStep=").append(zombieStepHeight)
                    .append(",zombieJump=").append(zombieJumpStrength).append(") ");
        }
        for (final ZombieKind cubeKind : new ZombieKind[] {ZombieKind.BLOB, ZombieKind.MAGMA_BLOB}) {
            LivingEntity probe = null;
            try {
                world.getChunkAt(groundProbeLoc);
                final Entity created = VanillaMobVariants.spawnUnrandomized(world, groundProbeLoc,
                        ZombieAppearance.of(cubeKind).entityType());
                if (!(created instanceof LivingEntity living) || !CubeMobCompat.isCube(living)
                        || !(living instanceof org.bukkit.entity.Mob mob)) {
                    created.remove();
                    groundOk = false;
                    groundProblems.append(cubeKind.id()).append(":not_cube_mob ");
                    continue;
                }
                probe = living;
                CubeMobCompat.setApiSize(living, CubeSplitRules.apiSize(0));
                final CubeGroundMovement.Result installed = CubeGroundMovement.install(living);
                final AttributeInstance step = living.getAttribute(Attribute.STEP_HEIGHT);
                final boolean stepOk = step != null
                        && Math.abs(step.getValue() - CubeGroundRules.STEP_HEIGHT) < 1e-9;
                final String control = nmsMoveControlName(living);
                final boolean controlOk = "net.minecraft.world.entity.ai.control.MoveControl".equals(control);
                final boolean goalsOk = nmsGoalCount(living) == 0;
                // A freshly spawned entity has not run its first movement tick
                // yet, so GroundPathNavigation.canUpdatePath() would reject the
                // path request. Mark the probe as standing on the floor; this
                // is exactly the state a spawn-created zombie reaches on tick 1.
                final boolean onGroundOk = forceNmsOnGround(living);
                final boolean pathOk = mob.getPathfinder().moveTo(
                        groundProbeLoc.clone().add(5.0, 0.0, 0.0), CubeGroundRules.PATH_SPEED_MODIFIER);
                if (!(installed.success() && stepOk && controlOk && goalsOk && onGroundOk && pathOk)) {
                    groundOk = false;
                    groundProblems.append(cubeKind.id())
                            .append("(installed=").append(installed.success())
                            .append(",detail=").append(installed.detail())
                            .append(",step=").append(step == null ? "null" : step.getValue())
                            .append(",control=").append(control)
                            .append(",goals=").append(goalsOk)
                            .append(",onGround=").append(onGroundOk)
                            .append(",path=").append(pathOk).append(") ");
                }
            } catch (final RuntimeException ex) {
                groundOk = false;
                groundProblems.append(cubeKind.id()).append(':')
                        .append(ex.getClass().getSimpleName()).append(':').append(ex.getMessage()).append(' ');
            } finally {
                if (probe != null && probe.isValid()) {
                    probe.remove();
                }
            }
        }
        check(lines, counts, "cube.ground.walk", groundOk,
                "Slime/MagmaCube: base MoveControl installed, goals cleared, stepHeight 0.6 == zombie "
                        + zombieStepHeight + ", stepUpJump 0.42 == zombie " + zombieJumpStrength
                        + ", path accepted"
                        + (groundProblems.length() == 0 ? "" : " problems=" + groundProblems));

        // 2026-12-20 16:0x: chat announcement when a Mega king really spawns —
        // per-client-language text + colour, only for MEGA_BLOB / MEGA_MAGMA
        // (never for the split children BLOB / MAGMA_BLOB or any other kind).
        final boolean megaSpawnChatOk =
                "The Mega Blob has spawned!".equals(
                        ZombieManager.megaSpawnMessage(ZombieKind.MEGA_BLOB, GameIntroText.EN))
                && "The Mega Magma has spawned!".equals(
                        ZombieManager.megaSpawnMessage(ZombieKind.MEGA_MAGMA, GameIntroText.EN))
                && "超级史莱姆已生成！".equals(
                        ZombieManager.megaSpawnMessage(ZombieKind.MEGA_BLOB, GameIntroText.ZH))
                && "超级岩浆怪已生成！".equals(
                        ZombieManager.megaSpawnMessage(ZombieKind.MEGA_MAGMA, GameIntroText.ZH))
                && NamedTextColor.GOLD.equals(ZombieManager.megaSpawnColor(ZombieKind.MEGA_BLOB))
                && NamedTextColor.RED.equals(ZombieManager.megaSpawnColor(ZombieKind.MEGA_MAGMA))
                && ZombieManager.megaSpawnMessage(ZombieKind.BLOB, GameIntroText.EN) == null
                && ZombieManager.megaSpawnMessage(ZombieKind.BLOB, GameIntroText.ZH) == null
                && ZombieManager.megaSpawnMessage(ZombieKind.MAGMA_BLOB, GameIntroText.EN) == null
                && ZombieManager.megaSpawnMessage(ZombieKind.MAGMA_BLOB, GameIntroText.ZH) == null
                && ZombieManager.megaSpawnMessage(ZombieKind.GIANT, GameIntroText.EN) == null
                && ZombieManager.megaSpawnMessage(null, GameIntroText.EN) == null
                && ZombieManager.megaSpawnColor(ZombieKind.BLOB) == null
                && ZombieManager.megaSpawnColor(null) == null;
        check(lines, counts, "mega.spawn.chat", megaSpawnChatOk,
                "MEGA_BLOB/MEGA_MAGMA only: EN 'The Mega Blob/Magma has spawned!' (gold/red), "
                        + "ZH '超级史莱姆/超级岩浆怪已生成！'; split children BLOB/MAGMA_BLOB = no line");

        // 2026-12-20 16:0x: the cube footprint check (cubeColumnClear ->
        // CubeSpawnSafety.isFlatDecoration) tolerates flat, non-suffocating floor
        // decorations of the original AA plaza (light_gray_carpet 0.0625 high)
        // inside the Mega kings' 13x13x13 centre footprint, while walls (1.0),
        // slabs (0.5), stairs and fences (1.5) still block a spawn/growth cell.
        final boolean flatDecorationOk =
                CubeSpawnSafety.FLAT_DECORATION_MAX_HEIGHT == 0.2
                && CubeSpawnSafety.isFlatDecoration(0.0625)   // carpet / pressure plate
                && CubeSpawnSafety.isFlatDecoration(0.125)    // button / snow layer 1
                && CubeSpawnSafety.isFlatDecoration(0.0)      // zero-height shape
                && !CubeSpawnSafety.isFlatDecoration(0.5)     // slab
                && !CubeSpawnSafety.isFlatDecoration(1.0)     // full wall block
                && !CubeSpawnSafety.isFlatDecoration(1.5)     // fence
                && CubeSpawnSafety.edgeBlocks(23) == 13
                && CubeSpawnSafety.heightBlocks(23) == 13
                && CubeSpawnSafety.halfWidthBlocks(23) == 6
                && CubeSpawnSafety.edgeBlocks(15) == 9
                && CubeSpawnSafety.halfWidthBlocks(15) == 4;
        check(lines, counts, "cube.footprint.flat_decoration", flatDecorationOk,
                "max flat decoration height 0.2: carpet 0.0625 ok, slab 0.5 / wall 1.0 / fence 1.5 rejected; "
                        + "king 23 -> 13x13x13, child 15 -> 9x9x9");

        // G-07 (2026-12-20): Mega Magma real armor mitigation numbers + G-06
        // Insta Kill immunity (Ghast / Giants / Bosses) sanity. Under the flat
        // 1.8 rule (task-40): 1 armor point = 4%, cap 80%, no toughness/damage
        // scaling — king armor 90 -> 80% (6 dmg -> 1.2); Size 0 armor 3 -> 12%.
        final boolean megaReductionOk =
                Math.abs(DamageReductionRules.armorReductionFactor(CubeSplitRules.MEGA_MAGMA_KING_ARMOR, 6.0, 0.0) - 0.8)
                        < 1e-9
                && Math.abs(DamageReductionRules.applyArmor(CubeSplitRules.MEGA_MAGMA_KING_ARMOR, 6.0, 0.0) - 1.2)
                        < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(CubeSplitRules.megaMagmaArmor(0), 6.0, 0.0)
                        - 0.12) < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(20.0, 0.0, 0.0) - 0.8) < 1e-9
                && InstaKillRules.isImmune(ZombieKind.GHAST)
                && InstaKillRules.isImmune(ZombieKind.MEGA_MAGMA)
                && InstaKillRules.isImmune(ZombieKind.GIANT)
                && !InstaKillRules.isImmune(ZombieKind.ALIEN)
                && !InstaKillRules.isImmune(ZombieKind.THE_OLD_ONE);
        check(lines, counts, "mega.magma.reduction", megaReductionOk,
                "flat 1.8: king armor 90 -> capped 80% (6 dmg -> 1.2); size0 armor 3 -> 12%; "
                        + "Insta Kill immune = Ghast/Giants/Bosses");

        // 2026-12-20 10:42 task-40: flat 1.8 armor (1 point = 4%, cap 80%,
        // factor = min(20, armor)/25, independent of damage/toughness) for
        // players and zombies alike; ordinary pistol 6 -> leather 4.08 / chain
        // 2.64 / iron 1.92; armor 20 -> 80%, 17 -> 68%, 14 -> 56%, 8 -> 32%.
        final boolean flatArmorOk =
                Math.abs(DamageReductionRules.armorReductionFactor(7.0, 6.0, 0.0) - 0.28) < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(11.0, 6.0, 0.0) - 0.44) < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(12.0, 6.0, 0.0) - 0.48) < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(15.0, 6.0, 0.0) - 0.60) < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(20.0, 6.0, 0.0) - 0.80) < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(8.0, 6.0, 0.0) - 0.32) < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(14.0, 6.0, 0.0) - 0.56) < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(17.0, 6.0, 0.0) - 0.68) < 1e-9
                && Math.abs(DamageReductionRules.applyArmor(8.0, 6.0, 0.0) - 4.08) < 1e-9
                && Math.abs(DamageReductionRules.applyArmor(17.0, 6.0, 0.0) - 1.92) < 1e-9
                && Math.abs(DamageReductionRules.applyArmorWithBypass(8.0, 9.0, 0.0, 9.0) - 9.0) < 1e-9
                && Math.abs(DamageReductionRules.applyArmorWithBypass(90.0, 9.0, 0.0, 9.0) - 9.0) < 1e-9;
        check(lines, counts, "armor.flat_4pct_cap", flatArmorOk,
                "flat 1.8: 7->28%, 11->44%, 12->48%, 15->60%, 20->80%; 8->32% (6 dmg -> 4.08), "
                        + "14->56%, 17->68% (6 dmg -> 1.92); crit bypass 8/90 armor -> 9.0");

        // 2026-12-20 15:2x task-29: Giant spec (HP per round, defence points,
        // main-hand sword by round/wave, Insta-Kill immunity). Pure rules; the
        // spawn-time wiring is ZombieRoundStats.maxHealth /
        // mainHandForRound(ZombieKind,int,int,int), ZombieManager.spawnZombieAt
        // (KNOCKBACK_RESISTANCE=1.0) and GameManager.applySessionArmorRules
        // (defensePoints → flat 1.8 factor).
        final boolean giantSpecOk =
                ZombieRoundStats.maxHealth(ZombieKind.GIANT, 15) == 105.0
                && ZombieRoundStats.maxHealth(ZombieKind.GIANT, 20) == 105.0
                && ZombieRoundStats.maxHealth(ZombieKind.GIANT_IRON, 22) == 130.0
                && ZombieRoundStats.maxHealth(ZombieKind.GIANT_IRON, 24) == 130.0
                && ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 30) == 170.0
                && ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 36) == 210.0
                && ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 38) == 260.0
                && ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 42) == 400.0
                && ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 47) == 420.0
                && ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 54) == 650.0
                && ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 65) == 700.0
                && ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 80) == 700.0
                && ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 85) == 750.0
                && ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 90) == 750.0
                && ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 95) == 700.0
                && ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 100) == 750.0
                && ZombieRoundStats.defensePoints(ZombieKind.GIANT) == 9.0
                && ZombieRoundStats.defensePoints(ZombieKind.GIANT_IRON) == 15.0
                && ZombieRoundStats.defensePoints(ZombieKind.GIANT_DIAMOND) == 20.0
                && ZombieRoundStats.defensePoints(ZombieKind.RAINBOW_GIANT) == 7.0
                && ZombieRoundStats.defensePoints(ZombieKind.ALIEN) < 0.0
                && ZombieRoundStats.defensePoints(ZombieKind.WORLD_ENDER) < 0.0
                && ZombieRoundStats.defensePoints(ZombieKind.MEGA_MAGMA) < 0.0
                && Math.abs(DamageReductionRules.armorReductionFactor(9.0, 6.0, 0.0) - 0.36) < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(15.0, 6.0, 0.0) - 0.60) < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(20.0, 6.0, 0.0) - 0.80) < 1e-9
                && Math.abs(DamageReductionRules.armorReductionFactor(7.0, 6.0, 0.0) - 0.28) < 1e-9
                && "GOLDEN_SWORD".equals(ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 54, 1, 20))
                && "GOLDEN_SWORD".equals(ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 85, 4, 26))
                && "DIAMOND_SWORD".equals(ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 85, 5, 30))
                && "DIAMOND_SWORD".equals(ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 90, 4, 26))
                && "GOLDEN_SWORD".equals(ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 95, 3, 22))
                && "DIAMOND_SWORD".equals(ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 95, 4, 26))
                && "DIAMOND_SWORD".equals(ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 100, 5, 30))
                && ZombieRoundStats.mainHandForRound(ZombieKind.GIANT, 15) == null
                && ZombieRoundStats.mainHandForRound(ZombieKind.GIANT_IRON, 22) == null
                && ZombieRoundStats.mainHandForRound(ZombieKind.GIANT_DIAMOND, 30) == null
                && InstaKillRules.isImmune(ZombieKind.GIANT)
                && InstaKillRules.isImmune(ZombieKind.GIANT_IRON)
                && InstaKillRules.isImmune(ZombieKind.GIANT_DIAMOND)
                && InstaKillRules.isImmune(ZombieKind.RAINBOW_GIANT);
        check(lines, counts, "giant.spec", giantSpecOk,
                "HP 105/130/170-210-260-400-420/650-700-750-700-750; defence 9/15/20/7 -> 36/60/80/28%; "
                        + "R85 w5 / R95 w4-5 / R90+R100 diamond swords, ordinary Giants empty-handed; Insta-Kill immune");

        // 2026-12-20 16:0x xAlign authoritative HP/attack table: spot-check the
        // per-round anchors and the Giant Weakness 8 effective melee. Pure
        // rules only (the full per-kind table lives in M5RoundSelfTest).
        final boolean xalignStatsOk =
                ZombieRoundStats.maxHealth(ZombieKind.EYE_HUNTER, 51) == 100.0
                && ZombieRoundStats.maxHealth(ZombieKind.EYE_HUNTER, 79) == 130.0
                && ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 42) == 30.0
                && ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 64) == 100.0
                && ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 94) == 130.0
                && ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 45) == 40.0
                && ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 95) == 120.0
                && ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 92) == 115.0
                && ZombieRoundStats.maxHealth(ZombieKind.GHAST, 40) == 170.0
                && ZombieRoundStats.maxHealth(ZombieKind.GHAST, 45) == 210.0
                // 2026-12-21 18:30 user-authoritative Iron Golem per-round /
                // per-wave carry-forward table (no interpolation): 2-arg
                // maxHealth is Wave 1; the 4-arg overload takes the spawn
                // wave context (R41 W1 150 vs W2 200, R47 W3 200 vs W1 250,
                // R52 W3 200, R68 W2 400).
                && ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 31) == 150.0
                && ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 54) == 300.0
                && ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 68) == 400.0
                && ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 78) == 400.0
                && ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 41, 0, 10) == 150.0
                && ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 41, 1, 21) == 200.0
                && ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 47, 2, 30) == 200.0
                && ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 47, 0, 10) == 250.0
                && ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 52, 2, 34) == 200.0
                && ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 68, 1, 14) == 400.0
                && ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 64) == 650.0
                && ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 102) == 900.0
                && ZombieRoundStats.maxHealth(ZombieKind.ZOMBIE_WOLF, 91) == 250.0
                && ZombieRoundStats.maxHealth(ZombieKind.DA_BOMB, 96) == 100.0
                && ZombieRoundStats.maxHealth(ZombieKind.WORLD_ENDER, 101) == 500.0
                && ZombieKind.ALIEN.movementSpeed() == 0.38
                && ZombieKind.WORM_ZOMBIE.movementSpeed() == 0.36
                && ZombieKind.EARTHWORM.movementSpeed() == 0.465
                && ZombieKind.PIG_ZOMBIE.attackDamage() == 5.0
                && ZombieKind.THE_OLD_ONE.attackDamage() == 9.0
                && ZombieKind.BLAZE.attackDamage() == 6.0
                && ZombieKind.GIANT.attackDamage() == 50.0
                && Math.abs(ZombieRoundStats.effectiveAttackDamage(ZombieKind.GIANT) - 18.0) < 1e-9
                && Math.abs(ZombieRoundStats.effectiveAttackDamage(ZombieKind.RAINBOW_GIANT) - 18.0) < 1e-9
                && ZombieKind.IRON_GOLEM.attackDamage() == 0.0
                // task-22: the golem's ATTACK_DAMAGE attribute stays 0.0; the
                // real 1.0-2.0 HP melee is manual via StrengthRules.
                && ZombieRoundStats.effectiveAttackDamage(ZombieKind.IRON_GOLEM) == 0.0
                && CubeSplitRules.meleeAttackDamage(ZombieKind.BLOB) == 2.0
                && CubeSplitRules.meleeAttackDamage(ZombieKind.MAGMA_BLOB) == 3.0;
        check(lines, counts, "xalign.stats", xalignStatsOk,
                "EyeHunter 100/130, Pig 30, Worm 100/130, Sentinel 40/120, Clown 115, Ghast 170/210, "
                + "Golem 400@R68/400@R78 (W-aware R41 W1 150/W2 200, R47/R52 W3 200), OldOne 650/900, Wolf 250, DaBomb 100, WorldEnder 500; "
                        + "speed 0.38/0.36/0.465; attack Pig 5 / Old One 9 (x3) / Blaze 6; "
                        + "Giant 50 base -> 18 effective (Weakness 8)");

        // 2026-12-20 10:42 task-40: critical hit = 1.5x base damage that
        // ignores armor (the full 1.5x lands) + 1.5x gold. Pure assertions plus
        // (2026-12-24) a temporary live baby-zombie bounding-box headshot probe
        // (spawned with setBaby in Paper's spawn callback, removed in finally),
        // folded into this single check so the selftest count stays unchanged.
        boolean lowHeadshotOk = false;
        String lowHeadshotDetail = "not run";
        Zombie headProbeBaby = null;
        LivingEntity headProbeSlime = null;
        try {
            final SpawnPointDefinition hsPoint = map.spawnPoints().get(0);
            final Location hsLoc = new Location(world, hsPoint.x(), hsPoint.y(), hsPoint.z());
            world.getChunkAt(hsLoc);
            final LivingEntity spawnedBaby = VanillaMobVariants.spawnUnrandomized(
                    world, hsLoc, EntityType.ZOMBIE, e -> ((Zombie) e).setBaby());
            final LivingEntity spawnedSlime = VanillaMobVariants.spawnUnrandomized(
                    world, hsLoc, EntityType.SLIME, null);
            headProbeSlime = spawnedSlime;
            if (spawnedBaby instanceof Zombie babyZombie) {
                headProbeBaby = babyZombie;
                final var bb = babyZombie.getBoundingBox();
                final double h = bb.getMaxY() - bb.getMinY();
                final CombatRules.BoxBounds bounds = new CombatRules.BoxBounds(
                        bb.getMinX(), bb.getMinY(), bb.getMinZ(),
                        bb.getMaxX(), bb.getMaxY(), bb.getMaxZ());
                final double cx = (bb.getMinX() + bb.getMaxX()) * 0.5;
                final double cz = (bb.getMinZ() + bb.getMaxZ()) * 0.5;
                // Eye 1.62 above floor, 4 blocks south of baby center, aiming at 88% head height.
                final double floorY = bb.getMinY();
                final double eyeY = floorY + 1.62;
                final double targetY = floorY + h * 0.88;
                final Vector dir = new Vector(cx - cx, targetY - eyeY, cz - (cz - 4.0)).normalize();
                final double entryY = CombatRules.rayBoxEntryY(
                        cx, eyeY, cz - 4.0, dir.getX(), dir.getY(), dir.getZ(), bounds, 32.0);
                final double bodyEntryY = CombatRules.rayBoxEntryY(
                        cx, eyeY, cz - 4.0, 0.0, (floorY + h * 0.2 - eyeY), 4.0, bounds, 32.0);
                final CombatRules.BoxBounds adultBox = new CombatRules.BoxBounds(
                        -0.3, 0.0, -0.3, 0.3, 1.95, 0.3);
                final CombatRules.BoxBounds bigCube = new CombatRules.BoxBounds(
                        -2.295, 0.0, -2.295, 2.295, 4.59, 2.295);
                final boolean slimeTypesOk = spawnedSlime != null
                        && io.github.zombiesaa.runtime.weapon.CriticalHitResolver.isSlimeEntity(spawnedSlime)
                        && !io.github.zombiesaa.runtime.weapon.CriticalHitResolver.isSlimeEntity(babyZombie);
                lowHeadshotOk = slimeTypesOk
                        && babyZombie.isBaby()
                        && h <= CombatRules.LOW_HEADSHOT_ZONE_MAX_HEIGHT
                        && dir.getY() < 0.0
                        && Double.isFinite(entryY)
                        && CombatRules.isCriticalShot(dir.getY(), entryY, bounds)
                        && Double.isFinite(bodyEntryY)
                        && !CombatRules.isCriticalShot(
                                (floorY + h * 0.2 - eyeY) / Math.sqrt(Math.pow(floorY + h * 0.2 - eyeY, 2.0) + 16.0),
                                bodyEntryY, bounds)
                        // Stacked headshot on tall standing zombies: downward head crits, body still non-crit.
                        && CombatRules.isCriticalShot(-0.2, 1.85, adultBox)
                        && !CombatRules.isCriticalShot(-0.2, 0.8, adultBox)
                        // Slime rule: strictly above center + 0.5 crits regardless of direction.
                        && CombatRules.isCriticalShot(-0.3, 3.2, bigCube, true)
                        && !CombatRules.isCriticalShot(-0.3, 3.2, bigCube, false)
                        && !CombatRules.isSlimeAboveCenterCrit(bigCube.centerY() + 0.5, bigCube)
                        && CombatRules.isSlimeAboveCenterCrit(bigCube.centerY() + 0.51, bigCube);
                lowHeadshotDetail = String.format(java.util.Locale.ROOT,
                        "liveBabyHeight=%.4f dirY=%.3f headEntryY=%.3f bodyEntryY=%.3f slimeLiveTypes=%s",
                        h, dir.getY(), entryY, bodyEntryY, slimeTypesOk);
            } else {
                lowHeadshotDetail = "baby spawn returned " + (spawnedBaby == null ? "null" : spawnedBaby.getType());
            }
        } catch (final Exception ex) {
            lowHeadshotDetail = ex.toString();
        } finally {
            if (headProbeBaby != null) {
                headProbeBaby.remove();
            }
            if (headProbeSlime != null) {
                headProbeSlime.remove();
            }
        }
        final boolean critArmorBypassOk = lowHeadshotOk
                && Math.abs(CombatRules.pelletDamageFor(4.5, 0.06) - 6.75) < 1e-9
                && Math.abs(CombatRules.pelletArmorBypassFor(4.5, 0.06) - 6.75) < 1e-9
                && Math.abs(CombatRules.pelletArmorBypassFor(4.5, 0.0)) < 1e-9
                && CombatRules.hitGold(8L, true, false) == 12L
                && Math.abs(CombatRules.armorModifierAfterBypass(9.0, 9.0, -5.0)) < 1e-9
                && Math.abs(CombatRules.armorModifierAfterBypass(9.0, 4.5, -5.0) - (-2.5)) < 1e-9
                && Math.abs(DamageReductionRules.applyArmorWithBypass(8.0, 9.0, 0.0, 9.0) - 9.0) < 1e-9
                && Math.abs(DamageReductionRules.applyArmorWithBypass(90.0, 9.0, 0.0, 9.0) - 9.0) < 1e-9
                && Math.abs(DamageReductionRules.applyArmorWithBypass(90.0, 6.0, 0.0, 0.0) - 1.2) < 1e-9;
        check(lines, counts, "combat.crit_armor_bypass", critArmorBypassOk,
                "crit = 1.5x dmg 6.75 + bypass 6.75 (gold 8 -> 12); legacy ARMOR mod (9,9,-5) -> 0 / (9,4.5,-5) -> -2.5; "
                        + "flat armor 8/90 with bypass 9 -> 9.0, Mega Magma normal 6 -> 1.2; low-headshot: "
                        + lowHeadshotDetail);

        // Real zombie spawn with the same shape of configuration as production.
        final SpawnPointDefinition point = map.spawnPoints().get(0);
        final Location location = new Location(world, point.x(), point.y(), point.z());
        Zombie spawned = null;
        try {
            world.getChunkAt(location);
            final Entity created = VanillaMobVariants.spawnUnrandomized(world, location, EntityType.ZOMBIE);
            check(lines, counts, "zombie.spawn_entity", created instanceof Zombie,
                    "created=" + (created == null ? "null" : created.getType()));
            if (created instanceof Zombie zombie) {
                spawned = zombie;
                zombie.setAdult();
                zombie.setShouldBurnInDay(false);
                final AttributeInstance maxHealth = zombie.getAttribute(Attribute.MAX_HEALTH);
                if (maxHealth != null) {
                    maxHealth.setBaseValue(20.0);
                }
                zombie.setHealth(20.0);
                zombie.setRemoveWhenFarAway(false);
                zombie.setCanPickupItems(false);
                zombie.setPersistent(true);
                final EntityEquipment equipment = zombie.getEquipment();
                if (equipment != null) {
                    equipment.setHelmet(ZombieHead.GREEN_ALIEN_PLUSHIE.createItem());
                    equipment.setHelmetDropChance(0.0f);
                }
                zombie.customName(Component.text("SelfTest Zombie", NamedTextColor.RED));
                zombie.setCustomNameVisible(true);
                zombie.getPersistentDataContainer().set(zombieKey, PersistentDataType.STRING, "selftest");
                final String tag = zombie.getPersistentDataContainer().get(zombieKey, PersistentDataType.STRING);
                final AttributeInstance attrs = zombie.getAttribute(Attribute.MAX_HEALTH);
                check(lines, counts, "zombie.max_health", attrs != null && Math.abs(attrs.getValue() - 20.0) < 0.0001,
                        "value=" + (attrs == null ? "null" : attrs.getValue()));
                check(lines, counts, "zombie.pdc_roundtrip", "selftest".equals(tag), "tag=" + tag);
                final ItemStack helmet = zombie.getEquipment() == null ? null : zombie.getEquipment().getHelmet();
                final boolean helmetIsSkinHead = helmet != null && helmet.getType() == Material.PLAYER_HEAD
                        && helmet.getItemMeta() instanceof SkullMeta sm && sm.getPlayerProfile() != null
                        && sm.getPlayerProfile().getProperties().stream().anyMatch(pr ->
                        "textures".equals(pr.getName())
                                && ZombieHead.GREEN_ALIEN_PLUSHIE.textureValue().equals(pr.getValue()));
                check(lines, counts, "zombie.helmet", helmetIsSkinHead,
                        "helmet=" + (helmet == null ? "null" : helmet.getType()));
                check(lines, counts, "zombie.health", Math.abs(zombie.getHealth() - 20.0) < 0.0001,
                        "health=" + zombie.getHealth());
                check(lines, counts, "zombie.adult", zombie.isAdult(), "isBaby=" + zombie.isBaby());
            }
        } catch (final RuntimeException ex) {
            check(lines, counts, "zombie.spawn_entity", false, ex.toString());
        } finally {
            if (spawned != null && spawned.isValid()) {
                spawned.remove();
            }
        }

        // 2026-12-24: no world data pack needed. RuntimeSupport.damageZombieFromSession
        // clears invulnerableTime (setNoDamageTicks(0)) before every hit, so
        // LivingEntity.hurtServer never enters its
        // `invulnerableTime > invulnerableDuration / 2 && amount <= lastHurt`
        // drop branch. Assert both the vanilla control (would drop hits) and the
        // plugin's cooldown-clearing path (all same-tick hits land in full).
        LivingEntity bypassProbe = null;
        try {
            world.getChunkAt(location);
            final Entity probeEntity = VanillaMobVariants.spawnUnrandomized(
                    world, location, EntityType.ZOMBIE);
            if (probeEntity instanceof LivingEntity probe) {
                bypassProbe = probe;
                probe.setNoDamageTicks(0);
                final AttributeInstance probeHp = probe.getAttribute(Attribute.MAX_HEALTH);
                if (probeHp != null) {
                    probeHp.setBaseValue(40.0);
                }
                // Vanilla zombies carry 2 innate armour points (≈1.6% at 5 dmg);
                // zero it so the expected 3 x 5.0 is exact (this probe checks
                // the hurt-cooldown clearing, not armour).
                final AttributeInstance probeArmor = probe.getAttribute(Attribute.ARMOR);
                if (probeArmor != null) {
                    probeArmor.setBaseValue(0.0);
                }
                probe.setHealth(40.0);
                // Control: three 5.0 hits in ONE tick WITHOUT clearing the cooldown
                // -> vanilla drops hits 2 and 3 (5 <= lastHurt 5) and leaves 35 HP.
                probe.damage(5.0);
                probe.damage(5.0);
                probe.damage(5.0);
                check(lines, counts, "damage.no_hurt_gap_control",
                        Math.abs(probe.getHealth() - 35.0) < 0.05,
                        "3 same-tick hits x 5.0 with vanilla cooldown -> health="
                                + probe.getHealth() + " (expected 35.0)");
                // Plugin path: same three hits, clearing invulnerableTime before
                // each one (exactly as damageZombieFromSession does) -> all land.
                probe.setHealth(40.0);
                for (int hit = 0; hit < 3; hit++) {
                    probe.setNoDamageTicks(0);
                    probe.damage(5.0);
                }
                check(lines, counts, "damage.no_hurt_gap",
                        Math.abs(probe.getHealth() - 25.0) < 0.05,
                        "3 same-tick hits x 5.0 with setNoDamageTicks(0) -> health="
                                + probe.getHealth() + " (expected 25.0)");
            } else {
                if (probeEntity != null) {
                    probeEntity.remove();
                }
                check(lines, counts, "damage.no_hurt_gap_control", false, "probe entity was not living");
                check(lines, counts, "damage.no_hurt_gap", false, "probe entity was not living");
            }
        } catch (final RuntimeException ex) {
            check(lines, counts, "damage.no_hurt_gap_control", false, ex.toString());
            check(lines, counts, "damage.no_hurt_gap", false, ex.toString());
        } finally {
            if (bypassProbe != null && bypassProbe.isValid()) {
                bypassProbe.remove();
            }
        }

        // M5: spawn EVERY round 1–30 kind once, with the production appearance
        // table, and verify the resulting entity type / body / health / attack
        // damage / movement speed / head texture actually materialize in
        // Paper 26.2 (slime, magma cube, ghast, squid, iron golem and giant
        // included). Every probe entity is removed immediately afterwards.
        int spawnedKinds = 0;
        boolean giantTeamOk = true;
        boolean slimeTeamOk = true;
        final StringBuilder spawnProblems = new StringBuilder();
        for (final ZombieKind kind : ZombieKind.values()) {
            final ZombieAppearance skin = ZombieAppearance.of(kind);
            if (skin == null) {
                spawnProblems.append(kind.id()).append(":noskin ");
                continue;
            }
            LivingEntity probe = null;
            try {
                // A full Size-9 blob (6-block footprint) or 12-block Mega king
                // cannot be probed safely inside a window; spawn it in the open
                // air above the arena instead (removed just below).
                final Location probeLoc = skin.slimeSize() >= 8
                        ? new Location(world, 0.5, 95.0, 12.5) : location;
                world.getChunkAt(probeLoc);
                final Entity created = VanillaMobVariants.spawnUnrandomized(world, probeLoc, skin.entityType());
                if (!(created instanceof LivingEntity living)) {
                    created.remove();
                    spawnProblems.append(kind.id()).append(":not_living ");
                    continue;
                }
                probe = living;
                // Production spawn callback: applySpawnState = applyBody (age)
                // + VanillaMobVariants.sanitize + cleared equipment loadout.
                // This is the exact call ZombieSpawnService passes to
                // VanillaMobVariants.spawnUnrandomized, which Paper runs BEFORE
                // addEntityToWorld (2026-12-24 baby zombie clothing regression:
                // baby flag + armour must be part of the initial pairing
                // bundle, not of later tick-driven sync rounds).
                // Running the real sanitizer here makes the runtime selftest
                // catch Paper API incompatibilities (e.g. 26.2's unsupported
                // CraftZombie#setVillager) instead of only spawning raw bodies.
                skin.applySpawnState(living);
                if (living instanceof Squid squid) {
                    squid.setGravity(false);
                }
                final AttributeInstance hp = living.getAttribute(Attribute.MAX_HEALTH);
                if (hp != null) {
                    hp.setBaseValue(kind.maxHealth());
                }
                living.setHealth(kind.maxHealth());
                final AttributeInstance atk = living.getAttribute(Attribute.ATTACK_DAMAGE);
                if (atk != null) {
                    atk.setBaseValue(kind.attackDamage());
                }
                final AttributeInstance speed = living.getAttribute(Attribute.MOVEMENT_SPEED);
                if (speed != null) {
                    speed.setBaseValue(kind.movementSpeed());
                }
                final EntityEquipment eq = living.getEquipment();
                // Vanilla baby Zombies get an extra SPEED_MODIFIER_BABY (+0.05)
                // on MOVEMENT_SPEED when setBaby() runs inside applyBody, so a
                // baby kind (EARTHWORM) reads kind.movementSpeed() + 0.05.
                // Non-baby kinds must equal the configured value exactly.
                final boolean speedOk = speed == null || (skin.baby()
                        ? speed.getValue() >= kind.movementSpeed() - 0.001
                        : Math.abs(speed.getValue() - kind.movementSpeed()) < 0.001);
                final boolean attackOk = atk == null
                        || Math.abs(atk.getValue() - kind.attackDamage()) < 0.001;
                boolean ok = living.getType() == skin.entityType()
                        && Math.abs(living.getHealth() - kind.maxHealth()) < 0.01
                        && speedOk
                        && attackOk;
                if (skin.head() != null) {
                    final ItemStack helmet = eq == null ? null : eq.getHelmet();
                    ok &= helmet != null && helmet.getType() == Material.PLAYER_HEAD
                            && helmet.getItemMeta() instanceof SkullMeta sm && sm.getPlayerProfile() != null
                            && sm.getPlayerProfile().getProperties().stream().anyMatch(pr ->
                            "textures".equals(pr.getName()) && skin.head().textureValue().equals(pr.getValue()));
                }
                // 2026-12-24 baby zombie clothing regression: the BODY armour
                // slots (chest/legs/boots) must hold the table's pieces for
                // every kind that configures them - the four baby kinds
                // (Da Bomb black leather 3/4, The Old One green leather 3/4,
                // Mini Space Blaster iron 3/4, Earthworm dark-pink leather 3/4) and every
                // armoured adult (e.g. Space Blaster's white leather 3/4).
                // Before this check only the head slot was asserted, so a
                // regression that dropped the body pieces went unnoticed here.
                final Material[] expectedArmor = {skin.chestplate(), skin.leggings(), skin.boots()};
                final ItemStack[] actualArmor = eq == null ? null
                        : new ItemStack[] {eq.getChestplate(), eq.getLeggings(), eq.getBoots()};
                for (int a = 0; a < expectedArmor.length; a++) {
                    final Material want = expectedArmor[a];
                    final ItemStack got = actualArmor == null ? null : actualArmor[a];
                    final boolean slotOk = want == null
                            ? (got == null || got.getType().isAir())
                            : (got != null && got.getType() == want);
                    if (!slotOk) {
                        ok = false;
                        spawnProblems.append(kind.id()).append(":armor[").append(a).append("]=")
                                .append(got == null ? "null" : got.getType()).append("(want ")
                                .append(want).append(") ");
                    }
                }
                if (ZombieCollisionTeams.usesGiantTeam(kind)
                        || ZombieCollisionTeams.usesSlimeTeam(kind)) {
                    // 2026-12-23: split teams. Cubes are alone in aa_slime with
                    // FOR_OTHER_TEAMS (MC-87984 => same-team-only collisions);
                    // Giants are alone in aa_giant with the default ALWAYS rule.
                    // No noPhysics/gravity-removal trick is used by either.
                    ZombieCollisionTeams.join(living, kind);
                    final org.bukkit.scoreboard.Scoreboard board =
                            Bukkit.getScoreboardManager().getMainScoreboard();
                    final String entry = living.getScoreboardEntryName();
                    final Team collisionTeam = board.getEntryTeam(entry);
                    final Team slimeTeam = board.getTeam(ZombieCollisionTeams.SLIME_TEAM_NAME);
                    final Team giantTeam = board.getTeam(ZombieCollisionTeams.GIANT_TEAM_NAME);
                    if (ZombieCollisionTeams.usesGiantTeam(kind)) {
                        giantTeamOk &= collisionTeam != null
                                && ZombieCollisionTeams.GIANT_TEAM_NAME.equals(collisionTeam.getName())
                                && giantTeam != null
                                && ZombieCollisionTeams.GIANT_TEAM_NAME.equals(giantTeam.getName())
                                && collisionTeam.getOption(Team.Option.COLLISION_RULE)
                                        == Team.OptionStatus.ALWAYS
                                && (slimeTeam == null || !slimeTeam.hasEntry(entry))
                                && board.getTeam(ZombieCollisionTeams.LEGACY_TEAM_NAME) == null
                                && !living.hasNoPhysics() && living.hasGravity();
                    } else {
                        slimeTeamOk &= collisionTeam != null
                                && ZombieCollisionTeams.SLIME_TEAM_NAME.equals(collisionTeam.getName())
                                && slimeTeam != null
                                && ZombieCollisionTeams.SLIME_TEAM_NAME.equals(slimeTeam.getName())
                                && collisionTeam.getOption(Team.Option.COLLISION_RULE)
                                        == Team.OptionStatus.FOR_OTHER_TEAMS
                                && (giantTeam == null || !giantTeam.hasEntry(entry))
                                && board.getTeam(ZombieCollisionTeams.LEGACY_TEAM_NAME) == null
                                && !living.hasNoPhysics() && living.hasGravity();
                    }
                }
                if (ZombieRoundStats.isGiantKind(kind)) {
                    // 2026-12-20 task-29 Giant armour (authoritative table):
                    // gold = chest+legs+boots with NO helmet; iron / diamond =
                    // a full set including the helmet; 2026-12-22 user add:
                    // Rainbow Giant gets a color-changing LEATHER_HELMET hat.
                    // 2026-12-22 user correction: Giants keep ordinary block
                    // physics (checked in the split-team block above).
                    final ItemStack helmet = eq == null ? null : eq.getHelmet();
                    final Material expectedHelmet = kind == ZombieKind.GIANT_IRON ? Material.IRON_HELMET
                            : kind == ZombieKind.GIANT_DIAMOND ? Material.DIAMOND_HELMET
                            : kind == ZombieKind.RAINBOW_GIANT ? Material.LEATHER_HELMET : null;
                    ok &= expectedHelmet == null
                            ? (helmet == null || helmet.getType().isAir())
                            : (helmet != null && helmet.getType() == expectedHelmet);
                }
                if (living instanceof Zombie zombie) {
                    ok &= skin.baby() == zombie.isBaby();
                }
                if (skin.slimeSize() > 0) {
                    // Cube kinds must really be the configured size after
                    // applyBody (Paper 26.2: MagmaCube is NOT a Slime — both
                    // implement AbstractCubeMob; an instanceof Slime check
                    // here silently left magma cubes at a random vanilla size).
                    final boolean cube = CubeMobCompat.isCube(living);
                    final int cubeApiSize = cube ? CubeMobCompat.getApiSize(living) : -1;
                    ok &= cube
                            && cubeApiSize == CubeSplitRules.apiSize(skin.slimeSize())
                            && CubeSplitRules.nbtSize(cubeApiSize) == skin.slimeSize();
                    if (cube
                            && (cubeApiSize != CubeSplitRules.apiSize(skin.slimeSize())
                            || CubeSplitRules.nbtSize(cubeApiSize) != skin.slimeSize())) {
                        spawnProblems.append(kind.id()).append(":cubeApiSize=").append(cubeApiSize)
                                .append(",nbtSize=").append(CubeSplitRules.nbtSize(cubeApiSize))
                                .append("(want api=").append(CubeSplitRules.apiSize(skin.slimeSize()))
                                .append(",nbt=").append(skin.slimeSize()).append(") ");
                    }
                }
                if (ok) {
                    spawnedKinds++;
                } else {
                    spawnProblems.append(kind.id()).append(":state(type=").append(living.getType())
                            .append(",hp=").append(living.getHealth())
                            .append(",speed=").append(speed == null ? "null" : speed.getValue())
                            .append(",atk=").append(atk == null ? "null" : atk.getValue())
                            .append(",speedOk=").append(speedOk).append(",attackOk=").append(attackOk)
                            .append(",baby=").append(living instanceof Zombie z ? z.isBaby() : "n/a")
                            .append(") ");
                }
            } catch (final RuntimeException ex) {
                spawnProblems.append(kind.id()).append(':').append(ex.getClass().getSimpleName()).append(':')
                        .append(ex.getMessage()).append(' ');
            } finally {
                if (probe != null && probe.isValid()) {
                    ZombieCollisionTeams.leave(probe);
                    probe.remove();
                }
            }
        }
        check(lines, counts, "kinds.spawn.all", spawnedKinds == ZombieKind.values().length,
                "spawned=" + spawnedKinds + "/" + ZombieKind.values().length
                        + (spawnProblems.length() == 0 ? "" : " problems=" + spawnProblems));
        check(lines, counts, "giant.team_collision", giantTeamOk,
                "4 Giant kinds: aa_giant only, default ALWAYS collision, noPhysics=false, gravity=true");
        check(lines, counts, "slime.team_collision", slimeTeamOk,
                "4 cube kinds: aa_slime only, FOR_OTHER_TEAMS (same-team collision under MC-87984)");

        // 2026-12-19 15:04 head update: five appearance entries gained a player
        // head — Da Bomb → Bob-Omb (replacing TNT), Fire Lord → Surtur (keeps
        // blaze rod), Rainbow Zombie → Sheldon J. Plankton (keeps golden
        // shovel; still spawned in R1–30), Molten Zombie → Fire Golem (keeps
        // leather armor + golden sword), The Old One → Sheldon J. Plankton
        // (keeps diamond sword). Verify the enum mapping with real spawn probes.
        final String[] newHeadIds = {"da_bomb", "fire_lord", "rainbow_zombie", "molten_zombie", "the_old_one"};
        final ZombieHead[] newHeadEnums = {ZombieHead.BOB_OMB, ZombieHead.SURTUR, ZombieHead.SHELDON_J_PLANKTON,
                ZombieHead.FIRE_GOLEM, ZombieHead.SHELDON_J_PLANKTON};
        final String[] newHandItems = {"", "BLAZE_ROD", "GOLDEN_SHOVEL", "GOLDEN_SWORD", "DIAMOND_SWORD"};
        final boolean[] newBaby = {true, false, false, false, true};
        boolean newHeadsOk = ZombieHead.values().length == 13;
        final StringBuilder newHeadProblems = new StringBuilder();
        if (!newHeadsOk) {
            newHeadProblems.append("heads=").append(ZombieHead.values().length).append(' ');
        }
        for (int i = 0; i < newHeadIds.length; i++) {
            final ZombieAppearance skin = ZombieAppearance.byId(newHeadIds[i]);
            if (skin == null || skin.head() != newHeadEnums[i] || skin.entityType() != EntityType.ZOMBIE) {
                newHeadsOk = false;
                newHeadProblems.append(newHeadIds[i]).append(":mapping ");
                continue;
            }
            LivingEntity probe = null;
            try {
                world.getChunkAt(location);
                final Entity created = VanillaMobVariants.spawnUnrandomized(world, location, skin.entityType());
                if (!(created instanceof LivingEntity living)) {
                    created.remove();
                    newHeadsOk = false;
                    newHeadProblems.append(newHeadIds[i]).append(":not_living ");
                    continue;
                }
                probe = living;
                skin.applyBody(living);
                final EntityEquipment eq = living.getEquipment();
                if (eq != null) {
                    eq.clear();
                    for (final EquipmentSlot slot : EquipmentSlot.values()) {
                        eq.setDropChance(slot, 0.0f);
                    }
                    skin.applyEquipment(eq);
                }
                final ItemStack helmet = eq == null ? null : eq.getHelmet();
                final boolean headOk = helmet != null && helmet.getType() == Material.PLAYER_HEAD
                        && helmet.getItemMeta() instanceof SkullMeta sm && sm.getPlayerProfile() != null
                        && sm.getPlayerProfile().getProperties().stream().anyMatch(pr ->
                        "textures".equals(pr.getName()) && skin.head().textureValue().equals(pr.getValue()));
                final ItemStack hand = eq == null ? null : eq.getItemInMainHand();
                final boolean handOk = newHandItems[i].isEmpty()
                        ? (hand == null || hand.getType().isAir())
                        : (hand != null && hand.getType() == Material.valueOf(newHandItems[i]));
                final boolean bodyOk = living instanceof Zombie zombie && zombie.isBaby() == newBaby[i];
                if (!(headOk && handOk && bodyOk)) {
                    newHeadsOk = false;
                    newHeadProblems.append(newHeadIds[i]).append(":head=").append(headOk)
                            .append(",hand=").append(handOk).append(",body=").append(bodyOk).append(' ');
                }
            } catch (final RuntimeException ex) {
                newHeadsOk = false;
                newHeadProblems.append(newHeadIds[i]).append(':').append(ex.getClass().getSimpleName()).append(' ');
            } finally {
                if (probe != null && probe.isValid()) {
                    probe.remove();
                }
            }
        }
        check(lines, counts, "skin.new_heads.spawn", newHeadsOk,
                "heads=" + ZombieHead.values().length + " probed=" + newHeadIds.length
                        + (newHeadProblems.length() == 0 ? "" : " problems=" + newHeadProblems));

        // Scoreboard API objects (server-side; rendering still needs a client).
        try {
            final Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
            final Objective objective = board.registerNewObjective("aa_selftest", Criteria.DUMMY,
                    Component.text("SELFTEST", NamedTextColor.GOLD));
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            objective.numberFormat(io.papermc.paper.scoreboard.numbers.NumberFormat.blank());
            objective.getScore("selftest_line_1").setScore(2);
            objective.getScore("selftest_line_2").setScore(1);
            final boolean added = board.getEntries().contains("selftest_line_1")
                    && board.getEntries().contains("selftest_line_2");
            final int score = objective.getScore("selftest_line_1").getScore();
            board.resetScores("selftest_line_1");
            final boolean removed = !board.getEntries().contains("selftest_line_1");
            check(lines, counts, "scoreboard.api", added && score == 2 && removed,
                    "added=" + added + " score=" + score + " removed=" + removed);
        } catch (final RuntimeException ex) {
            check(lines, counts, "scoreboard.api", false, ex.toString());
        }

        // Ray trace should at least execute without throwing from the spawn eye position.
        try {
            final Location eye = new Location(world, map.spawn().x(), map.spawn().y() + 1.62, map.spawn().z());
            final RayTraceResult blockHit = world.rayTraceBlocks(eye, new Vector(-1, 0, 0), 32.0,
                    FluidCollisionMode.NEVER, true);
            final RayTraceResult entityHit = world.rayTraceEntities(eye, new Vector(-1, 0, 0), 32.0, 0.35,
                    entity -> false);
            check(lines, counts, "raytrace.api", entityHit == null,
                    "blockHit=" + (blockHit != null && blockHit.getHitBlock() != null
                            ? blockHit.getHitBlock().getType() : "none"));
        } catch (final RuntimeException ex) {
            check(lines, counts, "raytrace.api", false, ex.toString());
        }

        // M4: data-driven component triggers and provisional map schema.
        int powerSwitches = 0;
        int armorShops = 0;
        int luckyChests = 0;
        int teamMachines = 0;
        int perkMachines = 0;
        for (final ComponentDefinition component : map.components()) {
            final BlockPos trigger = component.trigger();
            final Block block = world.getBlockAt(trigger.x(), trigger.y(), trigger.z());
            boolean triggerOk = !block.getType().isAir();
            String triggerNote = "";
            if (!triggerOk && component.interactionCells().size() == 2) {
                // 2026-12-23 floating shops: the trigger is intentionally air.
                // Require exactly the two vertically stacked air cells above a
                // quartz stair. This validates the real world, not just YAML.
                final BlockPos first = component.interactionCells().get(0);
                final BlockPos second = component.interactionCells().get(1);
                final BlockPos lower = first.y() <= second.y() ? first : second;
                final BlockPos upper = lower == first ? second : first;
                final boolean stacked = lower.x() == upper.x() && lower.z() == upper.z()
                        && upper.y() == lower.y() + 1;
                final boolean air = world.getBlockAt(lower.x(), lower.y(), lower.z()).getType().isAir()
                        && world.getBlockAt(upper.x(), upper.y(), upper.z()).getType().isAir();
                final Block below = world.getBlockAt(lower.x(), lower.y() - 1, lower.z());
                triggerOk = stacked && air && below.getType() == Material.QUARTZ_STAIRS;
                triggerNote = " aimCells=[" + lower + "," + upper + "] air=" + air
                        + " below=" + below.getType();
            }
            if (!triggerOk && component.radius() > 0.0) {
                // Area-trigger shop point (player-marked): the centre block may
                // be air (they marked a position in front of the wall); what
                // matters is that there is at least one clickable solid block
                // within the configured radius.
                final int r = (int) Math.ceil(component.radius());
                final double r2 = component.radius() * component.radius();
                anchorSearch:
                for (int dx = -r; dx <= r; dx++) {
                    for (int dy = -r; dy <= r; dy++) {
                        for (int dz = -r; dz <= r; dz++) {
                            if (dx * dx + dy * dy + dz * dz > r2) {
                                continue;
                            }
                            final Block near = world.getBlockAt(trigger.x() + dx, trigger.y() + dy, trigger.z() + dz);
                            if (!near.getType().isAir()) {
                                triggerOk = true;
                                triggerNote = " anchor=" + near.getType() + "@" + (trigger.x() + dx)
                                        + "," + (trigger.y() + dy) + "," + (trigger.z() + dz);
                                break anchorSearch;
                            }
                        }
                    }
                }
            }
            check(lines, counts, "m4.component." + component.id() + ".trigger_block",
                    triggerOk,
                    "type=" + component.type().getId() + " trigger=" + trigger
                            + " block=" + block.getType() + " confirmed=" + component.confirmed() + triggerNote);
            switch (component.type()) {
                case POWER_SWITCH -> powerSwitches++;
                case ARMOR_SHOP -> armorShops++;
                case LUCKY_CHEST -> luckyChests++;
                case TEAM_MACHINE -> teamMachines++;
                case PERK_MACHINE -> {
                    perkMachines++;
                    final io.github.zombiesaa.core.content.PerkType perk =
                            io.github.zombiesaa.core.content.PerkType.byId(component.perkId());
                    check(lines, counts, "m4.perk." + component.id() + ".valid_perk",
                            perk != null, "perk=" + component.perkId());
                    check(lines, counts, "m4.perk." + component.id() + ".power_gated",
                            component.requiresPower(), "requires_power=" + component.requiresPower());
                }
            }
        }
        // 2026-12-20 user ruling: AA has NO Power Station / Power Switch, NO Team
        // Machine and NO standalone Perk Machines. The only perk source is the
        // single Bumper Cars vending machine, so these three counters must be 0.
        check(lines, counts, "m4.components.power_switch", powerSwitches == 0,
                "power_switches=" + powerSwitches + " (AA has no Power Station/Power Switch)");
        check(lines, counts, "m4.components.armor_shop", armorShops >= 1,
                "armor_shops=" + armorShops);
        check(lines, counts, "m4.components.lucky_chest", luckyChests >= 1,
                "lucky_chests=" + luckyChests);
        check(lines, counts, "m4.components.team_machine", teamMachines == 0,
                "team_machines=" + teamMachines + " (AA has no Team Machine)");
        check(lines, counts, "m4.components.perk_machines", perkMachines == 0,
                "perk_machines=" + perkMachines + " (AA has no standalone Perk Machine)");
        // aa.yml keeps exactly 10 components: 7 confirmed real AA machines /
        // shops plus 3 provisional M3/M4 practice-hall fixtures.
        final long confirmedComponents = map.components().stream()
                .filter(ComponentDefinition::confirmed).count();
        final long demoComponents = map.components().size() - confirmedComponents;
        check(lines, counts, "m4.components.aa_total",
                map.components().size() == 10 && confirmedComponents == 7 && demoComponents == 3,
                "components=" + map.components().size() + " confirmed=" + confirmedComponents
                        + " demo=" + demoComponents);
        // 2026-12-19 feedback: one short hologram per machine, and the Ammo
        // Refill price follows the current round instead of a 400–600 G range.
        int longestHologram = 0;
        String longestHologramId = "";
        for (final ComponentDefinition component : map.components()) {
            if (!component.confirmed()) {
                continue;
            }
            final String hologram = io.github.zombiesaa.components.ComponentHologramText
                    .text(component, null, 0, 1);
            if (hologram.length() > longestHologram) {
                longestHologram = hologram.length();
                longestHologramId = component.id();
            }
        }
        check(lines, counts, "m4.labels.short",
                longestHologram <= io.github.zombiesaa.components.ComponentHologramText.MAX_LENGTH,
                "longest=" + longestHologram + " (" + longestHologramId + ")");
        check(lines, counts, "m4.labels.ammo_refill_round_price",
                io.github.zombiesaa.components.ComponentHologramText.text(
                        io.github.zombiesaa.core.content.ComponentType.AMMO_REFILL,
                        "Ammo Refill", "", "", 0L, null, 0, 21)
                        .equals("Ammo Refill — 500 G"),
                "round 21 = Ammo Refill — 500 G");
        // 2026-12-19 latest feedback: weapon-shop holograms are fixed (500 G
        // base gun + 400 G flat ammo refill) and do not follow the round or any
        // player's ownership; only the generic Ammo Refill stays round-based.
        final String rifleRound1 = io.github.zombiesaa.components.ComponentHologramText.text(
                io.github.zombiesaa.core.content.ComponentType.WEAPON_SHOP,
                "Rifle", "", "rifle", 500L, null, 0, 1);
        final String rifleRound41 = io.github.zombiesaa.components.ComponentHologramText.text(
                io.github.zombiesaa.core.content.ComponentType.WEAPON_SHOP,
                "Rifle", "", "rifle", 500L, null, 0, 41);
        check(lines, counts, "m4.labels.weapon_shop_fixed_price",
                rifleRound1.equals("Rifle — 500 G / ammo 400 G") && rifleRound1.equals(rifleRound41),
                "round1=" + rifleRound1 + " round41=" + rifleRound41);
        final String shotgunLabel = io.github.zombiesaa.components.ComponentHologramText.text(
                io.github.zombiesaa.core.content.ComponentType.WEAPON_SHOP,
                "Shotgun", "", "shotgun", 500L, null, 0, 41);
        check(lines, counts, "m4.labels.weapon_shop_shotgun_short",
                shotgunLabel.equals("Shotgun — 500 G / ammo 400 G")
                        && shotgunLabel.length() <= io.github.zombiesaa.components.ComponentHologramText.MAX_LENGTH,
                "shotgun=" + shotgunLabel + " len=" + shotgunLabel.length());
        // 2026-12-20 screenshot fidelity: every machine is a TWO-line hologram
        // (name line + gold price / Unlocked / "Right-click to open!"). These
        // are pure-text assertions on the new rule; the legacy single-line
        // text() checks above stay as the old-behaviour regression guard.
        final ComponentHologramText.Hologram ammoRound1 = ComponentHologramText.hologram(
                ComponentType.AMMO_REFILL, "Ammo Refill", "", "", 0L, null, 0, 1, false);
        check(lines, counts, "m4.hologram.ammo_refill_round1",
                "Refill Ammo".equals(ammoRound1.name()) && "400 Gold".equals(ammoRound1.price()),
                "name=" + ammoRound1.name() + " price=" + ammoRound1.price());
        final ComponentHologramText.Hologram ultimateHologram = ComponentHologramText.hologram(
                ComponentType.ULTIMATE_MACHINE, "Ultimate Machine", "", "", 0L, null, 0, 1, false);
        check(lines, counts, "m4.hologram.ultimate_machine",
                "Ultimate Machine".equals(ultimateHologram.name())
                        && "1,500 Gold".equals(ultimateHologram.price()),
                "name=" + ultimateHologram.name() + " price=" + ultimateHologram.price());
        final ComponentHologramText.Hologram luckyHologram = ComponentHologramText.hologram(
                ComponentType.LUCKY_CHEST, "Lucky Chest", "", "", 1000L, null, 0, 1, false);
        check(lines, counts, "m4.hologram.lucky_chest",
                "Lucky Chest".equals(luckyHologram.name())
                        && "1,000 Gold".equals(luckyHologram.price()),
                "name=" + luckyHologram.name() + " price=" + luckyHologram.price());
        final ComponentHologramText.Hologram vendingHologram = ComponentHologramText.hologram(
                ComponentType.PERK_VENDING, "Perk Vending Machine", "", "", 0L, null, 0, 1, false);
        check(lines, counts, "m4.hologram.perk_vending",
                "Vending Machine".equals(vendingHologram.name())
                        && "Right-click to open!".equals(vendingHologram.price())
                        && vendingHologram.purpleName(),
                "name=" + vendingHologram.name() + " price=" + vendingHologram.price());
        final ComponentHologramText.Hologram armorHologram = ComponentHologramText.hologram(
                ComponentType.ARMOR_SHOP, "Armor Shop", "", "", 0L, null, 0, 1, false);
        check(lines, counts, "m4.hologram.armor_shop_first_tier",
                "Leather Armor".equals(armorHologram.name())
                        && "500 Gold".equals(armorHologram.price()),
                "name=" + armorHologram.name() + " price=" + armorHologram.price());
        final ComponentHologramText.Hologram rifleHologram = ComponentHologramText.hologram(
                ComponentType.WEAPON_SHOP, "Rifle", "", "rifle", 500L, null, 0, 1, false);
        check(lines, counts, "m4.hologram.weapon_shop_rifle_price",
                "Rifle".equals(rifleHologram.name()) && "500 Gold".equals(rifleHologram.price()),
                "name=" + rifleHologram.name() + " price=" + rifleHologram.price());
        final ComponentHologramText.Hologram rifleOwnedHologram = ComponentHologramText.hologram(
                ComponentType.WEAPON_SHOP, "Rifle", "", "rifle", 500L, null, 0, 1, true);
        check(lines, counts, "m4.hologram.weapon_shop_rifle_owned",
                "Rifle".equals(rifleOwnedHologram.name())
                        && "Refill Ammo 400 Gold".equals(rifleOwnedHologram.price()),
                "name=" + rifleOwnedHologram.name() + " price=" + rifleOwnedHologram.price());
        // 2026-12-20 screenshot fidelity: round / game-over banners and the
        // original five-line window-repair chat (C-4). Pure text only.
        check(lines, counts, "map.text.round_title",
                "ROUND 5".equals(MapInterfaceText.roundTitle(5, "en"))
                        && "第5回合".equals(MapInterfaceText.roundTitle(5, "zh")),
                "en=" + MapInterfaceText.roundTitle(5, "en")
                        + " zh=" + MapInterfaceText.roundTitle(5, "zh"));
        check(lines, counts, "map.text.game_over",
                "GAME OVER!".equals(MapInterfaceText.gameOverTitle("en"))
                        && "游戏结束！".equals(MapInterfaceText.gameOverTitle("zh"))
                        && "You survived to round 6!".equals(MapInterfaceText.gameOverSubtitle(6, "en"))
                        && "你坚持到了第6回合！".equals(MapInterfaceText.gameOverSubtitle(6, "zh")),
                "en=" + MapInterfaceText.gameOverTitle("en") + " / "
                        + MapInterfaceText.gameOverSubtitle(6, "en") + "; zh="
                        + MapInterfaceText.gameOverTitle("zh") + " / "
                        + MapInterfaceText.gameOverSubtitle(6, "zh"));
        check(lines, counts, "map.text.repair_five_lines",
                "Repairing windows. Keep holding SNEAK to continue repairing."
                        .equals(MapInterfaceText.REPAIRING)
                        && "Stopped repairing. Stay within range of the window to repair it!"
                        .equals(MapInterfaceText.REPAIR_STOPPED_OUT_OF_RANGE)
                        && "Stopped repairing. Hold SNEAK to continue repairing!"
                        .equals(MapInterfaceText.REPAIR_STOPPED_SNEAK)
                        && "You have fully repaired this window!"
                        .equals(MapInterfaceText.WINDOW_FULLY_REPAIRED)
                        && "You can't repair windows while enemies are nearby!"
                        .equals(MapInterfaceText.REPAIR_BLOCKED_BY_ENEMIES),
                "five repair chat lines exact + non-empty");
        // 2026-12-20 feedback: active timed power-ups merge into ONE bossbar per
        // player — "Double Gold, Insta Kill - 6.6s" — names in their theme
        // colours, green 0.1 s countdown, PINK bar. The shared number follows
        // the user's clarification "激活道具上方的时间会优先展示最长的":
        // the LONGEST remaining (latest-expiring) active buff, with progress
        // using that same buff's full duration. Pure snapshot checks.
        check(lines, counts, "powerup.bossbar.none_without_session",
                io.github.zombiesaa.hud.HudManager.powerUpBarView(null, 0L) == null,
                "null session -> no bar");
        final GamePlayer barPlayer = new GamePlayer(java.util.UUID.randomUUID(), "BossBarSelftest");
        final GameSession barSession = new GameSession("aa_bossbar_selftest", barPlayer);
        check(lines, counts, "powerup.bossbar.none_when_idle",
                io.github.zombiesaa.hud.HudManager.powerUpBarView(barSession, 0L) == null,
                "no active timed power-up -> no bar");
        barSession.markRunning();
        final long barT0 = 1_000_000L;
        barSession.activatePowerUp(io.github.zombiesaa.core.content.PowerUpType.DOUBLE_GOLD, barT0);
        barSession.activatePowerUp(io.github.zombiesaa.core.content.PowerUpType.INSTA_KILL, barT0 + 1_000L);
        barSession.activatePowerUp(io.github.zombiesaa.core.content.PowerUpType.SHOPPING_SPREE, barT0 + 2_000L);
        final long barNow = barT0 + 4_400L;
        final io.github.zombiesaa.hud.HudManager.PowerUpBarView barView =
                io.github.zombiesaa.hud.HudManager.powerUpBarView(barSession, barNow);
        final net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer plainSerializer =
                net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        final String barPlain = barView == null ? "<null>" : plainSerializer.serialize(barView.title());
        check(lines, counts, "powerup.bossbar.screenshot_title",
                "Double Gold, Insta Kill - 6.6s".equals(plainSerializer.serialize(
                        io.github.zombiesaa.hud.HudManager.powerUpBarTitle(
                                java.util.List.of(io.github.zombiesaa.core.content.PowerUpType.INSTA_KILL,
                                        io.github.zombiesaa.core.content.PowerUpType.DOUBLE_GOLD), 6_600L))),
                "title(Double Gold + Insta Kill, 6.6s) = Double Gold, Insta Kill - 6.6s");
        check(lines, counts, "powerup.bossbar.merged_title",
                "Double Gold, Insta Kill, Shopping Spree - 25.6s".equals(barPlain),
                "title=" + barPlain);
        check(lines, counts, "powerup.bossbar.longest_remaining_progress",
                barView != null && Math.abs(barView.progress() - (25_600f / 30_000f)) < 0.0005f,
                "progress=" + (barView == null ? "null" : barView.progress())
                        + " (longest = Double Gold 25.6 s / 30 s)");
        if (barView != null) {
            final List<Component> parts = barView.title().children();
            final boolean coloursOk = parts.size() == 6
                    && parts.get(0) instanceof net.kyori.adventure.text.TextComponent gold
                    && "Double Gold".equals(gold.content()) && NamedTextColor.GOLD.equals(gold.color())
                    && parts.get(2) instanceof net.kyori.adventure.text.TextComponent red
                    && "Insta Kill".equals(red.content()) && NamedTextColor.RED.equals(red.color())
                    && parts.get(4) instanceof net.kyori.adventure.text.TextComponent purple
                    && "Shopping Spree".equals(purple.content())
                    && NamedTextColor.DARK_PURPLE.equals(purple.color())
                    && parts.get(5) instanceof net.kyori.adventure.text.TextComponent suffix
                    && " - 25.6s".equals(suffix.content()) && NamedTextColor.GREEN.equals(suffix.color());
            check(lines, counts, "powerup.bossbar.theme_colours", coloursOk,
                    "parts=" + parts);
        } else {
            check(lines, counts, "powerup.bossbar.theme_colours", false, "no bar view");
        }
        // When the shorter buff expires the longest remaining one still drives
        // the single number and the bar's progress follows that buff's duration.
        final io.github.zombiesaa.hud.HudManager.PowerUpBarView afterInsta =
                io.github.zombiesaa.hud.HudManager.powerUpBarView(barSession, barT0 + 11_000L);
        final String afterPlain = afterInsta == null ? "<null>" : plainSerializer.serialize(afterInsta.title());
        check(lines, counts, "powerup.bossbar.longest_after_short_expiry",
                "Double Gold, Shopping Spree - 19.0s".equals(afterPlain)
                        && afterInsta != null && Math.abs(afterInsta.progress() - (19_000f / 30_000f)) < 0.0005f,
                "title=" + afterPlain + " progress=" + (afterInsta == null ? "null" : afterInsta.progress()));
        check(lines, counts, "powerup.bossbar.hidden_when_all_expired",
                io.github.zombiesaa.hud.HudManager.powerUpBarView(barSession, barT0 + 30_001L) == null,
                "all deadlines passed -> no bar");
        // Instant-only power-ups never create a bar (Max Ammo / Carpenter / Bonus Gold).
        final GameSession instantSession = new GameSession("aa_bossbar_instant",
                new GamePlayer(java.util.UUID.randomUUID(), "InstantSelftest"));
        instantSession.markRunning();
        instantSession.activatePowerUp(io.github.zombiesaa.core.content.PowerUpType.MAX_AMMO, barT0);
        check(lines, counts, "powerup.bossbar.instant_only_no_bar",
                io.github.zombiesaa.hud.HudManager.powerUpBarView(instantSession, barT0 + 100L) == null,
                "MAX_AMMO alone must not create a bar");
        // 0.1 s precision, rounded UP so an active buff never shows 0.0s.
        check(lines, counts, "powerup.bossbar.tenths_rounding",
                "6.6".equals(io.github.zombiesaa.hud.HudManager.formatPowerUpSeconds(6_600L))
                        && "6.6".equals(io.github.zombiesaa.hud.HudManager.formatPowerUpSeconds(6_543L))
                        && "6.7".equals(io.github.zombiesaa.hud.HudManager.formatPowerUpSeconds(6_601L))
                        && "0.1".equals(io.github.zombiesaa.hud.HudManager.formatPowerUpSeconds(1L))
                        && "10.0".equals(io.github.zombiesaa.hud.HudManager.formatPowerUpSeconds(10_000L))
                        && "0.0".equals(io.github.zombiesaa.hud.HudManager.formatPowerUpSeconds(0L)),
                "6.6/6.6/6.7/0.1/10.0/0.0");
        // 2026-12-20 feedback: 30 s opening intro / waiting lobby, bilingual
        // per player client language (English + Simplified-Chinese screenshots).
        check(lines, counts, "intro.titles",
                "Zombies".equals(GameIntroText.title(GameIntroText.EN))
                        && "僵尸末日".equals(GameIntroText.title(GameIntroText.ZH)),
                "en=" + GameIntroText.title(GameIntroText.EN) + " zh=" + GameIntroText.title(GameIntroText.ZH));
        // 2026-12-20 09:xx feedback: the intro title exists for about 4 s only
        // (500 ms fade-in / 3000 ms stay / 500 ms fade-out), not the whole 30 s
        // countdown; countdowns shorter than 4 s cap the title to the remaining time.
        final GameIntroText.TitleTiming introTiming = GameIntroText.introTitleTiming(30);
        check(lines, counts, "intro.title.timing_4s",
                introTiming.fadeInMillis() == 500L && introTiming.stayMillis() == 3000L
                        && introTiming.fadeOutMillis() == 500L && introTiming.totalMillis() == 4000L
                        && GameIntroText.introTitleTiming(2).totalMillis() == 2000L,
                "30s -> 500/3000/500 = 4000 ms; 2s -> capped 2000 ms");
        // 2026-12-20 09:23 user correction (final): THREE quotes, strictly paired
        // (only the Your nightmare comes true. / 害怕吧。 pair was removed):
        // Be afraid. = 你的梦魇将会化为现实。/ revenge = 堕落之人... / 3rd = 你最该害怕的是什么？...
        check(lines, counts, "intro.quotes.three_and_aligned",
                GameIntroText.quoteCount() == 3
                        && "Be afraid.".equals(GameIntroText.quoteFor(GameIntroText.EN, 0))
                        && "你的梦魇将会化为现实。".equals(GameIntroText.quoteFor(GameIntroText.ZH, 0))
                        && "The fallen have come back for their revenge.".equals(
                                GameIntroText.quoteFor(GameIntroText.EN, 1))
                        && "堕落之人就此回归，不为别的，只为了报仇。".equals(
                                GameIntroText.quoteFor(GameIntroText.ZH, 1))
                        && "What should you be most afraid of? The dead... or the living?".equals(
                                GameIntroText.quoteFor(GameIntroText.EN, 2))
                        && "你最该害怕的是什么？是死者……还是生者？".equals(
                                GameIntroText.quoteFor(GameIntroText.ZH, 2)),
                "quoteCount=" + GameIntroText.quoteCount());
        check(lines, counts, "intro.locale.zh_vs_en",
                GameIntroText.ZH.equals(GameIntroText.languageFor(java.util.Locale.SIMPLIFIED_CHINESE))
                        && GameIntroText.EN.equals(GameIntroText.languageFor(java.util.Locale.US))
                        && GameIntroText.EN.equals(GameIntroText.languageFor(null)),
                "zh_CN->zh, en_US->en, null->en");
        final List<String> lobbyEn = GameIntroText.waitingLobbyBodyLines(
                GameIntroText.EN, "12/19/26", "aa", "Alien Arcadium", 4, 4, 17);
        final List<String> lobbyZh = GameIntroText.waitingLobbyBodyLines(
                GameIntroText.ZH, "12/19/26", "aa", "Alien Arcadium", 1, 4, 20);
        check(lines, counts, "intro.lobby.en_rows",
                lobbyEn.size() == 6
                        && "Map: Alien Arcadium".equals(lobbyEn.get(2).replaceAll("\u00a7.", ""))
                        && "Players: 4/4".equals(lobbyEn.get(3).replaceAll("\u00a7.", ""))
                        && "Starting in 17s".equals(lobbyEn.get(5).replaceAll("\u00a7.", ""))
                        && lobbyEn.stream().noneMatch(row -> row.contains("hypixel.net")),
                "en=" + lobbyEn);
        check(lines, counts, "intro.lobby.zh_rows",
                lobbyZh.size() == 6
                        && "地图: 外星游乐园".equals(lobbyZh.get(2).replaceAll("\u00a7.", ""))
                        && "玩家: 1/4".equals(lobbyZh.get(3).replaceAll("\u00a7.", ""))
                        && "即将开始: 20秒".equals(lobbyZh.get(5).replaceAll("\u00a7.", ""))
                        && lobbyZh.stream().noneMatch(row -> row.contains("hypixel.net")),
                "zh=" + lobbyZh);
        final net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer introPlain =
                net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        final Component introEn = io.github.zombiesaa.hud.HudManager.introBossBarTitle(GameIntroText.EN);
        final Component introZh = io.github.zombiesaa.hud.HudManager.introBossBarTitle(GameIntroText.ZH);
        check(lines, counts, "intro.bossbar.bilingual_titles",
                "Playing ZOMBIES".equals(introPlain.serialize(introEn))
                        && "体验僵尸末日".equals(introPlain.serialize(introZh)),
                "en=" + introPlain.serialize(introEn) + " zh=" + introPlain.serialize(introZh));
        // 2026-12-20 09:34 feedback + 10:04 correction "将15s的挡位删掉": chat
        // countdown only at 20 and 10 once each (the 15 s slot is removed) and
        // then 5,4,3,2,1 every second — 7 lines for the default 30 s intro
        // (the old unconditional 30 s line is gone; 15 is silent); a 15 s
        // countdown starts silent and still announces 10 then 5..1 (6 lines);
        // a 10 s countdown announces at 10 immediately then 5..1 (6 lines).
        // The sentence itself is unchanged.
        final List<Integer> announce30 = GameIntroText.countdownAnnouncementSchedule(30);
        final List<Integer> announce15 = GameIntroText.countdownAnnouncementSchedule(15);
        final List<Integer> announce10 = GameIntroText.countdownAnnouncementSchedule(10);
        check(lines, counts, "intro.chat.countdown_announcements",
                announce30.equals(List.of(20, 10, 5, 4, 3, 2, 1))
                        && announce30.size() == 7
                        && announce15.equals(List.of(10, 5, 4, 3, 2, 1))
                        && announce10.equals(List.of(10, 5, 4, 3, 2, 1))
                        && GameIntroText.countdownAnnouncementSchedule(60).equals(
                                List.of(20, 10, 5, 4, 3, 2, 1))
                        && !GameIntroText.isCountdownAnnouncementSecond(30)
                        && !GameIntroText.isCountdownAnnouncementSecond(15)
                        && !GameIntroText.isCountdownAnnouncementSecond(6)
                        && GameIntroText.isCountdownAnnouncementSecond(20)
                        && GameIntroText.isCountdownAnnouncementSecond(10)
                        && GameIntroText.isCountdownAnnouncementSecond(5)
                        && GameIntroText.isCountdownAnnouncementSecond(1)
                        && !GameIntroText.isCountdownAnnouncementSecond(0)
                        && "The game starts in 20 seconds!".equals(
                                GameIntroText.startBroadcast(GameIntroText.EN, 20))
                        && "游戏将在5秒后开始！".equals(
                                GameIntroText.startBroadcast(GameIntroText.ZH, 5)),
                "30s -> " + announce30 + " (7 lines); 15s -> " + announce15
                        + " (6 lines, 15 silent); 10s -> " + announce10 + " (6 lines)");
        // 2026-12-20 09:23 user feedback: the BLOCK_NOTE_BLOCK_HAT countdown tick
        // sounds ONLY in the final 5 seconds (5,4,3,2,1); 30..6 and 0 are silent.
        check(lines, counts, "intro.sound.last_five_seconds_only",
                !GameIntroText.isCountdownTickSoundSecond(30)
                        && !GameIntroText.isCountdownTickSoundSecond(6)
                        && GameIntroText.isCountdownTickSoundSecond(5)
                        && GameIntroText.isCountdownTickSoundSecond(4)
                        && GameIntroText.isCountdownTickSoundSecond(3)
                        && GameIntroText.isCountdownTickSoundSecond(2)
                        && GameIntroText.isCountdownTickSoundSecond(1)
                        && !GameIntroText.isCountdownTickSoundSecond(0)
                        && !GameIntroText.isCountdownTickSoundSecond(-1),
                "HAT sound seconds = {5,4,3,2,1} only");
        // Regression guard for the 2026-12-19 double-registration bug: every
        // M4Runtime @EventHandler must be registered exactly ONCE, otherwise
        // power-up pickups / menu clicks / lucky-chest claims run twice (the
        // picked-up power-up printed its chat message twice).
        int m4PickupListeners = 0;
        for (final org.bukkit.plugin.RegisteredListener registered
                : org.bukkit.event.entity.EntityPickupItemEvent.getHandlerList()
                        .getRegisteredListeners()) {
            if (registered.getListener() instanceof io.github.zombiesaa.components.M4Runtime) {
                m4PickupListeners++;
            }
        }
        check(lines, counts, "m4.event_registration.single", m4PickupListeners == 1,
                "m4_pickup_listeners=" + m4PickupListeners);
        // 2026-12-19 feedback: the sidebar's first body line shows the area.
        check(lines, counts, "hud.area.four_rooms",
                io.github.zombiesaa.map.AARegions.names().size() == 4,
                "areas=" + io.github.zombiesaa.map.AARegions.names());
        check(lines, counts, "hud.area.spawn_room",
                io.github.zombiesaa.map.AARegions.areaAt(map.spawn().x(), map.spawn().z())
                        .equals(io.github.zombiesaa.map.AARegions.PARK_ENTRANCE),
                "spawn=" + map.spawn().x() + "," + map.spawn().z()
                        + " area=" + io.github.zombiesaa.map.AARegions.areaAt(
                                map.spawn().x(), map.spawn().z()));
        // 2026-12-19 feedback: original hotbar placeholders (3 gun slots + skill slot).
        check(lines, counts, "hud.hotbar.gun_placeholder",
                io.github.zombiesaa.hud.HotbarPlaceholders.gunSlot(2).getType() == Material.LIGHT_GRAY_DYE,
                "type=" + io.github.zombiesaa.hud.HotbarPlaceholders.gunSlot(2).getType());
        check(lines, counts, "hud.hotbar.skill_and_perk_dye",
                io.github.zombiesaa.hud.HotbarPlaceholders.skillSlot().getType() == Material.GRAY_DYE
                        && io.github.zombiesaa.hud.HotbarPlaceholders.perkSlot(1).getType()
                                == Material.GRAY_DYE,
                "skill=" + io.github.zombiesaa.hud.HotbarPlaceholders.skillSlot().getType()
                        + " perk=" + io.github.zombiesaa.hud.HotbarPlaceholders.perkSlot(1).getType());
        // 2026-12-20 14:0x feedback: the equipped skill's hotbar stack count
        // mirrors the remaining cooldown in whole seconds (ceil, clamped 1..64;
        // a ready/negative cooldown shows 1). Pure arithmetic, no Bukkit.
        check(lines, counts, "skill.cooldown_stack_amount",
                io.github.zombiesaa.components.SkillItemFactory.cooldownStackAmount(30_000L) == 30
                        && io.github.zombiesaa.components.SkillItemFactory.cooldownStackAmount(29_999L) == 30
                        && io.github.zombiesaa.components.SkillItemFactory.cooldownStackAmount(21_001L) == 22
                        && io.github.zombiesaa.components.SkillItemFactory.cooldownStackAmount(1_000L) == 1
                        && io.github.zombiesaa.components.SkillItemFactory.cooldownStackAmount(0L) == 1
                        && io.github.zombiesaa.components.SkillItemFactory.cooldownStackAmount(-1L) == 1
                        && io.github.zombiesaa.components.SkillItemFactory.cooldownStackAmount(64_000L) == 64,
                "30000->30 29999->30 21001->22 1000->1 0->1 -1->1 64000->64");
        int validPool = 0;
        for (final String token : map.luckyChestPool()) {
            try {
                io.github.zombiesaa.core.content.LuckyReward.parse(token);
                validPool++;
            } catch (final RuntimeException ignored) {
                // counted as invalid below
            }
        }
        check(lines, counts, "m4.lucky_chest.pool_valid",
                !map.luckyChestPool().isEmpty() && validPool == map.luckyChestPool().size(),
                "valid=" + validPool + "/" + map.luckyChestPool().size());
        // 2026-12-20 task-43: Lucky Chest floating display geometry (pure, no
        // Bukkit entities). The chest body anchor 72.15 is legacy/virtual only
        // (2026-12-20 14:0x removed the BlockDisplay body and its spin); the
        // reward item stays at 72.9 with three text lines 73.8 / 74.08 / 74.36
        // for a y=71 double chest; double-chest centre
        // (-24,71,32)+(-23,71,32) -> x=-23.0, z=32.5.
        final List<BlockPos> luckyTriggers = List.of(
                new BlockPos(-24, 71, 32), new BlockPos(-23, 71, 32));
        final double luckyLine0 = io.github.zombiesaa.components.LuckyChestDisplayRules
                .rollLineY(71.0, 0);
        final double luckyLine1 = io.github.zombiesaa.components.LuckyChestDisplayRules
                .rollLineY(71.0, 1);
        final double luckyLine2 = io.github.zombiesaa.components.LuckyChestDisplayRules
                .rollLineY(71.0, 2);
        final boolean luckyLayoutOk =
                Math.abs(luckyLine0 - 73.8) < 1e-9
                        && Math.abs(luckyLine1 - 74.08) < 1e-9
                        && Math.abs(luckyLine2 - 74.36) < 1e-9
                        && luckyLine1 > luckyLine0 && luckyLine2 > luckyLine1
                        && Math.abs((luckyLine1 - luckyLine0) - 0.28) < 1e-9
                        && Math.abs((luckyLine2 - luckyLine1) - 0.28) < 1e-9
                        && Math.abs(io.github.zombiesaa.components.LuckyChestDisplayRules
                                .floatingChestY(71.0) - 72.15) < 1e-9
                        && Math.abs(io.github.zombiesaa.components.LuckyChestDisplayRules
                                .floatingItemY(71.0) - 72.9) < 1e-9
                        && Math.abs(io.github.zombiesaa.components.LuckyChestDisplayRules
                                .ITEM_ABOVE_FLOATING_CHEST - 0.75) < 1e-9
                        && io.github.zombiesaa.components.LuckyChestDisplayRules
                                .CHEST_SPIN_DEGREES_PER_TICK == 0.0
                        && io.github.zombiesaa.components.LuckyChestDisplayRules
                                .EXPIRY_CLOSE_PITCH > 0.5f
                        && io.github.zombiesaa.components.LuckyChestDisplayRules
                                .EXPIRY_CLOSE_PITCH <= 2.0f
                        && Math.abs(io.github.zombiesaa.components.LuckyChestDisplayRules
                                .averageCenterX(luckyTriggers) - (-23.0)) < 1e-9
                        && Math.abs(io.github.zombiesaa.components.LuckyChestDisplayRules
                                .averageCenterZ(luckyTriggers) - 32.5) < 1e-9;
        check(lines, counts, "lucky.display.layout", luckyLayoutOk,
                "chest=" + io.github.zombiesaa.components.LuckyChestDisplayRules.floatingChestY(71.0)
                        + " item=" + io.github.zombiesaa.components.LuckyChestDisplayRules.floatingItemY(71.0)
                        + " lines=" + luckyLine0 + "/" + luckyLine1 + "/" + luckyLine2
                        + " spacing=0.28 spin="
                        + io.github.zombiesaa.components.LuckyChestDisplayRules.CHEST_SPIN_DEGREES_PER_TICK
                        + " center=" + io.github.zombiesaa.components.LuckyChestDisplayRules
                                .averageCenterX(luckyTriggers)
                        + "," + io.github.zombiesaa.components.LuckyChestDisplayRules
                                .averageCenterZ(luckyTriggers)
                        + " (no chest body, no spin)");
        // 2026-12-22 user ruling: PowerUps float one block above the floor,
        // with a separate title line 0.8 blocks above the item.
        check(lines, counts, "powerup.display.ground_rest",
                Math.abs(PowerUpDisplayRules.itemY(70.0) - 71.0) < 1e-9
                        && Math.abs(PowerUpDisplayRules.titleY(70.0) - 71.8) < 1e-9
                        && Math.abs(PowerUpDisplayRules.TITLE_ABOVE_ITEM - 0.8) < 1e-9,
                "itemY(70)=" + PowerUpDisplayRules.itemY(70.0)
                        + " titleY(70)=" + PowerUpDisplayRules.titleY(70.0));
        check(lines, counts, "powerup.display.pickup_range",
                PowerUpDisplayRules.isWithinPickupRange(0.0, 71.0, 0.0, 0.0, 70.0, 0.0)
                        && !PowerUpDisplayRules.isWithinPickupRange(0.0, 71.0, 0.0, 2.0, 70.0, 0.0),
                "player on the floor can claim the ground-level item; horizontal 2.0 blocks rejected");

        // ---- 2026-12-20 15:0x batch: Lucky Chest merged display layout --------
        // The chest now reuses MapRuntime's static name/price marker lines and
        // moves the reward item down to the chest mouth (y=71 -> 71.9). The
        // legacy lucky.display.layout above still covers the retained old
        // helpers; this check locks the actual merged runtime geometry.
        // 2026-12-20 15:34 user feedback ("Lucky Chest全息字给y提升1就完美了
        // (默认和抽奖状态都提)"): the whole hologram text stack is lifted by
        // HOLOGRAM_TEXT_LIFT (1.0) while the floating reward item stays at
        // 71.9. Vertical order bottom-to-top (chest block y=71):
        //   floating item 71.9 < item name line 72.72 < rolling-state price
        //   line 73.0 < static name 73.25 < claim text 73.53.
        // So the hovered item now sits below every hologram text line.
        final double mergedRollingItemY = io.github.zombiesaa.components.LuckyChestDisplayRules
                .rollingItemY(71.0);
        final double mergedRollItemLineY = io.github.zombiesaa.components.LuckyChestDisplayRules
                .rollItemLineY(71.0);
        final double mergedStaticPriceY = io.github.zombiesaa.components.LuckyChestDisplayRules
                .staticPriceY(71.0);
        final double mergedStaticNameY = io.github.zombiesaa.components.LuckyChestDisplayRules
                .staticNameY(71.0);
        final double mergedClaimTextY = io.github.zombiesaa.components.LuckyChestDisplayRules
                .claimTextY(71.0);
        final boolean mergedLuckyLayoutOk =
                Math.abs(mergedRollingItemY - 71.9) < 1e-9
                        && Math.abs(mergedRollItemLineY - 72.72) < 1e-9
                        && Math.abs(mergedStaticPriceY - 73.0) < 1e-9
                        && Math.abs(mergedStaticNameY - 73.25) < 1e-9
                        && Math.abs(mergedClaimTextY - 73.53) < 1e-9
                        && Math.abs((mergedStaticPriceY - mergedRollItemLineY) - 0.28) < 1e-9
                        && Math.abs((mergedStaticNameY - mergedStaticPriceY) - 0.25) < 1e-9
                        && Math.abs((mergedClaimTextY - mergedStaticNameY) - 0.28) < 1e-9
                        && mergedRollingItemY < mergedRollItemLineY
                        && mergedRollItemLineY < mergedStaticPriceY
                        && mergedStaticPriceY < mergedStaticNameY
                        && mergedStaticNameY < mergedClaimTextY
                        && Math.abs(mergedRollingItemY
                                - (io.github.zombiesaa.components.LuckyChestDisplayRules
                                        .floatingItemY(71.0) - 1.0)) < 1e-9
                        && io.github.zombiesaa.components.LuckyChestDisplayRules
                                .ROLL_ITEM_ABOVE_CHEST == 0.9
                        && io.github.zombiesaa.components.LuckyChestDisplayRules
                                .STATIC_PRICE_ABOVE_CHEST == 1.0
                        && io.github.zombiesaa.components.LuckyChestDisplayRules
                                .STATIC_NAME_ABOVE_CHEST == 1.25
                        && io.github.zombiesaa.components.LuckyChestDisplayRules
                                .ROLL_ITEM_LINE_BELOW_PRICE == 0.28
                        && io.github.zombiesaa.components.LuckyChestDisplayRules
                                .CLAIM_TEXT_ABOVE_NAME == 0.28
                        && io.github.zombiesaa.components.LuckyChestDisplayRules
                                .HOLOGRAM_TEXT_LIFT == 1.0;
        check(lines, counts, "lucky.display.merged_layout", mergedLuckyLayoutOk,
                "rollingItemY=" + mergedRollingItemY + " rollItemLineY=" + mergedRollItemLineY
                        + " staticPriceY=" + mergedStaticPriceY + " staticNameY=" + mergedStaticNameY
                        + " claimTextY=" + mergedClaimTextY
                        + " gaps=" + (mergedStaticPriceY - mergedRollItemLineY) + "/"
                        + (mergedStaticNameY - mergedStaticPriceY) + "/"
                        + (mergedClaimTextY - mergedStaticNameY));

        // ---- 2026-12-21 task-25: vending range = legacy front box ∪ touch rule ----
        // The 17:2x task-46 touch-only rule made old front-band players feel the
        // machine was “点不动了 / 直接不给买了” (2026-12-21 09:30 + 11:05 feedback).
        // The rule is now the UNION of the legacy 15:4x front body-box (restored
        // verbatim from a1f0308: front = pz-(maxZ+0.5) ∈ (-0.25, 1.5],
        // px ∈ [13, 17], |py-72| ≤ 1.0) and the 17:2x touch test (player hitbox
        // [px±0.3] × [py, py+1.8] × [pz±0.3] within 0.25 of any of the 29 marked
        // blocks on every axis). Every old front position and every touching
        // side/back/corner/top position passes; positions outside both fail;
        // the machine stays exact-trigger-only (radius 0).
        final ComponentDefinition vendingOnMap = map.component("real_perk_vending_bumper").orElse(null);
        final List<BlockPos> vendingBody = vendingOnMap == null ? List.of() : vendingOnMap.allTriggers();
        final boolean vendingLegacyFrontOk =
                io.github.zombiesaa.map.VendingInteractionRules.VENDING_INTERACTION_RANGE == 1.5
                        && io.github.zombiesaa.map.VendingInteractionRules.VENDING_FRONT_MARGIN == 0.25
                        && io.github.zombiesaa.map.VendingInteractionRules.VENDING_VERTICAL_TOLERANCE == 1.0
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -5.0)       // legacy front 1.5 inclusive (gap 0.7 to face)
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -5.4)       // old box accepts front 1.1 (touch gap 0.3)
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFrontBox(
                                vendingBody, 14.5, 72.0, -5.4)
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 13.0, 72.0, -5.0)       // x footprint left edge
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 17.0, 72.0, -5.0)       // x footprint right edge
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 16.5, 72.0, -5.5)       // right half at legacy front 1.0
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 71.0, -5.2)       // py 71 within vertical tolerance
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 73.0, -5.0)       // py 73 within vertical tolerance
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -6.4)       // inside the legacy front margin
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -4.9)       // front 1.6 / touch gap 0.8 -> neither
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 12.9, 72.0, -5.2)       // outside x footprint / touch gap 0.8
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 70.9, -5.2)       // outside vertical tolerance / touch gap 0.5
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 73.1, -5.2);      // outside vertical tolerance / touch gap 0.5
        check(lines, counts, "vending.legacy_front_band", vendingLegacyFrontOk,
                "range=1.5 margin=0.25 vTol=1.0; legacy front 1.5/1.1/0.9 + x13/x17 + py71/py73 pass; "
                        + "front 1.6, x12.9, py70.9/73.1 outside both");
        final boolean vendingTouchOk =
                vendingBody.size() == 29
                        && vendingBody.get(0).equals(new BlockPos(14, 72, -7))
                        // front: hugging the oak_button face + the adjacent block centre
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -5.7)       // hugging the face (gap 0)
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -5.5)       // adjacent front block centre (gap 0.2)
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 16.5, 72.0, -6.5)       // right half, in the z=-7 recess (gap 0.2)
                        // sides: touching the x=14 / x=16 columns from outside
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 13.5, 72.0, -7.5)       // left side (gap 0.2)
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 17.5, 72.0, -7.5)       // right side (gap 0.2)
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 12.5, 74.0, -7.5)       // left protrusion block (13,74,-8) one floor up
                        // back and corners
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -9.5)       // directly behind (gap 0.2)
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 17.5, 72.0, -9.5)       // back-right corner (0.2 on X and Z)
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 13.5, 72.0, -9.5)       // back-left corner
                        // vertical: the 1.8-block hitbox spans several marked layers
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 74.5, -5.5)       // in front of the upper (14,74,-7) block
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 15.5, 77.0, -7.5)       // standing on the top marked blocks (y=76)
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 15.5, 77.2, -7.5)       // 0.2 above the roof, within tolerance
                        // clearly too far / not touching any marked block
                        && !io.github.zombiesaa.map.VendingInteractionRules.isTouching(
                                vendingBody, 14.5, 72.0, -5.4)       // touch alone rejects front gap 0.3
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -5.4)       // ... union accepts it via the legacy box
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFrontBox(
                                vendingBody, 17.5, 72.0, -7.5)       // legacy box alone rejects the side
                        && io.github.zombiesaa.map.VendingInteractionRules.isTouching(
                                vendingBody, 17.5, 72.0, -7.5)       // touch accepts the side
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 17.6, 72.0, -7.5)       // side gap 0.3 outside both
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -4.9)       // 0.8 in front of the face
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -4.5)       // 1.2 in front of the face
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 18.0, 72.0, -7.5)       // right, gap 0.7 (one block away)
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 18.5, 72.0, -7.5)       // right, gap 1.2
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -10.0)      // back, gap 0.7
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 72.0, -10.5)      // back, gap 1.2
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 15.5, 77.6, -7.5)       // 0.6 above the roof
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 18.5, 72.0, -9.5)       // diagonal far corner
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 76.4, -5.5)       // too high in front
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                (List<BlockPos>) null, 14.5, 72.0, -5.5)
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                List.of(), 14.5, 72.0, -5.5)
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, Double.NaN, 72.0, -5.5)
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, Double.POSITIVE_INFINITY, 72.0, -5.5)
                        && io.github.zombiesaa.map.VendingInteractionRules
                                .PLAYER_HITBOX_HALF_WIDTH == 0.3
                        && io.github.zombiesaa.map.VendingInteractionRules
                                .PLAYER_HITBOX_HEIGHT == 1.8
                        && io.github.zombiesaa.map.VendingInteractionRules
                                .VENDING_TOUCH_TOLERANCE == 0.25;
        check(lines, counts, "vending.union_rule", vendingTouchOk,
                "body=" + vendingBody.size()
                        + " frontHug=true frontAdj=true rightRecess=true left=true right=true"
                        + " back=true corners=true top=true touchGap0.3=false(but legacy=true)"
                        + " sideGap0.3=false farFront=false"
                        + " sideGap0.7=false backGap0.7=false roof0.6=false nan=false inf=false"
                        + " hitbox=0.3x1.8 tolerance=0.25");

        // 2026-12-21 22:24 user: “售货机打不开” / “售货机的完整方块我都标记了 让这些
        // 方块都可以被右键交互并打开贩卖机窗口”. The click gate is now
        // position-independent for every one of the 29 marked blocks: the old
        // front-box / touch rule would reject a player standing below / farther
        // away (e.g. feet y=66), yet the click on a marked block must open the
        // menu (the client's own reach limits which blocks can be clicked).
        // Only the actionbar prompt keeps a 6-block proximity radius.
        final boolean vendingClickAnyBlockOk =
                io.github.zombiesaa.map.VendingInteractionRules.VENDING_HINT_RANGE == 6.0
                        && io.github.zombiesaa.map.VendingInteractionRules.isClickable(vendingOnMap)
                        && !io.github.zombiesaa.map.VendingInteractionRules.isClickable(null)
                        && vendingBody.size() == 29
                        // old rule would reject this far-below standing position...
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingBody, 14.5, 66.0, -5.5)
                        // ...but the new click gate is not tied to the position
                        && io.github.zombiesaa.map.VendingInteractionRules.isClickable(vendingOnMap)
                        // prompt proximity: near the machine front / below it, not across the map
                        && io.github.zombiesaa.map.VendingInteractionRules.isNearAnyTrigger(
                                vendingOnMap, 14.5, 72.0, -5.5,
                                io.github.zombiesaa.map.VendingInteractionRules.VENDING_HINT_RANGE)
                        && io.github.zombiesaa.map.VendingInteractionRules.isNearAnyTrigger(
                                vendingOnMap, 14.5, 66.0, -6.5,
                                io.github.zombiesaa.map.VendingInteractionRules.VENDING_HINT_RANGE)
                        && !io.github.zombiesaa.map.VendingInteractionRules.isNearAnyTrigger(
                                vendingOnMap, 0.5, 72.0, 12.5,
                                io.github.zombiesaa.map.VendingInteractionRules.VENDING_HINT_RANGE)
                        && !io.github.zombiesaa.map.VendingInteractionRules.isNearAnyTrigger(
                                vendingOnMap, 14.5, 72.0, -5.5, 0.0)
                        && !io.github.zombiesaa.map.VendingInteractionRules.isNearAnyTrigger(
                                vendingOnMap, Double.NaN, 72.0, -5.5, 6.0);
        check(lines, counts, "vending.click_any_block", vendingClickAnyBlockOk,
                "29 marked blocks: click gate position-independent (old rule rejects far-below,"
                        + " new gate accepts); prompt near (6.0) true front/below, false far/NaN");

        // 2026-12-21 23:3x regression: the shared click gate also runs for every
        // non-vending component (weapon shops / rifle / shotgun, Ultimate
        // Machine, Lucky Chest, ammo refill ...). Batch 6 returned
        // isClickable(component) directly from it, rejecting all non-vending
        // clicks ("霰弹枪和步枪当前都无法购买了").
        final boolean vendingSharedGateOk =
                io.github.zombiesaa.map.VendingInteractionRules.allowsComponentClick(vendingOnMap)
                        && io.github.zombiesaa.map.VendingInteractionRules.allowsComponentClick(
                                map.component("real_rifle_shop_parkentrance").orElseThrow())
                        && io.github.zombiesaa.map.VendingInteractionRules.allowsComponentClick(
                                map.component("real_shotgun_shop_parkentrance").orElseThrow())
                        && io.github.zombiesaa.map.VendingInteractionRules.allowsComponentClick(
                                map.component("real_ultimate_ferris").orElseThrow())
                        && io.github.zombiesaa.map.VendingInteractionRules.allowsComponentClick(
                                map.component("real_lucky_chest_coaster").orElseThrow())
                        && io.github.zombiesaa.map.VendingInteractionRules.allowsComponentClick(
                                map.component("real_ammo_refill_parkentrance").orElseThrow())
                        && !io.github.zombiesaa.map.VendingInteractionRules.allowsComponentClick(null);
        check(lines, counts, "vending.shared_click_gate", vendingSharedGateOk,
                "non-vending components (rifle/shotgun shops, ultimate, lucky, ammo refill)"
                        + " still pass the shared click gate; null rejected");

        // Single-block overloads use the same union; the one block at
        // (14,72,-7) makes the legacy box pz in (-6.75, -5.0], px in [14, 15],
        // |py-72| <= 1.0. Touch passes from every side; the old front band and
        // its boundary cases pass via the box; positions outside both fail.
        final boolean vendingSingleOk =
                io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                        14, 72, -7, 14.5, 72.0, -5.5)       // front, gap 0.2
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 14.5, 72.0, -6.7)   // hugging the panel
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 14.5, 72.0, -5.0)   // legacy front 1.5 inclusive
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 14.0, 72.0, -5.0)   // legacy x left edge
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 15.0, 72.0, -5.0)   // legacy x right edge
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 14.5, 71.0, -5.2)   // legacy py 71
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 15.5, 72.0, -6.5)   // right side, gap 0.2
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 13.5, 72.0, -6.5)   // left side, gap 0.2
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 14.5, 72.0, -7.5)   // behind, gap 0.2
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 14.5, 73.0, -6.5)   // standing on top of the block
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 16.0, 72.0, -6.5)   // right, gap 0.7
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 14.5, 72.0, -4.5)   // front, gap 1.2
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 14.5, 72.0, -8.0)   // behind, gap 0.7
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 14.5, 73.6, -6.5)   // 0.6 above the block
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 14.5, 72.0, -4.9)   // legacy front 1.6 / touch gap 0.8
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                14, 72, -7, 15.1, 72.0, -5.0);  // 0.1 outside legacy x footprint
        check(lines, counts, "vending.single_block_compat", vendingSingleOk,
                "front=true hug=true legacyFront1.5=true legacyX14/15=true legacyPy71=true"
                        + " rightSide=true leftSide=true back=true onTop=true"
                        + " sideGap0.7=false frontGap1.2=false backGap0.7=false above0.6=false"
                        + " legacyFront1.6=false legacyX15.1=false");

        final BlockPos vendingTrigger = new BlockPos(14, 72, -7);
        final ComponentDefinition vendingDef = new ComponentDefinition(
                "selftest_vending", ComponentType.PERK_VENDING, "Perk Vending Machine", vendingTrigger,
                "", "", 0L, 0, 0.0, List.of(new BlockPos(16, 72, -8)), false, false, "");
        final ComponentDefinition nonVendingDef = new ComponentDefinition(
                "selftest_ammo", ComponentType.AMMO_REFILL, "Ammo Refill", vendingTrigger,
                "", "", 0L, 0, 0.0, List.of(new BlockPos(16, 72, -8)), false, false, "");
        check(lines, counts, "vending.component_overload",
                io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                        vendingDef, 17.5, 72.0, -7.5)         // right side of the extra trigger (16,72,-8)
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingDef, 16.5, 72.0, -6.5)  // front of the extra trigger
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingDef, 14.5, 72.0, -5.5)  // front of the main trigger
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                nonVendingDef, 17.5, 72.0, -7.5)
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                (ComponentDefinition) null, 14.5, 72.0, -5.5)
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                (BlockPos) null, 14.5, 72.0, -5.5)
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingTrigger, 14.5, 72.0, -8.5)
                        && vendingOnMap != null
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingOnMap, 17.5, 72.0, -7.5)    // real map, right side
                        && io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingOnMap, 14.5, 72.0, -9.5)    // real map, back
                        && !io.github.zombiesaa.map.VendingInteractionRules.isInFront(
                                vendingOnMap, 17.5, 72.0, -5.5),   // real map, diagonal far
                "component allTriggers extraRight=true extraFront=true mainFront=true"
                        + " nonVending=false nullComponent=false nullTrigger=false"
                        + " singleBackGap1.2=false mapRight=true mapBack=true mapDiagFar=false");

        // Exact-only: radius 0 in aa.yml means componentNear never falls back
        // to adjacent unmarked blocks; every marked block resolves via componentAt.
        boolean vendingExactOnly = vendingOnMap != null && vendingOnMap.radius() == 0.0;
        for (final BlockPos trigger : vendingBody) {
            vendingExactOnly &= vendingOnMap.equals(map.componentAt(trigger).orElse(null));
        }
        vendingExactOnly &= map.componentAt(new BlockPos(14, 72, -6)).isEmpty()
                && map.componentAt(new BlockPos(15, 72, -7)).isEmpty()
                && map.componentNear(new BlockPos(14, 72, -6)).isEmpty()
                && map.componentNear(new BlockPos(15, 72, -7)).isEmpty()
                && map.componentNear(new BlockPos(15, 73, -7)).isEmpty()
                && map.componentNear(new BlockPos(14, 72, -7)).isEmpty();
        check(lines, counts, "vending.exact_only", vendingExactOnly,
                "radius=" + (vendingOnMap == null ? "null" : vendingOnMap.radius())
                        + " all29Exact=true adjacentAt=false adjacentNear=false");

        // ---- 2026-12-20 17:2x batch: door-opened banner is a SUBTITLE (task-45) ----
        // The "<player> opened <door>!" line used to be the big title; it is
        // now the subtitle while the big title line stays empty. Chat still
        // gets the same Component and the banner timing is unchanged
        // (500/3000/500 ms = 4 s). Assert the exact component + timing from
        // the same factories broadcastDoorOpened uses.
        final Component doorLine = MapRuntime.doorOpenedMessage("Steve", "Bumper Cars");
        final Component doorExpected = Component.text("Steve", NamedTextColor.AQUA)
                .append(Component.text(" opened ", NamedTextColor.GRAY))
                .append(Component.text("Bumper Cars", NamedTextColor.GREEN, TextDecoration.BOLD))
                .append(Component.text("!", NamedTextColor.GRAY));
        final Title doorBanner = MapRuntime.doorOpenedTitle("Steve", "Bumper Cars");
        final boolean doorBannerOk = doorLine.equals(doorExpected)
                && doorBanner.title().equals(Component.empty())
                && doorBanner.subtitle().equals(doorExpected)
                && Duration.ofMillis(500).equals(doorBanner.times().fadeIn())
                && Duration.ofMillis(3000).equals(doorBanner.times().stay())
                && Duration.ofMillis(500).equals(doorBanner.times().fadeOut())
                && doorBanner.times().fadeIn().plus(doorBanner.times().stay())
                        .plus(doorBanner.times().fadeOut()).equals(Duration.ofSeconds(4));
        check(lines, counts, "door.opened.subtitle_banner", doorBannerOk,
                "titleEmpty=" + doorBanner.title().equals(Component.empty())
                        + " chatMatchesSubtitle=" + doorLine.equals(doorBanner.subtitle())
                        + " timesMs=" + doorBanner.times().fadeIn().toMillis() + "/"
                        + doorBanner.times().stay().toMillis() + "/"
                        + doorBanner.times().fadeOut().toMillis());

        // ---- 2026-12-20 17:2x batch: Ultimate Machine floating ANVIL removed (task-48) ----
        // spawnComponentDisplays() asks componentDisplayIcon(type, weaponId)
        // (pure type table in ComponentDisplayRules): ULTIMATE_MACHINE -> null
        // means no drop Item is spawned or registered. Its name/price
        // hologram text is asserted above (m4.hologram.ultimate_machine) and
        // stays unchanged. Armor Shop and Lucky Chest stay icon-less; every
        // other machine keeps its icon.
        final boolean displayIconsOk =
                MapRuntime.componentDisplayIcon(ComponentType.ULTIMATE_MACHINE, "") == null
                        && MapRuntime.componentDisplayIcon(ComponentType.ARMOR_SHOP, "") == null
                        && MapRuntime.componentDisplayIcon(ComponentType.LUCKY_CHEST, "") == null
                        && MapRuntime.componentDisplayIcon(ComponentType.PERK_MACHINE, "")
                                == Material.ENCHANTED_BOOK
                        && MapRuntime.componentDisplayIcon(ComponentType.PERK_VENDING, "")
                                == Material.ENCHANTED_BOOK
                        && MapRuntime.componentDisplayIcon(ComponentType.TEAM_MACHINE, "")
                                == Material.COMPARATOR
                        && MapRuntime.componentDisplayIcon(ComponentType.POWER_SWITCH, "")
                                == Material.LEVER
                        && MapRuntime.componentDisplayIcon(ComponentType.AMMO_REFILL, "")
                                == Material.PLAYER_HEAD
                        && MapRuntime.componentDisplayIcon(ComponentType.WEAPON_SHOP, "rifle")
                                == WeaponItemFactory.materialFor(WeaponType.RIFLE)
                        && MapRuntime.componentDisplayIcon(ComponentType.WEAPON_SHOP, "no_such_weapon")
                                == Material.CHEST
                        && MapRuntime.componentDisplayIcon(null, "") == null;
        check(lines, counts, "m4.display_icon.ultimate_removed", displayIconsOk,
                "ultimate=null armor=null lucky=null perk=ENCHANTED_BOOK vending=ENCHANTED_BOOK"
                        + " team=COMPARATOR power=LEVER ammo=PLAYER_HEAD rifleShop="
                        + MapRuntime.componentDisplayIcon(ComponentType.WEAPON_SHOP, "rifle")
                        + " unknownWeapon=CHEST");

        // ---- 2026-12-20 15:0x batch: window repair reach 2.0 ------------------
        // AA repair carpet: trigger (-14,71,7); 2.0 horizontal blocks from the
        // trigger centre are inclusive (+Z outside the carpet), 2.1 is not.
        check(lines, counts, "windowrepair.range_2",
                io.github.zombiesaa.map.WindowRepairRules.WINDOW_REPAIR_RANGE == 2.0
                        && io.github.zombiesaa.map.WindowRepairRules.withinRepairRange(
                                -13.5, 71.0, 9.5, -14, 71, 7)      // +Z 2.0 blocks, inclusive
                        && !io.github.zombiesaa.map.WindowRepairRules.withinRepairRange(
                                -11.4, 71.0, 7.5, -14, 71, 7)      // +X 2.1 blocks
                        && io.github.zombiesaa.map.WindowRepairRules.withinRepairRange(
                                -14.5, 71.0, 7.5, -14, 71, 7)      // carpet centre, 1.0 block
                        && !io.github.zombiesaa.map.WindowRepairRules.withinRepairRange(
                                -13.5, 74.0, 7.5, -14, 71, 7),     // two floors above the carpet
                "range=" + io.github.zombiesaa.map.WindowRepairRules.WINDOW_REPAIR_RANGE
                        + " z+2.0=true x+2.1=false centre=true y+2.0=false");

        // ---- 2026-12-20 15:0x batch: empty-magazine durability bar ------------
        // emptyMagazineBarDamage is the item-only max-1 mapping: null and
        // non-durable materials (max <= 1) -> 0, durable firearm item -> max-1.
        final ItemStack pistolItem = weapons.create(WeaponType.PISTOL);
        final int pistolMax = pistolItem.getType().getMaxDurability();
        final ItemStack nonDurableItem = new ItemStack(Material.STICK);
        final ItemStack knifeItem = weapons.create(WeaponType.KNIFE);
        final int emptyBar = WeaponCombat.emptyMagazineBarDamage(pistolItem);
        final boolean emptyBarHelperOk =
                pistolMax > 1
                        && emptyBar == pistolMax - 1
                        && WeaponCombat.emptyMagazineBarDamage(null) == 0
                        && WeaponCombat.emptyMagazineBarDamage(nonDurableItem) == 0
                        && nonDurableItem.getType().getMaxDurability() <= 1
                        && WeaponCombat.emptyMagazineBarDamage(new ItemStack(Material.WOODEN_HOE))
                                == pistolMax - 1;
        check(lines, counts, "weapon.empty_magazine_bar", emptyBarHelperOk,
                "pistolMax=" + pistolMax + " emptyBar=" + emptyBar + " null=0 stick(max="
                        + nonDurableItem.getType().getMaxDurability() + ")=0 rawWoodenHoe="
                        + WeaponCombat.emptyMagazineBarDamage(new ItemStack(Material.WOODEN_HOE)));

        // weaponBarDamage branches, using only the public WeaponState API:
        // a full magazine -> 0; an idle empty magazine (with or without
        // reserve) -> max-1; an active reload -> reloadBarDamage(progress);
        // the due-but-not-yet-ticked settlement window -> 0 (no flash);
        // after tick / KNIFE / after refill / null args -> 0.
        final long weaponBarT0 = 100_000L;
        final WeaponState freshPistol = new WeaponState(WeaponType.PISTOL);
        final int freshBar = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, freshPistol, weaponBarT0, pistolItem);
        final WeaponState emptyWithReserve = new WeaponState(WeaponType.PISTOL);
        final int drained = emptyWithReserve.consumeAmmo(WeaponType.PISTOL.getMagazineSize());
        final int emptyWithReserveBar = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, emptyWithReserve, weaponBarT0, pistolItem);
        // Drain the reserve to 0 through 30 real reload cycles (10 rounds each).
        final WeaponState dryPistol = new WeaponState(WeaponType.PISTOL);
        boolean dryCyclesOk = true;
        long dryNow = weaponBarT0;
        for (int cycle = 0; cycle < 30; cycle++) {
            if (dryPistol.consumeAmmo(WeaponType.PISTOL.getMagazineSize())
                    != WeaponType.PISTOL.getMagazineSize()) {
                dryCyclesOk = false;
            }
            if (!dryPistol.beginReload(dryNow)) {
                dryCyclesOk = false;
            }
            dryNow += WeaponType.PISTOL.getReloadMillis();
            if (!dryPistol.tick(dryNow)) {
                dryCyclesOk = false;
            }
        }
        final int dryDrain = dryPistol.consumeAmmo(WeaponType.PISTOL.getMagazineSize());
        dryCyclesOk = dryCyclesOk && dryDrain == WeaponType.PISTOL.getMagazineSize()
                && dryPistol.getAmmoInMagazine() == 0 && dryPistol.getReserveAmmo() == 0;
        final int dryBar = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, dryPistol, dryNow, pistolItem);
        // Server-driven shot-cooldown fill bar (2026-12-22 rewrite): empty
        // right after the shot, half at half interval, hidden exactly at the
        // next legal fire time. This replaces the removed vanilla
        // minecraft:use_cooldown component.
        final WeaponState cooling = new WeaponState(WeaponType.PISTOL);
        final long coolingStart = weaponBarT0 + 30_000L;
        final boolean coolingFired = cooling.tryFire(coolingStart, 500L)
                == WeaponState.FireResult.FIRED;
        final int cooldownBarStart = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, cooling, coolingStart, pistolItem, 500L);
        final int cooldownBarHalf = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, cooling, coolingStart + 250L, pistolItem, 500L);
        final int cooldownBarDone = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, cooling, coolingStart + 500L, pistolItem, 500L);
        // Reload progress fill bar.
        final WeaponState reloading = new WeaponState(WeaponType.PISTOL);
        reloading.consumeAmmo(5);
        final long reloadStart = weaponBarT0 + 10_000L;
        final boolean reloadStarted = reloading.beginReload(reloadStart);
        final long reloadMillis = WeaponType.PISTOL.getReloadMillis();
        final long reloadAtOneMs = reloadStart + 1L;
        final int reloadBarStart = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, reloading, reloadAtOneMs, pistolItem);
        final double progressAtOneMs = 1.0 - Math.min(1.0, Math.max(0.0,
                (double) reloading.getReloadRemainingMillis(reloadAtOneMs) / (double) reloadMillis));
        final int expectedReloadBarOneMs = WeaponCombat.reloadBarDamage(pistolItem, progressAtOneMs);
        final long reloadHalf = reloadStart + reloadMillis / 2L;
        final int reloadBarHalf = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, reloading, reloadHalf, pistolItem);
        final double progressAtHalf = 1.0 - Math.min(1.0, Math.max(0.0,
                (double) reloading.getReloadRemainingMillis(reloadHalf) / (double) reloadMillis));
        final int expectedReloadBarHalf = WeaponCombat.reloadBarDamage(pistolItem, progressAtHalf);
        // Reload reached its completion time but tick() has not settled it yet.
        final WeaponState pending = new WeaponState(WeaponType.PISTOL);
        pending.consumeAmmo(WeaponType.PISTOL.getMagazineSize());
        final long pendingStart = weaponBarT0 + 20_000L;
        final boolean pendingStarted = pending.beginReload(pendingStart);
        final long pendingComplete = pendingStart + reloadMillis;
        final int pendingBarBefore = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, pending, pendingComplete - 1L, pistolItem);
        final boolean pendingIsReloading = pending.isReloading(pendingComplete);
        final int pendingBarAtComplete = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, pending, pendingComplete, pistolItem);
        final boolean pendingSettled = pending.tick(pendingComplete);
        final int pendingBarAfterTick = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, pending, pendingComplete, pistolItem);
        // KNIFE (melee, unlimited) never gets a bar even with a durable item.
        final WeaponState knife = new WeaponState(WeaponType.KNIFE);
        final int knifeBar = WeaponCombat.weaponBarDamage(
                WeaponType.KNIFE, knife, weaponBarT0, knifeItem);
        // refill() restores a full magazine and hides the bar, even mid-reload.
        final WeaponState refilled = new WeaponState(WeaponType.PISTOL);
        refilled.consumeAmmo(WeaponType.PISTOL.getMagazineSize());
        final int refilledBefore = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, refilled, weaponBarT0, pistolItem);
        final boolean refillReloadStarted = refilled.beginReload(weaponBarT0);
        final int refilledMidReload = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, refilled, weaponBarT0 + 100L, pistolItem);
        refilled.refill();
        final int refilledAfter = WeaponCombat.weaponBarDamage(
                WeaponType.PISTOL, refilled, weaponBarT0 + 100L, pistolItem);
        // null arguments and a non-durable item on an empty firearm all -> 0.
        final int nullBar = WeaponCombat.weaponBarDamage(null, freshPistol, weaponBarT0, pistolItem)
                + WeaponCombat.weaponBarDamage(WeaponType.PISTOL, null, weaponBarT0, pistolItem)
                + WeaponCombat.weaponBarDamage(WeaponType.PISTOL, emptyWithReserve, weaponBarT0, null)
                + WeaponCombat.weaponBarDamage(WeaponType.PISTOL, emptyWithReserve, weaponBarT0,
                        nonDurableItem);
        final boolean barBranchesOk =
                freshBar == 0
                        && drained == WeaponType.PISTOL.getMagazineSize()
                        && emptyWithReserve.getAmmoInMagazine() == 0
                        && emptyWithReserve.getReserveAmmo() > 0
                        && emptyWithReserveBar == pistolMax - 1
                        && dryCyclesOk
                        && dryBar == pistolMax - 1
                        && coolingFired
                        && cooldownBarStart == pistolMax - 1
                        && cooldownBarHalf == WeaponCombat.reloadBarDamage(pistolItem, 0.5)
                        && cooldownBarDone == 0
                        && reloadStarted
                        && reloadBarStart > 0 && reloadBarStart <= pistolMax - 1
                        && reloadBarStart == expectedReloadBarOneMs
                        && reloadBarHalf > 0 && reloadBarHalf <= pistolMax - 1
                        && reloadBarHalf == expectedReloadBarHalf
                        && reloadBarHalf < reloadBarStart
                        && pendingStarted
                        && !pendingIsReloading
                        && pendingBarBefore > 0 && pendingBarBefore <= pistolMax - 1
                        && pendingBarAtComplete == 0
                        && pendingSettled
                        && pending.getAmmoInMagazine() == WeaponType.PISTOL.getMagazineSize()
                        && pendingBarAfterTick == 0
                        && knifeBar == 0
                        && refilledBefore == pistolMax - 1
                        && refillReloadStarted
                        && refilledMidReload > 0 && refilledMidReload <= pistolMax - 1
                        && refilledAfter == 0
                        && nullBar == 0;
        check(lines, counts, "weapon.bar_damage.branches", barBranchesOk,
                "full=" + freshBar + " empty(reserve=" + emptyWithReserve.getReserveAmmo() + ")="
                        + emptyWithReserveBar + " dryCyclesOk=" + dryCyclesOk + " dry(reserve="
                        + dryPistol.getReserveAmmo() + ")=" + dryBar
                        + " cooldown(start/half/done)=" + cooldownBarStart + "/"
                        + cooldownBarHalf + "/" + cooldownBarDone
                        + " reload@1ms=" + reloadBarStart + " reload@half=" + reloadBarHalf
                        + " pendingBefore=" + pendingBarBefore + " pending@complete="
                        + pendingBarAtComplete + " afterTick=" + pendingBarAfterTick
                        + " knife=" + knifeBar + " refill(before/mid/after)=" + refilledBefore
                        + "/" + refilledMidReload + "/" + refilledAfter + " null=" + nullBar);

        // ---- 2026-12-20 revive actionbar countdown ("救援xxx 还要有0.xs秒数提示") ----
        // Pure text helpers behind ReviveService's per-tick actionbar: 0.1 s
        // precision, clamped at 0.0s, per-player EN/ZH wording.
        final String reviveSeconds1500 = ReviveService.formatRemainingSeconds(1500L);
        final String reviveSeconds800 = ReviveService.formatRemainingSeconds(800L);
        final String reviveSeconds300 = ReviveService.formatRemainingSeconds(300L);
        final String reviveSeconds50 = ReviveService.formatRemainingSeconds(50L);
        final String reviveSeconds0 = ReviveService.formatRemainingSeconds(0L);
        final String reviveSecondsNeg = ReviveService.formatRemainingSeconds(-25L);
        final boolean reviveSecondsOk = reviveSeconds1500.equals("1.5s")
                && reviveSeconds800.equals("0.8s")
                && reviveSeconds300.equals("0.3s")
                && reviveSeconds50.equals("0.1s")
                && reviveSeconds0.equals("0.0s")
                && reviveSecondsNeg.equals("0.0s");
        check(lines, counts, "revive.actionbar.seconds_format", reviveSecondsOk,
                "1500=" + reviveSeconds1500 + " 800=" + reviveSeconds800
                        + " 300=" + reviveSeconds300 + " 50=" + reviveSeconds50
                        + " 0=" + reviveSeconds0 + " -25=" + reviveSecondsNeg);
        final String reviveBarEn = ReviveService.reviverActionBarText("en", "Ice_Axe", 800L);
        final String reviveBarZh = ReviveService.reviverActionBarText("zh", "Ice_Axe", 800L);
        final String downedBarEn = ReviveService.downedActionBarText("en", "Ice_Axe", 800L);
        final String downedBarZh = ReviveService.downedActionBarText("zh", "Ice_Axe", 800L);
        check(lines, counts, "revive.actionbar.bilingual_text",
                reviveBarEn.equals("Reviving Ice_Axe... 0.8s")
                        && reviveBarZh.equals("正在救援 Ice_Axe... 0.8s")
                        && downedBarEn.equals("Ice_Axe is reviving you... 0.8s")
                        && downedBarZh.equals("正在被 Ice_Axe 救援... 0.8s"),
                "reviverEn=" + reviveBarEn + " reviverZh=" + reviveBarZh
                        + " downedEn=" + downedBarEn + " downedZh=" + downedBarZh);

        // ---- 2026-12-23 downed-corpse revive hologram ----
        // Four centered lines anchored at death spot + 2.0: yellow 15-square
        // emphasis row, yellow "蹲下以救援" (EN: HOLD SNEAK TO REVIVE!), yellow
        // 15-square emphasis row, red remaining-window countdown (7.4s sample).
        final String holoRow = ReviveHologramRules.emphasisRow();
        final Component zhHolo = ReviveService.reviveHologramText("zh", 7400L);
        final String zhHoloPlain = PlainTextComponentSerializer.plainText().serialize(zhHolo);
        final List<Component> zhHoloChildren = zhHolo.children();
        final var holoPlainSerializer = PlainTextComponentSerializer.plainText();
        final boolean holoColorsOk = zhHoloChildren.size() == 7
                && NamedTextColor.YELLOW.equals(zhHoloChildren.get(0).color())
                && holoPlainSerializer.serialize(zhHoloChildren.get(1)).equals("\n")
                && NamedTextColor.YELLOW.equals(zhHoloChildren.get(2).color())
                && holoPlainSerializer.serialize(zhHoloChildren.get(3)).equals("\n")
                && NamedTextColor.YELLOW.equals(zhHoloChildren.get(4).color())
                && holoPlainSerializer.serialize(zhHoloChildren.get(5)).equals("\n")
                && NamedTextColor.RED.equals(zhHoloChildren.get(6).color());
        check(lines, counts, "revive.hologram.zh_text",
                zhHoloPlain.equals(holoRow + "\n蹲下以救援\n" + holoRow + "\n7.4s"),
                "plain=" + zhHoloPlain.replace("\n", "\\n"));
        check(lines, counts, "revive.hologram.colors", holoColorsOk,
                "children=" + zhHoloChildren.size() + " colors="
                        + zhHoloChildren.stream().map(Component::color).toList());
        final String enHoloPlain = PlainTextComponentSerializer.plainText()
                .serialize(ReviveService.reviveHologramText("en", 25000L));
        check(lines, counts, "revive.hologram.en_text",
                enHoloPlain.equals(holoRow + "\nHOLD SNEAK TO REVIVE!\n" + holoRow + "\n25.0s"),
                "plain=" + enHoloPlain.replace("\n", "\\n"));
        check(lines, counts, "revive.hologram.layout",
                ReviveHologramRules.EMPHASIS_BLOCKS == 15
                        && ReviveHologramRules.anchorY(72.0) == 74.0,
                "blocks=" + ReviveHologramRules.EMPHASIS_BLOCKS
                        + " anchorY(72)=" + ReviveHologramRules.anchorY(72.0));

        // ---- 2026-12-21 task-26: R10-only UFO opening + real decoded dome ----
        // Decoded data is frozen in UfoOpeningAnimation (see tools/parse_r10_ufo_schem.py):
        // three poses (deep → middle → shallow) of lime glass panes under the
        // central UFO; 163/77/63 blocks including 8 static rim trapdoors each,
        // of which only the 155/69/55 = 279 lime panes are ever placed; the 3
        // red_wool markers are never placed. World box x -4..4 / y 97..103 /
        // z 8..16 under the UFO bottom (0,105,12)=smooth_stone. Task-26 user
        // feedback (09:25–09:27): the opening may only play on R10 (R11+ show
        // the static dome), and the R10+ long-term visual is the real decoded
        // glass dome (frame 0, 155 panes) instead of the old 43-pane pillar curtain.
        final List<UfoOpeningAnimation.Frame> ufoFrames = UfoOpeningAnimation.frames();
        boolean ufoOpeningTableOk = ufoFrames.size() == 3
                && ufoFrames.get(0).blockCount() == 163
                && ufoFrames.get(1).blockCount() == 77
                && ufoFrames.get(2).blockCount() == 63
                && ufoFrames.get(0).glassPanes().size() == 155
                && ufoFrames.get(1).glassPanes().size() == 69
                && ufoFrames.get(2).glassPanes().size() == 55
                && ufoFrames.get(0).rimTrapdoors().size() == 8
                && ufoFrames.get(1).rimTrapdoors().size() == 8
                && ufoFrames.get(2).rimTrapdoors().size() == 8
                && UfoOpeningAnimation.animatedBlocks().size() == 279
                && UfoOpeningAnimation.markers().size() == 3
                && UfoOpeningAnimation.allFrameBlocks().size() == 303
                && UfoOpeningAnimation.worldRimTrapdoors().size() == 8
                && UfoOpeningAnimation.TOTAL_PANE_BLOCKS == 279
                && UfoOpeningAnimation.TOTAL_FRAME_BLOCKS == 303
                && UfoOpeningAnimation.PANE_SHAPE_COUNT == 11
                && UfoOpeningAnimation.FRAME_COUNT == 3
                && UfoOpeningAnimation.FRAME_DEPTH == 9
                && UfoOpeningAnimation.FRAME_STRIDE == 15
                && UfoOpeningAnimation.WORLD_UFO_BOTTOM_Y == 105
                && UfoOpeningAnimation.WORLD_ANIMATION_TOP_Y == 103
                && UfoOpeningAnimation.OPENING_FIRST_ROUND == 10
                && UfoOpeningAnimation.DOME_FIRST_ROUND == 10
                && UfoOpeningAnimation.playsOpeningAnimation(10)
                && !UfoOpeningAnimation.playsOpeningAnimation(9)
                && !UfoOpeningAnimation.playsOpeningAnimation(11)
                && !UfoOpeningAnimation.playsOpeningAnimation(105)
                && UfoOpeningAnimation.hasDomeVisual(10)
                && UfoOpeningAnimation.hasDomeVisual(11)
                && !UfoOpeningAnimation.hasDomeVisual(9)
                && UfoOpeningAnimation.OPENING_SEQUENCE_FRAMES.length == 3
                && UfoOpeningAnimation.OPENING_SEQUENCE_FRAMES[0] == 2
                && UfoOpeningAnimation.OPENING_SEQUENCE_FRAMES[1] == 1
                && UfoOpeningAnimation.OPENING_SEQUENCE_FRAMES[2] == 0
                && UfoOpeningAnimation.OPENING_TICKS_PER_FRAME == 4
                && UfoOpeningAnimation.openingTotalTicks() == 12
                && UfoOpeningAnimation.openingDurationMillis() == 600L
                && UfoOpeningAnimation.DOME_FRAME_INDEX == 0
                && UfoOpeningAnimation.DOME_PANE_COUNT == 155
                && UfoOpeningAnimation.domeBlocks().size() == 155;
        boolean ufoNoRedWoolInFrames = true;
        boolean ufoAnimatedOnlyPanes = true;
        boolean ufoInsideBox = true;
        final java.util.Set<String> ufoAnimatedPositions = new java.util.HashSet<>();
        for (final UfoOpeningAnimation.Frame frame : ufoFrames) {
            ufoNoRedWoolInFrames &= !frame.containsRedWool();
            for (final UfoOpeningAnimation.Block b : frame.blocks()) {
                ufoNoRedWoolInFrames &= !b.isMarker() && !b.state().contains("red_wool");
            }
        }
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.animatedBlocks()) {
            ufoAnimatedOnlyPanes &= b.isPane() && !b.isMarker() && !b.isTrapdoor()
                    && b.state().startsWith("minecraft:lime_stained_glass_pane[")
                    && !b.state().contains("red_wool");
            ufoInsideBox &= b.worldX() >= -4 && b.worldX() <= 4
                    && b.worldY() >= 97 && b.worldY() <= 103
                    && b.worldZ() >= 8 && b.worldZ() <= 16;
            ufoAnimatedPositions.add(ufoPosKey(b));
        }
        for (final UfoOpeningAnimation.Block m : UfoOpeningAnimation.markers()) {
            ufoNoRedWoolInFrames &= m.isMarker() && "minecraft:red_wool".equals(m.state())
                    && !ufoAnimatedPositions.contains(ufoPosKey(m));
        }
        // The 8 static rim trapdoors (world y=103, identical in all poses and
        // already present in the world) are never part of the placed set: no
        // animated pane shares a position with them.
        final java.util.Set<String> ufoRimKeys = new java.util.HashSet<>();
        for (final UfoOpeningAnimation.Block r : UfoOpeningAnimation.worldRimTrapdoors()) {
            ufoRimKeys.add(ufoPosKey(r));
        }
        boolean ufoNoRimOverlap = ufoRimKeys.size() == 8;
        for (final String key : ufoAnimatedPositions) {
            ufoNoRimOverlap &= !ufoRimKeys.contains(key);
        }
        final boolean ufoOpeningDigestOk = "ff3877cab3359948a6918fc010b09eddaf7cbd5e2cd26c4317ee069143092546"
                .equals(UfoOpeningAnimation.canonicalDigest());
        check(lines, counts, "ufo.opening.table",
                ufoOpeningTableOk && ufoNoRedWoolInFrames && ufoAnimatedOnlyPanes && ufoInsideBox
                        && ufoNoRimOverlap && ufoAnimatedPositions.size() == 158 && ufoOpeningDigestOk,
                "frames=3 blocks=163/77/63 panes=155/69/55 rim=8/8/8 animatedBlocks=279 (158 distinct "
                        + "positions, none on the rim) markers=3 red_wool never placed box=x[-4..4],y[97..103],z[8..16] "
                        + "digest=" + UfoOpeningAnimation.canonicalDigest().substring(0, 8));

        // Task-26 schedule + task-39 timing contract: ONE R10 pass
        // shallow(2) → middle(1) → deep dome(0) at 4 ticks each = 12 ticks =
        // 0.6 s, ending exactly on the dome pose. R11+ never play it. The UFO
        // Elder Guardian warning stays on round ticks 0..170 (30 ticks of
        // silence; Giant keeps its own converted/cure sequence), R10 wave0
        // stays at 10 s = 200 ticks, so the opening ends 188 ticks before
        // wave0 and never shifts warning ticks or the airdrop wave.
        final List<UfoOpeningAnimation.Step> ufoSchedule = UfoOpeningAnimation.openingSchedule();
        final RoundDefinition ufoR10 = map.round(10).orElse(null);
        final int ufoR10Wave0Ticks = ufoR10 == null || ufoR10.waves().isEmpty() ? -1
                : ufoR10.waves().get(0).atSeconds() * 20;
        final int[] ufoWarningOffsets = ElderGuardianWarningSequence.offsets();
        final boolean ufoOpeningScheduleOk =
                ufoSchedule.size() == 3
                && UfoOpeningAnimation.totalTicks(ufoSchedule) == 12
                && UfoOpeningAnimation.frameAtTick(ufoSchedule, 0L) == 2
                && UfoOpeningAnimation.frameAtTick(ufoSchedule, 3L) == 2
                && UfoOpeningAnimation.frameAtTick(ufoSchedule, 4L) == 1
                && UfoOpeningAnimation.frameAtTick(ufoSchedule, 7L) == 1
                && UfoOpeningAnimation.frameAtTick(ufoSchedule, 8L) == 0
                && UfoOpeningAnimation.frameAtTick(ufoSchedule, 11L) == 0
                && UfoOpeningAnimation.frameAtTick(ufoSchedule, 12L) == -1
                && UfoOpeningAnimation.frameAtTick(ufoSchedule, 36L) == -1
                && ufoSchedule.get(0).ticks() == 4 && ufoSchedule.get(2).ticks() == 4
                && ufoSchedule.get(0).frameIndex() == 2 && ufoSchedule.get(1).frameIndex() == 1
                && ufoSchedule.get(2).frameIndex() == UfoOpeningAnimation.DOME_FRAME_INDEX
                && UfoOpeningAnimation.panesToRestoreWhenDomeTakesOver(0).isEmpty()
                && UfoOpeningAnimation.panesToRestoreWhenDomeTakesOver(1).size() == 3
                && UfoOpeningAnimation.panesToRestoreWhenDomeTakesOver(2).isEmpty()
                && UfoOpeningAnimation.domePanesToRestoreOnCleanup().size() == 155;
        check(lines, counts, "ufo.opening.schedule", ufoOpeningScheduleOk,
                "single-pass frames=2/1/0 ticks/pose=4 total=12t=0.6s steps=3 "
                        + "frameAtTick(0/3/4/7/8/11/12)="
                        + UfoOpeningAnimation.frameAtTick(ufoSchedule, 0L) + "/"
                        + UfoOpeningAnimation.frameAtTick(ufoSchedule, 3L) + "/"
                        + UfoOpeningAnimation.frameAtTick(ufoSchedule, 4L) + "/"
                        + UfoOpeningAnimation.frameAtTick(ufoSchedule, 7L) + "/"
                        + UfoOpeningAnimation.frameAtTick(ufoSchedule, 8L) + "/"
                        + UfoOpeningAnimation.frameAtTick(ufoSchedule, 11L) + "/"
                        + UfoOpeningAnimation.frameAtTick(ufoSchedule, 12L)
                        + " endsOnDome=true handover(0/1/2)=0/3/0 cleanupPanes=155");
        final boolean ufoTask39TimingOk = UfoDropRules.isDropRound(10)
                && !UfoDropRules.isDropRound(9)
                && UfoDropRules.isDropWave(10, 0)
                && ElderGuardianWarningSequence.UFO_START_TICK == 0
                && ElderGuardianWarningSequence.LEAD_TICKS == 170
                && ElderGuardianWarningSequence.UFO_SILENCE_BEFORE_WAVE_TICKS == 30
                && ufoWarningOffsets.length == 15
                && ufoWarningOffsets[0] == 0 && ufoWarningOffsets[14] == 170
                && ufoR10Wave0Ticks == 200
                && ufoR10Wave0Ticks - ElderGuardianWarningSequence.LEAD_TICKS == 30
                && ufoR10Wave0Ticks - UfoOpeningAnimation.openingTotalTicks() == 188
                && UfoOpeningAnimation.openingTotalTicks() < ufoR10Wave0Ticks
                && UfoOpeningAnimation.playsOpeningAnimation(10)
                && !UfoOpeningAnimation.playsOpeningAnimation(11)
                && UfoOpeningAnimation.hasDomeVisual(11)
                && ElderGuardianWarningSequence.UFO_WARNING_ROUND == 10
                && ElderGuardianWarningSequence.planUfoWarningStarts(10).equals(List.of(0))
                && ElderGuardianWarningSequence.planUfoWarningStarts(9).isEmpty()
                // user 2026-12-21 19:28: animation + warning R10 only; R11+ airdrop is silent.
                && ElderGuardianWarningSequence.planUfoWarningStarts(11).isEmpty()
                && ElderGuardianWarningSequence.planUfoWarningStarts(30).isEmpty()
                // Task-28: the Giant warning is a DIFFERENT sound set.
                && GiantWarningSequence.WARNING_LEAD_TICKS == 180
                && GiantWarningSequence.convertedCount() == 6
                && GiantWarningSequence.CURE_OFFSET_TICKS == 180
                && GiantWarningSequence.CONVERTED_PITCH == 2.0f
                && GiantWarningSequence.CURE_PITCH == 0.5f
                && GiantWarningSequence.fits(200)
                && !GiantWarningSequence.fits(100);
        check(lines, counts, "ufo.opening.r10_timing_contract", ufoTask39TimingOk,
                "R10 dropRound=true R9=false R10 wave0=" + ufoR10Wave0Ticks + "t warning="
                        + ufoWarningOffsets[0] + ".." + ufoWarningOffsets[14] + " ("
                        + ufoWarningOffsets.length + " sounds) R10-only animation=0.."
                        + (UfoOpeningAnimation.openingTotalTicks() - 1) + " end="
                        + UfoOpeningAnimation.openingTotalTicks() + "t buffer="
                        + (ufoR10Wave0Ticks - UfoOpeningAnimation.openingTotalTicks())
                        + "t (R11+ static dome, NO animation, NO warning; R10 warning end + 30t = wave0)");

        // Task-26 long-term dome visual: UfoVisualRules.domePanes() must be the
        // real decoded frame 0 (155 lime panes with their connection states),
        // used directly on R11+ and as the R10 opening's end state. The old
        // task-39 43-pane pillar curtain is superseded (36 of its positions
        // overlap the dome and only 7 are not in it); it is kept as a legacy
        // constant table for pre-wiring compatibility but must not be used by
        // the runtime any more. The 8 smooth_stone anchors at y=104 stay.
        final java.util.List<UfoVisualRules.DomePane> ufoDome = UfoVisualRules.domePanes();
        final java.util.Set<String> ufoDomePositions = new java.util.HashSet<>();
        boolean ufoDomeMatchesFrame0 = ufoDome.size() == 155;
        for (int i = 0; i < ufoDome.size() && i < ufoFrames.get(0).glassPanes().size(); i++) {
            final UfoVisualRules.DomePane domePane = ufoDome.get(i);
            final UfoOpeningAnimation.Block framePane = ufoFrames.get(0).glassPanes().get(i);
            ufoDomeMatchesFrame0 &= domePane.x() == framePane.worldX()
                    && domePane.y() == framePane.worldY()
                    && domePane.z() == framePane.worldZ()
                    && domePane.state().equals(framePane.state());
            ufoDomePositions.add(domePane.x() + "," + domePane.y() + "," + domePane.z());
        }
        ufoDomeMatchesFrame0 &= ufoDomePositions.size() == 155;
        final java.util.Set<String> ufoCurtainPositions = new java.util.HashSet<>();
        for (final UfoVisualRules.Pane pane : UfoVisualRules.defaultPanePositions()) {
            ufoCurtainPositions.add(pane.x() + "," + pane.y() + "," + pane.z());
        }
        int ufoCurtainOverlapDome = 0;
        for (final String key : ufoCurtainPositions) {
            if (ufoDomePositions.contains(key)) {
                ufoCurtainOverlapDome++;
            }
        }
        boolean ufoDomeBoxOk = true;
        for (final UfoVisualRules.DomePane pane : ufoDome) {
            ufoDomeBoxOk &= pane.x() >= -4 && pane.x() <= 4
                    && pane.y() >= 97 && pane.y() <= 103
                    && pane.z() >= 8 && pane.z() <= 16
                    && pane.state().startsWith("minecraft:lime_stained_glass_pane[")
                    && !pane.state().contains("red_wool")
                    && !ufoRimKeys.contains(pane.x() + "," + pane.y() + "," + pane.z());
        }
        boolean ufoAnchorsAboveDome = UfoVisualRules.smoothStonePositions().size() == 8;
        for (final UfoVisualRules.Point anchor : UfoVisualRules.smoothStonePositions()) {
            ufoAnchorsAboveDome &= anchor.y() == 104
                    && !ufoDomePositions.contains(anchor.x() + "," + anchor.y() + "," + anchor.z());
        }
        final boolean ufoStaticDomeOk = ufoDomeMatchesFrame0 && ufoDomeBoxOk && ufoAnchorsAboveDome
                && UfoVisualRules.DOME_PANE_COUNT == 155
                && UfoVisualRules.DOME_FIRST_ROUND == 10
                && UfoVisualRules.OPENING_ROUND == 10
                && UfoVisualRules.hasDomeVisual(11)
                && !UfoVisualRules.hasDomeVisual(9)
                && UfoVisualRules.playsOpeningAnimation(10)
                && !UfoVisualRules.playsOpeningAnimation(11)
                && ufoCurtainPositions.size() == 43
                && ufoCurtainOverlapDome == 36
                && UfoVisualRules.legacyCurtainDomeOverlap() == 36
                && UfoVisualRules.CENTER_X == UfoOpeningAnimation.WORLD_UFO_CENTER_X
                && UfoVisualRules.CENTER_Z == UfoOpeningAnimation.WORLD_UFO_CENTER_Z
                && UfoVisualRules.SMOOTH_STONE_Y == UfoOpeningAnimation.WORLD_ANIMATION_TOP_Y + 1;
        check(lines, counts, "ufo.opening.dome_visual", ufoStaticDomeOk,
                "domePanes=" + ufoDome.size() + " matches frame0=" + ufoDomeMatchesFrame0
                        + " R10-only opening=true R11+ dome=true box=x[-4..4],y[97..103],z[8..16] "
                        + "anchors y=104 ok; legacy pillar=43 overlapWithDome=" + ufoCurtainOverlapDome
                        + " (runtime no longer uses the pillars)");

        // Selective rollback model (pure, task-26): the single opening pass
        // leaves exactly the current pose's panes placed after every step; the
        // last pose IS the dome, so finishing adopts it (no restore, placed ==
        // 155 dome panes), then the dome cleanup restores exactly those 155
        // panes to an empty set. Only lime panes ever appear in these lists
        // (never red_wool, never the rim trapdoors), matching the runtime's
        // "restore only the animation's own positions via restoreSessionBlocks".
        final java.util.Set<String> ufoSimulatedPlaced = new java.util.HashSet<>();
        boolean ufoRestoreModelOk = true;
        int ufoPrevFrame = -1;
        for (final UfoOpeningAnimation.Step step : ufoSchedule) {
            final int f = step.frameIndex();
            if (ufoPrevFrame >= 0 && ufoPrevFrame != f) {
                for (final UfoOpeningAnimation.Block b
                        : UfoOpeningAnimation.panesToRestoreOnSwitch(ufoPrevFrame, f)) {
                    ufoRestoreModelOk &= b.isPane() && !b.isMarker() && !b.isTrapdoor()
                            && ufoSimulatedPlaced.remove(ufoPosKey(b));
                }
            }
            final java.util.Set<String> expectedNow = new java.util.HashSet<>();
            for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.frame(f).glassPanes()) {
                ufoRestoreModelOk &= b.isPane() && !b.isMarker() && !b.isTrapdoor();
                ufoSimulatedPlaced.add(ufoPosKey(b));
                expectedNow.add(ufoPosKey(b));
            }
            ufoRestoreModelOk &= ufoSimulatedPlaced.equals(expectedNow);
            ufoPrevFrame = f;
        }
        ufoRestoreModelOk &= ufoPrevFrame == UfoOpeningAnimation.DOME_FRAME_INDEX;
        ufoRestoreModelOk &= ufoSimulatedPlaced.equals(ufoDomePositions);
        for (final UfoOpeningAnimation.Block b
                : UfoOpeningAnimation.panesToRestoreWhenDomeTakesOver(ufoPrevFrame)) {
            ufoRestoreModelOk &= b.isPane() && ufoSimulatedPlaced.remove(ufoPosKey(b));
        }
        ufoRestoreModelOk &= ufoSimulatedPlaced.equals(ufoDomePositions)
                && UfoOpeningAnimation.panesToRestoreWhenDomeTakesOver(ufoPrevFrame).isEmpty();
        int ufoDomeCleanup = 0;
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.domePanesToRestoreOnCleanup()) {
            ufoRestoreModelOk &= b.isPane() && !b.isMarker() && !b.isTrapdoor()
                    && ufoSimulatedPlaced.remove(ufoPosKey(b));
            ufoDomeCleanup++;
        }
        ufoRestoreModelOk &= ufoSimulatedPlaced.isEmpty() && ufoDomeCleanup == 155
                && UfoOpeningAnimation.panesToRestoreOnSwitch(-1, 0).isEmpty()
                && UfoOpeningAnimation.panesToRestoreOnSwitch(2, 99).isEmpty();
        check(lines, counts, "ufo.opening.selective_restore_model", ufoRestoreModelOk,
                "3-step opening ends on dome (placed==155 dome panes); handover restores 0; "
                        + "dome cleanup restores " + ufoDomeCleanup
                        + " panes -> placed empty; lists contain only lime panes");

        // ---- task-52: fixed-round PowerUp designated-monster drop table (wiring) ----
        // Pure factory verification (no player / world interaction needed): the
        // round-start schedule now assigns each scheduled power-up to a
        // designated tracked monster of the round (PowerUpDropAssignments) and
        // drops it at that monster's death location; nothing is spawned on the
        // floor at round start. Also verifies the M4Runtime facade methods the
        // ZombieManager hooks call, and the hover block-Y fix numbers.
        final java.util.UUID p52Ik = new java.util.UUID(0L, 5_201L);
        final java.util.UUID p52Ma = new java.util.UUID(0L, 5_202L);
        final java.util.UUID p52Shop = new java.util.UUID(0L, 5_203L);
        final io.github.zombiesaa.components.PowerUpDropAssignments p52Table =
                new io.github.zombiesaa.components.PowerUpDropAssignments();
        p52Table.prepareRound(5,
                io.github.zombiesaa.components.PowerUpScheduleRules.dropsForRound(5, 1, 1, 1), 20);
        boolean p52TableOk = p52Table.designatedOrdinals().equals(List.of(5, 10, 15))
                && p52Table.pendingCount() == 3;
        for (int s = 1; s <= 4; s++) {
            p52TableOk &= p52Table.onZombieSpawned(new java.util.UUID(0L, 5_300L + s)) == null;
        }
        p52TableOk &= p52Table.onZombieSpawned(p52Ik)
                == io.github.zombiesaa.core.content.PowerUpType.INSTA_KILL;
        for (int s = 6; s <= 9; s++) {
            p52TableOk &= p52Table.onZombieSpawned(new java.util.UUID(0L, 5_300L + s)) == null;
        }
        p52TableOk &= p52Table.onZombieSpawned(p52Ma)
                == io.github.zombiesaa.core.content.PowerUpType.MAX_AMMO;
        for (int s = 11; s <= 14; s++) {
            p52TableOk &= p52Table.onZombieSpawned(new java.util.UUID(0L, 5_300L + s)) == null;
        }
        p52TableOk &= p52Table.onZombieSpawned(p52Shop)
                == io.github.zombiesaa.core.content.PowerUpType.SHOPPING_SPREE;
        p52TableOk &= p52Table.onZombieKilled(new java.util.UUID(0L, 5_999L)) == null
                && p52Table.onZombieKilled(p52Ik)
                == io.github.zombiesaa.core.content.PowerUpType.INSTA_KILL
                && p52Table.onZombieKilled(p52Ik) == null
                && p52Table.onZombieKilled(p52Ma)
                == io.github.zombiesaa.core.content.PowerUpType.MAX_AMMO;
        final List<io.github.zombiesaa.core.content.PowerUpType> p52Left =
                p52Table.onRoundCleared();
        p52TableOk &= p52Left.equals(List.of(io.github.zombiesaa.core.content.PowerUpType.SHOPPING_SPREE))
                && p52Table.onZombieKilled(p52Shop) == null
                && p52Table.onZombieSpawned(new java.util.UUID(0L, 5_998L)) == null
                && p52Table.pendingCount() == 0;
        check(lines, counts, "powerup.task52.designated_kill_drop_cleanup", p52TableOk,
                "R5 3 drops -> ordinals 5/10/15; non-designated kills drop nothing; designated carriers drop "
                        + "once; round clear discards the rest and kills after clear drop nothing; left="
                        + p52Left);

        boolean p52ScheduleOk = io.github.zombiesaa.components.PowerUpScheduleRules
                        .dropsForRound(102, 1, 1, 1)
                        .equals(List.of(io.github.zombiesaa.core.content.PowerUpType.MAX_AMMO))
                && io.github.zombiesaa.components.PowerUpScheduleRules.dropsForRound(102, 2, 2, 3)
                        .equals(List.of(io.github.zombiesaa.core.content.PowerUpType.MAX_AMMO))
                && io.github.zombiesaa.components.PowerUpScheduleRules.dropsForRound(55, 1, 1, 1)
                        .equals(List.of(io.github.zombiesaa.core.content.PowerUpType.SHOPPING_SPREE))
                && io.github.zombiesaa.components.PowerUpScheduleRules.dropsForRound(105, 1, 1, 1)
                        .equals(List.of(io.github.zombiesaa.core.content.PowerUpType.SHOPPING_SPREE));
        for (final int bossRound : io.github.zombiesaa.components.PowerUpScheduleRules.bossRounds()) {
            p52ScheduleOk &= io.github.zombiesaa.components.PowerUpScheduleRules
                    .dropsForRound(bossRound, 1, 1, 1).isEmpty();
        }
        check(lines, counts, "powerup.task52.schedule_sets_kept", p52ScheduleOk,
                "3 independent patterns untouched: R102 both MA patterns keep Max Ammo, R55/R105 Shopping, "
                        + "boss rounds empty");

        final boolean p52HoverOk =
                io.github.zombiesaa.components.PowerUpHoverRules.hoverItemY(72.0, 72.0, true) == 73.0
                        && io.github.zombiesaa.components.PowerUpHoverRules.hoverItemY(72.0, 1.0, true) == 73.0
                        && io.github.zombiesaa.components.PowerUpHoverRules.hoverItemY(72.0, 1.0, true) != 2.0
                        && io.github.zombiesaa.components.PowerUpHoverRules.acceptableSurface(72.0, 72.0)
                        && !io.github.zombiesaa.components.PowerUpHoverRules.acceptableSurface(72.0, 1.0)
                        && io.github.zombiesaa.components.PowerUpHoverRules.lowestScanY(72.0, -64) == 8
                        && io.github.zombiesaa.components.PowerUpHoverRules.footprintOffsets().size() == 9;
        check(lines, counts, "powerup.task52.hover_block_y_fix", p52HoverOk,
                "world top = blockY + local box maxY (71+1.0=72 -> item 73.0); raw local 1.0 -> 73.0 not 3.0; "
                        + "bounded scan y>=8; 9-sample footprint");

        boolean p52FacadeOk;
        try {
            final Class<?> m4 = io.github.zombiesaa.components.M4Runtime.class;
            p52FacadeOk = m4.getMethod("onRoundStartedPowerUps", int.class, int.class) != null
                    && m4.getMethod("onZombieSpawned", java.util.UUID.class, int.class) != null
                    && m4.getMethod("onZombieKilled", java.util.UUID.class, org.bukkit.Location.class,
                    double.class, int.class) != null
                    && m4.getMethod("onRoundClearedPowerUps") != null
                    && m4.getMethod("onZombiesClearedPowerUps") != null
                    && m4.getMethod("onRoundSkippedPowerUps") != null
                    && m4.getMethod("onZombieKilled", org.bukkit.Location.class,
                    double.class, int.class) != null;
        } catch (final ReflectiveOperationException ex) {
            p52FacadeOk = false;
        }
        check(lines, counts, "powerup.task52.m4_facade_wiring", p52FacadeOk,
                "M4Runtime: onRoundStartedPowerUps/onZombieSpawned/onZombieKilled(UUID,..)/"
                        + "onRoundClearedPowerUps/onZombiesClearedPowerUps/onRoundSkippedPowerUps + legacy kill overload");

        // ---- task-49 final: global EN/ZH localisation at the runtime helper layer ----
        // Historical EN assertions above stay untouched (old no-lang APIs are EN
        // delegates); these pin the new per-language renderers and the task-45
        // subtitle banner in Chinese as well.
        final net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer plain49 =
                net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        final Component doorZh = io.github.zombiesaa.map.MapRuntime.doorOpenedMessage(
                "Steve", "Bumper Cars", "zh");
        final Title doorZhBanner = io.github.zombiesaa.map.MapRuntime.doorOpenedTitle(
                "Steve", "Bumper Cars", "zh");
        check(lines, counts, "i18n.door_prompts_subtitle_zh",
                "Steve 打开了 碰碰车！".equals(plain49.serialize(doorZh))
                        && doorZhBanner.title().equals(Component.empty())
                        && doorZhBanner.subtitle().equals(doorZh)
                        && Duration.ofMillis(500).equals(doorZhBanner.times().fadeIn())
                        && Duration.ofMillis(3000).equals(doorZhBanner.times().stay())
                        && Duration.ofMillis(500).equals(doorZhBanner.times().fadeOut())
                        && MapInterfaceText.componentHint(ComponentType.PERK_VENDING, "zh")
                                .equals("右键点击打开！")
                        && MapInterfaceText.componentHint(ComponentType.ARMOR_SHOP, "zh")
                                .equals("右键点击购买。")
                        && MapInterfaceText.doorPrompt("zh").equals("右键点击打开。")
                        && MapInterfaceText.windowPrompt("zh").equals("潜行以修复窗户。"),
                "doorZh=" + plain49.serialize(doorZh)
                        + " titleEmpty=" + doorZhBanner.title().equals(Component.empty())
                        + " subtitleMatchesChat=" + doorZhBanner.subtitle().equals(doorZh)
                        + " vendingHint=" + MapInterfaceText.componentHint(ComponentType.PERK_VENDING, "zh")
                        + " doorPrompt=" + MapInterfaceText.doorPrompt("zh")
                        + " windowPrompt=" + MapInterfaceText.windowPrompt("zh"));

        final boolean i18nEndgameOk =
                "灭世者".equals(io.github.zombiesaa.zombie.EndgameRules.worldEnderName("zh"))
                        && "灭世者 — 4.2秒".equals(io.github.zombiesaa.zombie.EndgameRules
                                .worldEnderCountdownLine(4_200L, "zh"))
                        && "你赢了！".equals(io.github.zombiesaa.zombie.EndgameRules.victoryTitle("zh"))
                        && "胜利：全部 105 回合已清除！即将返回大厅。".equals(
                                io.github.zombiesaa.zombie.EndgameRules.victoryBroadcast(105, "zh"))
                        && "游戏结束！你坚持到了第 6 回合！".equals(
                                io.github.zombiesaa.zombie.EndgameRules.gameOverBroadcast(6, "zh"))
                        && "弹药已补满！".equals(
                                io.github.zombiesaa.zombie.EndgameRules.ammoRefillMessage("zh"))
                        && "第 5 回合：2 名倒地队友已在出生点自动复活。".equals(
                                io.github.zombiesaa.zombie.EndgameRules
                                        .roundAutoRevivedBroadcast(5, 2, "zh"))
                        && "World Ender — 4.2s".equals(io.github.zombiesaa.zombie.EndgameRules
                                .worldEnderCountdownLine(4_200L, "en"));
        check(lines, counts, "i18n.endgame_zh", i18nEndgameOk,
                "worldEnder=灭世者/World Ender — 4.2秒; victory=你赢了！; gameOver=游戏结束！你坚持到了第 6 回合！; "
                        + "ammo=弹药已补满！; autoRevive=第 5 回合：2 名倒地队友已在出生点自动复活。");

        final boolean i18nHudHoloOk =
                "双倍金钱, 瞬间击杀 - 6.6秒".equals(plain49.serialize(
                        io.github.zombiesaa.hud.HudManager.powerUpBarTitle("zh",
                                List.of(io.github.zombiesaa.core.content.PowerUpType.INSTA_KILL,
                                        io.github.zombiesaa.core.content.PowerUpType.DOUBLE_GOLD), 6_600L)))
                        && "Double Gold, Insta Kill - 6.6s".equals(plain49.serialize(
                                io.github.zombiesaa.hud.HudManager.powerUpBarTitle("en",
                                        List.of(io.github.zombiesaa.core.content.PowerUpType.INSTA_KILL,
                                                io.github.zombiesaa.core.content.PowerUpType.DOUBLE_GOLD),
                                        6_600L)))
                        && "幸运箱".equals(io.github.zombiesaa.components.ComponentHologramText.hologram(
                                ComponentType.LUCKY_CHEST, "", "", "", 1_000L, null, 0, 1, false, "zh").name())
                        && "1,000 金币".equals(io.github.zombiesaa.components.ComponentHologramText.hologram(
                                ComponentType.LUCKY_CHEST, "", "", "", 1_000L, null, 0, 1, false, "zh").price())
                        && "+50 金币（电击棒）".equals(io.github.zombiesaa.core.session.GameFeedbackText.goldLine(
                                "zh", 50L, false, "电击棒"));
        check(lines, counts, "i18n.hud_hologram_powerup_zh", i18nHudHoloOk,
                "powerUpBarZh=双倍金钱, 瞬间击杀 - 6.6秒; powerUpBarEn=Double Gold, Insta Kill - 6.6s; "
                        + "luckyHologram=幸运箱 / 1,000 金币; gold=+50 金币（电击棒）");

        // 2026-12-22: no custom names on monsters; scoreboard tags carry kind +
        // damage-source name, and the Ghast's Dinnerbone name is team-hidden.
        final java.util.List<String> earthwormTags = ZombieTags.monsterTags(ZombieKind.EARTHWORM);
        final boolean tagIdentityOk = earthwormTags.equals(java.util.List.of(
                "zombiesaa_monster", "zombiesaa_kind_earthworm", "zombiesaa_name_worm_zombie"))
                && ZombieTags.kindFromTags(earthwormTags) == ZombieKind.EARTHWORM
                && ZombieTags.displayKindFromTags(earthwormTags) == ZombieKind.WORM_ZOMBIE
                && ZombieTags.monsterTags(ZombieKind.GHAST).contains("zombiesaa_kind_ghast");
        check(lines, counts, "monster.tags.earthworm_attribution", tagIdentityOk,
                "earthwormTags=" + earthwormTags + " display="
                        + ZombieTags.displayKindFromTags(earthwormTags));
        final org.bukkit.scoreboard.Scoreboard selftestNameBoard =
                Bukkit.getScoreboardManager().getNewScoreboard();
        HiddenNameTagTeams.applyTo(selftestNameBoard);
        final Team selftestNameTeam = selftestNameBoard.getTeam(HiddenNameTagTeams.TEAM_NAME);
        final boolean nameTeamOk = selftestNameTeam != null
                && selftestNameTeam.getOption(Team.Option.NAME_TAG_VISIBILITY) == Team.OptionStatus.NEVER;
        check(lines, counts, "monster.nametag.hidden_team_option", nameTeamOk,
                "teamVisibility=" + (selftestNameTeam == null ? "null"
                        : selftestNameTeam.getOption(Team.Option.NAME_TAG_VISIBILITY)));

        lines.add("RUNTIME_SELFTEST_PASS=" + counts[0] + " FAIL=" + counts[1]);
        return lines;
    }

    /** World-position key ("x,y,z") for a decoded UFO opening block. */
    private static String ufoPosKey(final UfoOpeningAnimation.Block b) {
        return b.worldX() + "," + b.worldY() + "," + b.worldZ();
    }

    private static void check(final List<String> lines, final int[] counts,
                              final String name, final boolean ok, final String detail) {
        if (ok) {
            counts[0]++;
        } else {
            counts[1]++;
        }
        lines.add("RUNTIME_CHECK " + name + "=" + (ok ? "PASS" : "FAIL") + " " + detail);
    }

    private static int floor(final double value) {
        return (int) Math.floor(value);
    }

    /** NMS move-control class of a live entity, used by the cube ground-walk probe. */
    private static String nmsMoveControlName(final LivingEntity entity) {
        try {
            final Object handle = entity.getClass().getMethod("getHandle").invoke(entity);
            final Object control = handle.getClass().getMethod("getMoveControl").invoke(handle);
            return control == null ? "null" : control.getClass().getName();
        } catch (final ReflectiveOperationException | RuntimeException ex) {
            return "ERR:" + ex.getClass().getSimpleName();
        }
    }

    /** Number of remaining NMS goals (0 after the cube installer clears both selectors), -1 on error. */
    private static int nmsGoalCount(final LivingEntity entity) {
        try {
            final Object handle = entity.getClass().getMethod("getHandle").invoke(entity);
            // 26.2 added Mob#getGoalSelector(); 26.1.x only has the
            // goalSelector field (public there, protected in 26.2+).
            Object selector = null;
            try {
                selector = handle.getClass().getMethod("getGoalSelector").invoke(handle);
            } catch (final NoSuchMethodException olderApi) {
                for (Class<?> current = handle.getClass(); current != null;
                        current = current.getSuperclass()) {
                    try {
                        final java.lang.reflect.Field field = current.getDeclaredField("goalSelector");
                        field.setAccessible(true);
                        selector = field.get(handle);
                        break;
                    } catch (final NoSuchFieldException ignored) {
                        // keep walking up to Mob
                    }
                }
            }
            if (selector == null) {
                return -1;
            }
            final Object goals = selector.getClass().getMethod("getAvailableGoals").invoke(selector);
            return goals instanceof Set<?> set ? set.size() : -1;
        } catch (final ReflectiveOperationException | RuntimeException ex) {
            return -1;
        }
    }

    /** Forces the NMS onGround flag for the immediate-path probe (a real spawn gets it on its first tick). */
    private static boolean forceNmsOnGround(final LivingEntity entity) {
        try {
            final Object handle = entity.getClass().getMethod("getHandle").invoke(entity);
            handle.getClass().getField("onGround").setBoolean(handle, true);
            return true;
        } catch (final ReflectiveOperationException | RuntimeException ex) {
            return false;
        }
    }

    /** Count of {@code kind} in one wave of {@code round}; -1 when the wave/round is absent. */
    private static int waveCount(final MapDefinition map, final int round, final int waveIndex,
                                 final ZombieKind kind) {
        final RoundDefinition rd = map.round(round).orElse(null);
        if (rd == null || waveIndex < 0 || waveIndex >= rd.waveCount()) {
            return -1;
        }
        return rd.waves().get(waveIndex).zombies().getOrDefault(kind, 0);
    }

    /** Total count of {@code kind} across all waves of {@code round}; -1 when the round is absent. */
    private static int roundKindTotal(final MapDefinition map, final int round, final ZombieKind kind) {
        final RoundDefinition rd = map.round(round).orElse(null);
        return rd == null ? -1 : rd.zombies().getOrDefault(kind, 0);
    }
}
