package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;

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
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import io.github.zombiesaa.core.session.*;

/**
 * Split from {@code M5RoundSelfTest} during the 2026-12-21 src cleanup;
 * same assertions, same PASS accounting.
 */
public final class ZombieMechanicsSelfTest {

    private static int passed = 0;
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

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
                        return WHITESPACE.matcher(Files.readString(candidate)).replaceAll(" ");
                    } catch (final java.io.IOException ex) {
                        throw new IllegalStateException("cannot read " + candidate, ex);
                    }
                }
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("cannot locate source '" + relative + "' from " + start);
    }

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

    private static int at(final MapDefinition map, final int round, final int waveIndex, final ZombieKind kind) {
        final RoundDefinition rd = map.round(round).orElseThrow();
        return rd.waves().get(waveIndex).zombies().getOrDefault(kind, 0);
    }

    /**
     * 2026-12-23: Pig Zombies must be always angry in every difficulty so
     * vanilla's target/melee goals run and they retaliate after being shot.
     * The old anger suppression (PigZombieAngerEvent cancel + setAnger(0))
     * was the root cause of "locks onto the player but never attacks".
     */
    private static void testPigZombieAlwaysAngryWiring() {
        final String zm = readSource(
                "src/main/java/io/github/zombiesaa/zombie/ZombieManager.java");
        final String spawn = readSource(
                "src/main/java/io/github/zombiesaa/runtime/zombie/ZombieSpawnService.java");
        final String ai = readSource(
                "src/main/java/io/github/zombiesaa/runtime/zombie/ZombieAiService.java");
        final String gm = readSource(
                "src/main/java/io/github/zombiesaa/runtime/GameManager.java");
        final String gl = readSource(
                "src/main/java/io/github/zombiesaa/runtime/GameListener.java");
        check(spawn.contains("if (living instanceof PigZombie pig && kind == ZombieKind.PIG_ZOMBIE) {")
                        && spawn.contains("pig.setAngry(true);"),
                "pig zombie: spawned angry (setAngry(true))");
        check(!zm.contains("setAnger(0)") && !spawn.contains("setAnger(0)") && !ai.contains("setAnger(0)"),
                "pig zombie: no setAnger(0) anywhere in ZombieManager/ZombieSpawnService/ZombieAiService");
        check(ai.contains("if (pig.getAnger() < 200) { pig.setAngry(true); }"),
                "pig zombie: maintenance tops up anger before expiry in every difficulty");
        check(ai.contains("pigZombieSpeedCompensationKey")
                        && ai.contains("addTransientModifier(new AttributeModifier(")
                        && ai.contains("-ZombieRoundStats.PIG_ZOMBIE_VANILLA_ANGRY_SPEED_MODIFIER")
                        && ai.contains("AttributeModifier.Operation.ADD_NUMBER"),
                "pig zombie: vanilla angry +0.05 is cancelled by a -0.05 compensation modifier");
        check(!gm.contains("PigZombieAngerEvent") && !gl.contains("PigZombieAngerEvent")
                        && !gm.contains("handlePigZombieAnger"),
                "pig zombie: PigZombieAngerEvent is no longer cancelled (retaliation works)");
        check(spawn.contains("host.pigZombieBaseSpeed().put(living.getUniqueId(), spawnSpeed);"),
                "pig zombie: spawn stores the CSV base speed");
        check(ai.contains("PIG_ZOMBIE_RIP_ENRAGE_BASE_SPEED_BONUS")
                        && ai.contains("pigSpeed.setBaseValue(targetBase);"),
                "pig zombie: RIP-only half-health +0.05 base speed bonus wired");
        check(ai.contains("final boolean ripEnraged = DifficultyRules.pigZombieEnragesAtHalfHealth( host.session().getDifficulty())")
                        && ai.contains("&& pig.getHealth() <= pig.getMaxHealth() * 0.5;"),
                "pig zombie: half-health bonus is gated by RIP + <= 50% health");
    }

    private static Map<String, Object> wave(final int at, final Map<String, Object> zombies) {
        final Map<String, Object> wave = new LinkedHashMap<>();
        wave.put("at", at);
        wave.put("zombies", zombies);
        return wave;
    }

    private static Map<String, Object> round(final int number, final List<Map<String, Object>> waves) {
        final Map<String, Object> round = new LinkedHashMap<>();
        round.put("round", number);
        round.put("waves", waves);
        return round;
    }

    private static void testGiantWarningSequence() {
        // Exact values from verify/2026-12-20_ufo_giant_warning_audio_analysis.md.
        eq("minecraft:entity.elder_guardian.curse", ElderGuardianWarningSequence.SOUND_ID,
                "shared warning sound id entity.elder_guardian.curse");
        eq(1.4f, ElderGuardianWarningSequence.PITCH, "warning pitch 1.4");
        eq(1.0f, ElderGuardianWarningSequence.VOLUME, "warning volume 1.0");
        eq(170, ElderGuardianWarningSequence.LEAD_TICKS, "15-sound sequence lead = 170 ticks (8.5 s)");
        eq(15, ElderGuardianWarningSequence.TOTAL_SOUNDS, "5 groups × 3 sounds = 15 sounds");
        eq(15, ElderGuardianWarningSequence.soundCount(), "soundCount = 15");
        eq(List.of(0, 5, 10, 40, 45, 50, 80, 85, 90, 120, 125, 130, 160, 165, 170),
                java.util.Arrays.stream(ElderGuardianWarningSequence.offsets()).boxed().toList(),
                "exact 15 tick list 0,5,10,40,45,50,80,85,90,120,125,130,160,165,170");
        eq(List.of(0, 40, 80, 120, 160),
                java.util.Arrays.stream(ElderGuardianWarningSequence.groupStartTicks()).boxed().toList(),
                "five group starts 0/40/80/120/160");
        eq(List.of(0, 5, 10),
                java.util.Arrays.stream(ElderGuardianWarningSequence.subOffsets()).boxed().toList(),
                "three sub-offsets 0/5/10 inside each group");
        eq(30, ElderGuardianWarningSequence.UFO_SILENCE_BEFORE_WAVE_TICKS,
                "R10 wave0 at 200 ticks leaves 30 ticks of silence after tick 170");
        final int[] offsets = ElderGuardianWarningSequence.offsets();
        eq(ElderGuardianWarningSequence.LEAD_TICKS, offsets[offsets.length - 1],
                "last sound tick equals lead 170");
        for (int i = 1; i < offsets.length; i++) {
            check(offsets[i] > offsets[i - 1], "sound offsets are strictly ascending");
            final int delta = offsets[i] - offsets[i - 1];
            if (i % 3 != 0) {
                eq(5, delta, "within-group spacing is 5 ticks");
            }
        }
        eq(30, offsets[3] - offsets[2], "gap between group 1 last (10) and group 2 first (40) = 30 ticks");
        eq(30, offsets[12] - offsets[11],
                "gap between last sound of group 4 (130) and first of group 5 (160) = 30 ticks");

        eq(0, ElderGuardianWarningSequence.UFO_START_TICK, "UFO warning starts at round tick 0");
        eq(10, ElderGuardianWarningSequence.UFO_WARNING_ROUND,
                "UFO animation + warning are R10 only (user 2026-12-21 19:28)");
        eq(List.of(), ElderGuardianWarningSequence.planUfoWarningStarts(9),
                "R9 has no UFO warning");
        eq(List.of(0), ElderGuardianWarningSequence.planUfoWarningStarts(10),
                "R10 UFO warning starts at tick 0 (UFO-only, never includes Giant triggers)");
        eq(List.of(), ElderGuardianWarningSequence.planUfoWarningStarts(11),
                "R11 has no UFO warning (animation + warning R10 only)");
        eq(List.of(), ElderGuardianWarningSequence.planUfoWarningStarts(30),
                "R30 has no UFO warning (R11+ airdrop rounds are silent)");
        eq(java.util.List.of(0, 5, 10), java.util.Arrays.stream(offsets, 0, 3).boxed().toList(),
                "first group ticks 0/5/10");
        eq(java.util.List.of(160, 165, 170), java.util.Arrays.stream(offsets, 12, 15).boxed().toList(),
                "last group ticks 160/165/170");

        // Task-28: Giant warnings are the ORIGINAL converted/cure sequence.
        eq("minecraft:entity.zombie_villager.converted", GiantWarningSequence.CONVERTED_SOUND_ID,
                "Giant converted sound id");
        eq("minecraft:entity.zombie_villager.cure", GiantWarningSequence.CURE_SOUND_ID,
                "Giant cure sound id");
        eq(180, GiantWarningSequence.WARNING_LEAD_TICKS, "Giant warning lead = 180 ticks (9.0 s)");
        eq(6, GiantWarningSequence.convertedCount(), "six converted plays");
        eq(List.of(0, 20, 40, 80, 100, 120),
                java.util.Arrays.stream(GiantWarningSequence.convertedOffsets()).boxed().toList(),
                "Giant converted offsets 0/20/40/80/100/120");
        eq(180, GiantWarningSequence.CURE_OFFSET_TICKS, "Giant cure at +180 ticks (= spawn)");
        eq(2.0f, GiantWarningSequence.CONVERTED_PITCH, "Giant converted pitch 2.0");
        eq(0.5f, GiantWarningSequence.CURE_PITCH, "Giant cure pitch 0.5");
        eq(1.0f, GiantWarningSequence.VOLUME, "Giant warning per-player volume 1.0");
        eq(20, GiantWarningSequence.startDelayTicks(200),
                "Giant wave at 200t -> warning starts 20t (cure lands at 200t)");
        eq(180, GiantWarningSequence.startDelayTicks(360),
                "Giant wave at 360t -> warning starts 180t (cure lands at 360t)");
        eq(-80, GiantWarningSequence.startDelayTicks(100),
                "Giant wave before 180t cannot carry the full warning (-80)");
        eq(0, GiantWarningSequence.startDelayTicks(180),
                "Giant wave exactly 180t starts at 0");
        check(GiantWarningSequence.fits(200) && GiantWarningSequence.fits(180),
                "Giant waves at/after 180t fit the 9 s warning");
        check(!GiantWarningSequence.fits(179) && !GiantWarningSequence.fits(100),
                "Giant waves before 180t are skipped");
        check(!ElderGuardianWarningSequence.SOUND_ID.equals(GiantWarningSequence.CONVERTED_SOUND_ID)
                        && !ElderGuardianWarningSequence.SOUND_ID.equals(
                        GiantWarningSequence.CURE_SOUND_ID),
                "UFO audio and Giant audio are different sound sets (task-28)");
    }

    private static void testUfoVisualRules() {
        eq(8, UfoVisualRules.BEAM_HEIGHT_DEFAULT, "beam_height constant default = 8 (lead-confirmed)");
        eq(0, UfoVisualRules.CENTER_X, "UFO centre x=0");
        eq(103, UfoVisualRules.CENTER_Y, "UFO centre y=103");
        eq(12, UfoVisualRules.CENTER_Z, "UFO centre z=12");
        eq(104, UfoVisualRules.BEAM_START_Y, "beam starts at y=104");
        eq(8, UfoVisualRules.columnCount(), "eight anchor/curtain columns");
        eq(1.0, UfoVisualRules.TOP_DENSITY, "top density 100% from user spec");
        eq(0.6, UfoVisualRules.MIDDLE_DENSITY, "middle density ~60% from user spec");
        eq(0.3, UfoVisualRules.BOTTOM_DENSITY, "bottom density ~30% from user spec");
        eq(0x00FF00, UfoVisualRules.PARTICLE_COLOR_RGB, "pure green particle default (source gives no RGB)");

        final java.util.Set<String> stones = new java.util.HashSet<>();
        for (final UfoVisualRules.Point p : UfoVisualRules.smoothStonePositions()) {
            eq(104, p.y(), "smooth_stone anchor is at y=104");
            check(stones.add(p.x() + "," + p.y() + "," + p.z()), "stone anchor is unique");
        }
        eq(8, stones.size(), "exactly eight smooth_stone anchors");
        for (final String expected : List.of(
                "-3,104,9", "3,104,9", "-3,104,15", "3,104,15",
                "-4,104,12", "4,104,12", "0,104,8", "0,104,16")) {
            check(stones.contains(expected), "smooth_stone anchor present: " + expected);
        }

        eq(1.0, UfoVisualRules.densityAtLayer(0, 8), "layer0 top density 1.0");
        eq(1.0, UfoVisualRules.densityAtLayer(2, 8), "layer2 still top third 1.0");
        eq(0.6, UfoVisualRules.densityAtLayer(3, 8), "layer3 middle third density 0.6");
        eq(0.6, UfoVisualRules.densityAtLayer(5, 8), "layer5 middle third density 0.6");
        eq(0.3, UfoVisualRules.densityAtLayer(6, 8), "layer6 bottom third density 0.3");
        eq(0.3, UfoVisualRules.densityAtLayer(7, 8), "layer7 bottom density 0.3");
        eq(0.0, UfoVisualRules.densityAtLayer(0, 0), "zero beam height has no panes");
        eq(8, UfoVisualRules.paneCountAtLayer(0, 8), "top layer = 8 panes (100% of 8 columns)");
        eq(5, UfoVisualRules.paneCountAtLayer(3, 8), "middle layer = round(0.6×8) = 5 panes");
        eq(2, UfoVisualRules.paneCountAtLayer(6, 8), "bottom layer = round(0.3×8) = 2 panes");
        eq(43, UfoVisualRules.defaultPanePositions().size(),
                "default height 8 curtain = 3×8 top + 3×5 middle + 2×2 bottom = 43 panes");
        eq(103, UfoVisualRules.paneY(0), "top pane layer y=103 (anchors occupy y=104; beam downwards)");
        eq(96, UfoVisualRules.bottomPaneY(8), "height 8 lowest pane y=96");

        final java.util.Set<String> columns = new java.util.HashSet<>();
        for (final int[] xz : UfoVisualRules.anchorColumns()) {
            columns.add(xz[0] + "," + xz[1]);
        }
        final java.util.Set<String> panes = new java.util.HashSet<>();
        for (final UfoVisualRules.Pane p : UfoVisualRules.defaultPanePositions()) {
            check(columns.contains(p.x() + "," + p.z()),
                    "pane is on one of the eight named anchor columns");
            check(p.y() >= 96 && p.y() <= 103, "default pane y stays in 96..103 below anchors");
            check(panes.add(p.x() + "," + p.y() + "," + p.z()), "pane position is unique");
        }
        eq(43, panes.size(), "all 43 default panes are distinct");
        final List<UfoVisualRules.Pane> taller = UfoVisualRules.panePositions(10);
        check(!taller.isEmpty() && UfoVisualRules.bottomPaneY(10) == 94,
                "beam_height is adjustable: height 10 extends panes down to y=94");
        check(UfoVisualRules.panePositions(10).stream().anyMatch(p -> p.y() == 94),
                "height 10 includes a pane at y=94");
        check(UfoVisualRules.panePositions(0).size() == UfoVisualRules.panePositions(1).size(),
                "beam_height <=0 clamps to one layer for safe placement");
    }

    private static void testRainbowArmorPalette() {
        eq(142, RainbowArmorPalette.size(), "DYE_AURORA palette has 142 frames (user attachment)");
        eq(2, RainbowArmorPalette.TICKS_PER_FRAME, "100 ms per frame = 2 ticks");
        eq(0x048F95, RainbowArmorPalette.colorAt(0), "frame 0 colour");
        eq(0x0E9696, RainbowArmorPalette.colorAt(1), "frame 1 colour");
        eq(RainbowArmorPalette.colorAt(141), RainbowArmorPalette.colorAt(0),
                "last frame == first frame (seamless loop)");
        eq(RainbowArmorPalette.colorAt(1), RainbowArmorPalette.colorAt(143), "colorAt wraps around");
        eq(RainbowArmorPalette.colorAt(0), RainbowArmorPalette.colorAt(-142), "negative frame wraps");
    }

    /**
     * 2026-12-20 endgame gap G-01: {@link EndgameRules} constants + helpers,
     * the bundled R101-R105 table entries and the pure-state R102 ammo
     * refill ({@link GameSession#refillAllAmmoForEndgame()}).
     */
    private static void testEndgameRules() throws Exception {
        // ---- R101 World Ender constants ----
        eq(5_000L, EndgameRules.WORLD_ENDER_WIPE_DELAY_MILLIS, "World Ender wipe delay 5.0 s (archived)");
        eq(100L, EndgameRules.WORLD_ENDER_WIPE_DELAY_TICKS, "5.0 s = 100 server ticks");
        eq(EndgameRules.WORLD_ENDER_WIPE_DELAY_MILLIS, EndgameRules.WORLD_ENDER_WIPE_DELAY_TICKS * 50L,
                "wipe ticks * 50 ms == wipe millis");
        eq(500.0, EndgameRules.WORLD_ENDER_HEALTH, "World Ender HP 500 (archived)");
        eq(ZombieKind.WORLD_ENDER.maxHealth(), EndgameRules.WORLD_ENDER_HEALTH,
                "EndgameRules HP matches ZombieKind.WORLD_ENDER");
        eq(20.0, EndgameRules.WORLD_ENDER_ARMOR, "World Ender 20 armour (archived NamuWiki cross-check)");
        eq("World Ender", EndgameRules.WORLD_ENDER_NAME, "World Ender display / killer name");
        eq(ZombieKind.WORLD_ENDER.displayName(), EndgameRules.WORLD_ENDER_NAME,
                "killer name matches the kind display name");
        eq(0.5, EndgameRules.WORLD_ENDER_SPAWN_X, "World Ender spawn x = 0.5 (midfield plaza centre) [remake]");
        eq(72.0, EndgameRules.WORLD_ENDER_SPAWN_Y, "World Ender spawn y = 72 (on the y71 sea_lantern / y72 carpet) [remake]");
        eq(12.5, EndgameRules.WORLD_ENDER_SPAWN_Z, "World Ender spawn z = 12.5 (Mid) [remake]");
        eq(180.0, (double) EndgameRules.WORLD_ENDER_SPAWN_YAW, "World Ender faces north toward the player spawn");
        check(Math.abs(EndgameRules.WORLD_ENDER_SPAWN_X) <= 2.0
                        && Math.abs(EndgameRules.WORLD_ENDER_SPAWN_Z - 12.0) <= 2.0,
                "spawn point is the midfield Mid plaza (near 0,12), not a window point");
        check(!EndgameRules.WORLD_ENDER_SPAWN_SUBTITLE.isBlank(), "World Ender spawn subtitle is set");
        check(!EndgameRules.WORLD_ENDER_WIPE_SUBTITLE.isBlank(), "World Ender wipe subtitle is set");
        check(!EndgameRules.WORLD_ENDER_WIPE_BROADCAST.isBlank(), "World Ender wipe broadcast line is set");

        // ---- R102-R105 paper Old One ----
        eq(102, EndgameRules.PAPER_OLD_ONE_FIRST_ROUND, "first paper Old One round is R102");
        eq(105, EndgameRules.FINAL_ROUND, "final round is R105");
        check(!EndgameRules.isPaperOldOneRound(101), "R101 is the World Ender, not a paper Old One");
        check(!EndgameRules.isPaperOldOneRound(60), "R60's Old One is the normal 250 HP kind");
        for (int r = 102; r <= 105; r++) {
            check(EndgameRules.isPaperOldOneRound(r), "R" + r + " is a paper Old One round");
        }
        check(!EndgameRules.isPaperOldOneRound(106), "R106 is past the end (not paper)");
        check(!EndgameRules.isPaperOldOneRound(0) && !EndgameRules.isPaperOldOneRound(-1),
                "non-positive rounds are not paper Old One rounds");
        eq(900.0, EndgameRules.PAPER_OLD_ONE_HEALTH, "paper Old One 900 HP (archived)");
        check(EndgameRules.PAPER_OLD_ONE_HEALTH > ZombieKind.THE_OLD_ONE.maxHealth(),
                "paper Old One is tankier than the normal 250 HP Old One");
        eq(3.0, EndgameRules.PAPER_OLD_ONE_ATTACK,
                "paper Old One attack 1.0 x 3 = 3.0 (2026-12-22 balance)");
        check(EndgameRules.PAPER_OLD_ONE_ATTACK < ZombieKind.THE_OLD_ONE.attackDamage(),
                "paper Old One still hits softer than the normal 9.0 Old One");
        eq("paper", EndgameRules.PAPER_OLD_ONE_HELD_ITEM, "paper Old One main-hand item id is paper");

        // ---- R102 ammo refill + R105 victory strings ----
        eq(102, EndgameRules.AMMO_REFILL_ROUND, "R102 is the ammo refill round");
        check(EndgameRules.isAmmoRefillRound(102), "isAmmoRefillRound(102)");
        check(!EndgameRules.isAmmoRefillRound(101) && !EndgameRules.isAmmoRefillRound(103)
                        && !EndgameRules.isAmmoRefillRound(104) && !EndgameRules.isAmmoRefillRound(105),
                "R101/R103/R104/R105 are not ammo refill rounds");
        eq("Ammo refilled!", EndgameRules.AMMO_REFILL_MESSAGE, "R102 ammo refill chat line [remake]");
        eq("You Win!", EndgameRules.VICTORY_TITLE, "R105 victory title You Win! (archived)");
        // 2026-12-23 user: victory and defeat settlements both use "坚持到了第 N 回合";
        // on defeat N = current display round - 1.
        eq("You survived to round 105!", EndgameRules.victorySubtitle(105),
                "R105 victory subtitle = You survived to round 105!");
        eq("You survived to round 60!", EndgameRules.victorySubtitle(60), "victory subtitle is dynamic");
        eq("You survived to round 105!", EndgameRules.victorySubtitle(105, "en"),
                "localised victory subtitle (en)");
        eq("你坚持到了第105回合！", EndgameRules.victorySubtitle(105, "zh"),
                "localised victory subtitle (zh)");
        eq("你坚持到了第105回合！", EndgameRules.settlementSubtitle(105, "zh"),
                "victory and defeat settlements share the same wording");
        eq(105, EndgameRules.settlementRounds(105, true), "victory counts the final round");
        eq(6, EndgameRules.settlementRounds(7, false), "defeat counts current round - 1");
        eq(0, EndgameRules.settlementRounds(1, false), "defeat on round 1 clamps to 0");
        eq(0, EndgameRules.settlementRounds(0, false), "defeat on round 0 clamps to 0");
        // All settlement titles stay 4 s; game-over/victory phase outlasts the
        // Ender Dragon death sound (~7.5 s), both outcomes play it.
        eq(4_000L, EndgameRules.SETTLEMENT_TITLE_STAY_MILLIS,
                "settlement title (game over + victory) stays 4 s");
        eq(150, EndgameRules.ENDER_DRAGON_DEATH_SOUND_TICKS,
                "Ender Dragon death sound ~7.5 s = 150 ticks [remake]");
        check(EndgameRules.SETTLEMENT_TITLE_STAY_MILLIS > 0L
                        && EndgameRules.ENDER_DRAGON_DEATH_SOUND_TICKS * 50L > 3_000L,
                "settlement hold (4 s) and dragon sound (7.5 s) are both longer than the old 3 s delay");
        check(EndgameRules.isFinalRound(105), "R105 is the final round");
        check(!EndgameRules.isFinalRound(104), "R104 is not the final round");

        // ---- wipe countdown helpers ----
        eq("5.0s", EndgameRules.wipeCountdownLabel(5_000L), "countdown label starts at 5.0s");
        eq("4.2s", EndgameRules.wipeCountdownLabel(4_200L), "countdown label 4.2s");
        eq("0.1s", EndgameRules.wipeCountdownLabel(100L), "countdown label 0.1s");
        eq("0.0s", EndgameRules.wipeCountdownLabel(0L), "countdown label 0.0s at the deadline");
        eq("0.0s", EndgameRules.wipeCountdownLabel(-250L), "negative remaining clamps to 0.0s");
        eq(2_500L, EndgameRules.remainingWipeMillis(10_000L, 7_500L), "remaining wipe millis 2500");
        eq(0L, EndgameRules.remainingWipeMillis(10_000L, 10_000L), "remaining wipe millis 0 at the deadline");
        eq(0L, EndgameRules.remainingWipeMillis(10_000L, 11_000L), "remaining wipe millis never negative");
        eq(0L, EndgameRules.remainingWipeMillis(0L, 500L), "no wipe deadline -> 0");
        check(!EndgameRules.isWipeDue(10_000L, 9_999L), "wipe not due 1 ms before the deadline");
        check(EndgameRules.isWipeDue(10_000L, 10_000L), "wipe due exactly at the deadline");
        check(EndgameRules.isWipeDue(10_000L, 10_001L), "wipe due after the deadline");
        check(!EndgameRules.isWipeDue(0L, 999_999L), "no deadline never wipes");

        // ---- bundled aa.yml R101-R105 structure (world_ender:1; the_old_one:1 x4) ----
        final Path aaPath = Path.of("plugin", "src", "main", "resources", "maps", "aa.yml");
        final MapDefinition map;
        try (var in = Files.newInputStream(aaPath)) {
            map = MapLoader.load(in);
        }
        final RoundDefinition r101 = map.round(101).orElseThrow();
        eq(1, r101.totalZombies(), "R101 has exactly 1 zombie");
        eq(1, r101.waveCount(), "R101 has a single wave");
        eq(1, countKind(r101, ZombieKind.WORLD_ENDER), "R101 spawns exactly 1 World Ender");
        eq(0, countKind(r101, ZombieKind.THE_OLD_ONE), "R101 has no Old One");
        for (int r = 102; r <= 105; r++) {
            final RoundDefinition rr = map.round(r).orElseThrow();
            eq(1, rr.totalZombies(), "R" + r + " has exactly 1 zombie");
            eq(1, countKind(rr, ZombieKind.THE_OLD_ONE), "R" + r + " spawns exactly 1 Old One (paper variant)");
            eq(0, countKind(rr, ZombieKind.WORLD_ENDER), "R" + r + " has no World Ender");
        }

        // ---- GameSession.refillAllAmmoForEndgame (R102 reward, pure state) ----
        final GamePlayer alice = new GamePlayer(new UUID(0L, 101L), "Alice");
        final GamePlayer bob = new GamePlayer(new UUID(0L, 102L), "Bob");
        final GameSession refill = new GameSession("aa", List.of(alice, bob));
        eq(WeaponState.FireResult.FIRED, alice.getPistol().tryFire(0L), "Alice fires her pistol once");
        eq(WeaponType.PISTOL.getMagazineSize() - 1, alice.getPistol().getAmmoInMagazine(),
                "pistol magazine 10 -> 9");
        eq(WeaponState.FireResult.FIRED, bob.getShotgun().tryFire(0L), "Bob fires his shotgun once");
        eq(WeaponType.SHOTGUN.getMagazineSize() - 1, bob.getShotgun().getAmmoInMagazine(),
                "shotgun magazine 5 -> 4");
        eq(0, refill.refillAllAmmoForEndgame(), "COUNTDOWN refuses the ammo refill (returns 0)");
        eq(WeaponType.PISTOL.getMagazineSize() - 1, alice.getPistol().getAmmoInMagazine(),
                "refused refill leaves Alice's magazine at 9");
        check(refill.markRunning(), "refill session enters RUNNING");
        check(refill.beginRound(102, 1), "refill session begins round 102");
        check(refill.markPlayerDowned(bob.getUuid()).justDowned(), "Bob is downed before the refill");
        eq(2, refill.refillAllAmmoForEndgame(), "RUNNING refill refills both participants (including downed Bob)");
        eq(WeaponType.PISTOL.getMagazineSize(), alice.getPistol().getAmmoInMagazine(),
                "Alice's pistol magazine is full again");
        eq(WeaponType.PISTOL.getReserveAmmo(), alice.getPistol().getReserveAmmo(),
                "Alice's pistol reserve is full again");
        eq(WeaponType.SHOTGUN.getMagazineSize(), bob.getShotgun().getAmmoInMagazine(),
                "Bob's shotgun magazine is full again (downed teammate)");
        eq(WeaponType.SHOTGUN.getReserveAmmo(), bob.getShotgun().getReserveAmmo(),
                "Bob's shotgun reserve is full again");
        check(alice.getKnife().isInfiniteAmmo(), "knife stays the infinite-ammo melee weapon");
        eq(0L, alice.getGold(), "refill gives no gold to Alice");
        eq(0L, bob.getGold(), "refill gives no gold to Bob");
        eq(2, refill.refillAllAmmoForEndgame(), "second refill is idempotent (returns 2, still full)");
        eq(WeaponType.PISTOL.getMagazineSize(), alice.getPistol().getAmmoInMagazine(),
                "pistol stays full after the second refill");
        check(refill.markGameOver(false), "refill test session goes to GAME_OVER");
        eq(0, refill.refillAllAmmoForEndgame(), "GAME_OVER refuses the ammo refill (returns 0)");
    }

    /**
     * 2026-12-20 16:0x: Space Blaster / Mini Space Blaster hit-scan bullet
     * (SpaceBlasterRules) — one high-damage shot every 4.5 s, 0° spread,
     * 16 block range; the Rainbow Zombie's RangedVolleyRules numbers are
     * pinned unchanged next to it.
     */
    private static void testSpaceBlasterRules() {
        check(SpaceBlasterRules.isSpaceBlaster(ZombieKind.SPACE_BLASTER),
                "space blaster rules: SPACE_BLASTER uses the bullet");
        check(SpaceBlasterRules.isSpaceBlaster(ZombieKind.MINI_SPACE_BLASTER),
                "space blaster rules: MINI_SPACE_BLASTER uses the bullet");
        check(!SpaceBlasterRules.isSpaceBlaster(ZombieKind.RAINBOW_ZOMBIE)
                        && !SpaceBlasterRules.isSpaceBlaster(ZombieKind.ALIEN),
                "space blaster rules: Rainbow / Alien are not Space Blasters");
        eq(8.0, SpaceBlasterRules.shotDamage(ZombieKind.SPACE_BLASTER),
                "space blaster rules: regular bullet damage 8.0 [remake]");
        eq(10.0, SpaceBlasterRules.shotDamage(ZombieKind.MINI_SPACE_BLASTER),
                "space blaster rules: mini bullet damage 10.0 [remake]");
        eq(0.0, SpaceBlasterRules.shotDamage(ZombieKind.RAINBOW_ZOMBIE),
                "space blaster rules: Rainbow does not use the Space Blaster damage");
        check(SpaceBlasterRules.SPACE_BLASTER_DAMAGE >= 6.0
                        && SpaceBlasterRules.SPACE_BLASTER_DAMAGE <= 8.0,
                "space blaster rules: regular damage inside the suggested 6.0-8.0 range");
        check(SpaceBlasterRules.SPACE_BLASTER_DAMAGE > RangedVolleyRules.SHOT_DAMAGE,
                "space blaster rules: single hit is higher than Rainbow's 3.0 bolt");
        check(SpaceBlasterRules.MINI_SPACE_BLASTER_DAMAGE > SpaceBlasterRules.SPACE_BLASTER_DAMAGE,
                "space blaster rules: mini hits harder than regular");
        check(SpaceBlasterRules.MINI_SPACE_BLASTER_DAMAGE < 20.0
                        && SpaceBlasterRules.SPACE_BLASTER_DAMAGE < 20.0,
                "space blaster rules: neither bullet one-shots a full-health 20 HP player");
        eq(4_500L, SpaceBlasterRules.VOLLEY_INTERVAL_MILLIS, "space blaster rules: 4.5 s between shots [remake]");
        eq(1L, (long) SpaceBlasterRules.VOLLEY_SIZE, "space blaster rules: one bullet per volley [remake]");
        eq(0L, (long) SpaceBlasterRules.SHOT_INTERVAL_TICKS, "space blaster rules: single shot, no intra-volley delay");
        eq(0L, (long) SpaceBlasterRules.shotDelayTicks(0), "space blaster rules: first shot delay 0");
        eq(4_500L, SpaceBlasterRules.nextVolleyAt(0L), "space blaster rules: nextVolleyAt(0) = 4500");
        check(SpaceBlasterRules.ready(1_000L, 1_000L) && !SpaceBlasterRules.ready(1_000L, 999L),
                "space blaster rules: ready() at the deadline, not before");
        eq(0.0, SpaceBlasterRules.SPREAD_DEGREES, "space blaster rules: 0 deg spread [remake, source 100% hit rate]");
        eq(16.0, SpaceBlasterRules.MAX_TARGET_DISTANCE, "space blaster rules: 16 block range [remake]");
        check(SpaceBlasterRules.MAX_TARGET_DISTANCE > RangedVolleyRules.MAX_TARGET_DISTANCE,
                "space blaster rules: out-ranges the Rainbow volley (16 > 12)");
        check(SpaceBlasterRules.inRange(256.0) && !SpaceBlasterRules.inRange(256.0001)
                        && !SpaceBlasterRules.inRange(-0.1) && !SpaceBlasterRules.inRange(Double.NaN),
                "space blaster rules: inRange bounds (256 sq = 16 blocks)");
        // Rainbow Zombie's volley numbers must stay exactly as they were.
        eq(5_000L, RangedVolleyRules.VOLLEY_INTERVAL_MILLIS, "space blaster rules: Rainbow interval stays 5.0 s");
        eq(3L, (long) RangedVolleyRules.VOLLEY_SIZE, "space blaster rules: Rainbow stays 3 bolts");
        eq(4L, (long) RangedVolleyRules.SHOT_INTERVAL_TICKS, "space blaster rules: Rainbow stays 4 ticks apart");
        eq(3.0, RangedVolleyRules.SHOT_DAMAGE, "space blaster rules: Rainbow bolt stays 3.0 damage");
        eq(2.0, RangedVolleyRules.SPREAD_DEGREES, "space blaster rules: Rainbow spread stays 2 deg");
        eq(12.0, RangedVolleyRules.MAX_TARGET_DISTANCE, "space blaster rules: Rainbow range stays 12 blocks");
    }

    /**
     * Task-35: Eye Hunter active bow rules in RangedVolleyRules, from the real
     * 1.8 EntityAIArrowAttack source: 15-block range, 20-tick continuous sight,
     * 20..60 tick distance-scaled cooldown, charge factor
     * clamp(distance/15, 0.1, 1.0), vanilla 1.8 skeleton arrow base damage
     * 2.0 * charge and launch speed 1.6. The server resolves the actual arrow
     * hit and the existing flat armor formula applies normally; there is NO
     * special diamond/netherite reduction and no player-description target.
     */
    private static void testTask35RangedRules() {
        eq(15.0, RangedVolleyRules.EYE_HUNTER_RANGE, "eye hunter: 15 block bow range");
        eq(20L, (long) RangedVolleyRules.EYE_HUNTER_SEE_TICKS, "eye hunter: 1 s (20 ticks) continuous sight before shooting");
        eq(20L, (long) RangedVolleyRules.EYE_HUNTER_MIN_COOLDOWN_TICKS, "eye hunter: minimum 20-tick cooldown");
        eq(60L, (long) RangedVolleyRules.EYE_HUNTER_MAX_COOLDOWN_TICKS, "eye hunter: maximum 60-tick cooldown");
        eq(2.0, RangedVolleyRules.EYE_HUNTER_ARROW_DAMAGE,
                "eye hunter: vanilla 1.8 skeleton base arrow damage multiplier 2.0");
        eq(1.6, RangedVolleyRules.EYE_HUNTER_ARROW_SPEED,
                "eye hunter: vanilla 1.8 skeleton arrow launch speed 1.6");
        eq(0.05, RangedVolleyRules.EYE_HUNTER_ARROW_GRAVITY,
                "vanilla arrow gravity 0.05/tick (geometry only)");
        check(Math.abs(RangedVolleyRules.eyeHunterArrowBaseDamage() - 2.0) < 1.0E-9,
                "eye hunter: full-charge Arrow#setDamage = vanilla 2.0 * 1.0 = 2.0");
        check(Math.abs(RangedVolleyRules.eyeHunterArrowBaseDamage(7.5) - 1.0) < 1.0E-9,
                "eye hunter: half-range charge 0.5 -> base damage 2.0 * 0.5 = 1.0");
        check(Math.abs(RangedVolleyRules.eyeHunterArrowBaseDamage(0.0) - 0.2) < 1.0E-9,
                "eye hunter: point-blank minimum charge 0.1 -> base damage 2.0 * 0.1 = 0.2");
        check(RangedVolleyRules.eyeHunterArrowBaseDamage(3.75)
                        < RangedVolleyRules.eyeHunterArrowBaseDamage(7.5)
                        && RangedVolleyRules.eyeHunterArrowBaseDamage(7.5)
                        < RangedVolleyRules.eyeHunterArrowBaseDamage(15.0),
                "eye hunter: vanilla 1.8 charge scaling grows with distance");
        check(RangedVolleyRules.eyeHunterInRange(0.0)
                        && RangedVolleyRules.eyeHunterInRange(225.0)
                        && !RangedVolleyRules.eyeHunterInRange(225.0001)
                        && !RangedVolleyRules.eyeHunterInRange(-0.1)
                        && !RangedVolleyRules.eyeHunterInRange(Double.NaN),
                "eye hunter: inRange is inclusive at 15 blocks (225 sq) and rejects invalid distances");
        eq(20L, (long) RangedVolleyRules.eyeHunterCooldownTicks(0.0), "eye hunter: cooldown 20 ticks at point blank");
        eq(30L, (long) RangedVolleyRules.eyeHunterCooldownTicks(3.75), "eye hunter: cooldown linear (quarter range = 30 ticks)");
        eq(40L, (long) RangedVolleyRules.eyeHunterCooldownTicks(7.5), "eye hunter: cooldown 40 ticks at half range");
        eq(60L, (long) RangedVolleyRules.eyeHunterCooldownTicks(15.0), "eye hunter: cooldown 60 ticks at 15 blocks");
        eq(60L, (long) RangedVolleyRules.eyeHunterCooldownTicks(99.0), "eye hunter: cooldown clamps above range");
        eq(20L, (long) RangedVolleyRules.eyeHunterCooldownTicks(-5.0), "eye hunter: cooldown clamps below zero");
        eq(20L, (long) RangedVolleyRules.eyeHunterCooldownTicks(Double.NaN), "eye hunter: NaN distance uses minimum cooldown");
        eq(1_000L, RangedVolleyRules.eyeHunterCooldownMillis(0.0), "eye hunter: 20 ticks = 1000 ms");
        eq(3_000L, RangedVolleyRules.eyeHunterCooldownMillis(15.0), "eye hunter: 60 ticks = 3000 ms");
        eq(0.1, RangedVolleyRules.eyeHunterChargeFactor(0.0), "eye hunter: charge factor lower clamp 0.1");
        eq(0.1, RangedVolleyRules.eyeHunterChargeFactor(-1.0), "eye hunter: negative distance charge lower clamp");
        eq(0.1, RangedVolleyRules.eyeHunterChargeFactor(Double.NaN), "eye hunter: NaN charge lower clamp");
        eq(0.5, RangedVolleyRules.eyeHunterChargeFactor(7.5), "eye hunter: charge factor = distance / 15");
        eq(1.0, RangedVolleyRules.eyeHunterChargeFactor(15.0), "eye hunter: charge factor upper clamp 1.0");
        eq(1.0, RangedVolleyRules.eyeHunterChargeFactor(99.0), "eye hunter: above-range charge clamps 1.0");
        eq(0.0, RangedVolleyRules.eyeHunterAimLift(0.0), "eye hunter: zero aim lift at point blank");
        eq(0.0, RangedVolleyRules.eyeHunterAimLift(Double.NaN), "eye hunter: NaN aim lift safe");
        check(RangedVolleyRules.eyeHunterAimLift(15.0) > 2.0
                        && RangedVolleyRules.eyeHunterAimLift(15.0) < 2.5,
                "eye hunter: aim lift compensates vanilla gravity at 15 blocks (~2.2)");
        check(RangedVolleyRules.eyeHunterAimLift(10.0)
                        < RangedVolleyRules.eyeHunterAimLift(15.0),
                "eye hunter: aim lift grows with distance");
    }

    /**
     * Task-38 Boss / elite pure rules: Old One gun/Puncher knockback immunity
     * predicate (4 Giants + The Old One only; Old One stays outside
     * isGiantKind), Giant multi-target candidate filter (every living,
     * in-range, unobstructed player is hit — not only the nearest; walls /
     * dead / out-of-range are excluded; nobody eligible -> none), the
     * pending-authority Iron Golem knockback path (disabled by default,
     * placeholder strength 0.0, no invented value), and regression pins for
     * unchanged elite values (18.0 Giant melee, 8.0/0.0 Iron Golem, Rainbow
     * Giant defence 7, Blaze/World Ender stationary, 5.0 s World Ender wipe,
     * R102 paper Old One, Sentinel airdrop kind).
     */
    private static void testTask38HeavyMobRules() {
        // --- Old One gun / Puncher knockback immunity (plugin-side only) ---
        check(ZombieRoundStats.isGunKnockbackImmune(ZombieKind.GIANT)
                        && ZombieRoundStats.isGunKnockbackImmune(ZombieKind.GIANT_IRON)
                        && ZombieRoundStats.isGunKnockbackImmune(ZombieKind.GIANT_DIAMOND)
                        && ZombieRoundStats.isGunKnockbackImmune(ZombieKind.RAINBOW_GIANT),
                "task-38: four Giant kinds stay gun-knockback immune (task-29)");
        check(ZombieRoundStats.isGunKnockbackImmune(ZombieKind.THE_OLD_ONE),
                "task-38: The Old One is gun-knockback immune (plugin-side)");
        check(!ZombieRoundStats.isGiantKind(ZombieKind.THE_OLD_ONE),
                "task-38: The Old One is NOT added to isGiantKind (Giant-only rules unchanged)");
        for (final ZombieKind kind : ZombieKind.values()) {
            eq(ZombieRoundStats.isGiantKind(kind) || kind == ZombieKind.THE_OLD_ONE,
                    ZombieRoundStats.isGunKnockbackImmune(kind),
                    "task-38: gun-knockback immunity == 4 Giants + Old One for " + kind.id());
        }
        check(!ZombieRoundStats.isGunKnockbackImmune(ZombieKind.ALIEN)
                        && !ZombieRoundStats.isGunKnockbackImmune(ZombieKind.SENTINEL)
                        && !ZombieRoundStats.isGunKnockbackImmune(ZombieKind.IRON_GOLEM)
                        && !ZombieRoundStats.isGunKnockbackImmune(ZombieKind.WORLD_ENDER),
                "task-38: other kinds keep normal gun knockback");
        check(!InstaKillRules.isImmune(ZombieKind.THE_OLD_ONE),
                "task-38: Insta Kill semantics unchanged (Old One not immune)");
        eq(ZombieRoundStats.NO_GIANT_DEFENSE_TABLE, ZombieRoundStats.defensePoints(ZombieKind.THE_OLD_ONE),
                "task-38: Old One does not inherit Giant defence points");
        eq(0.495, ZombieRoundStats.movementSpeed(ZombieKind.THE_OLD_ONE, 59),
                "task-38: Old One speed stays task-51's 0.495");

        // --- Giant multi-target candidate selection ---
        final double range = 4.5;
        check(HeavyMobRules.withinGiantMeleeRange(3.0, 4.0, 5.0),
                "task-38: Giant reach boundary inclusive");
        check(!HeavyMobRules.withinGiantMeleeRange(4.51, 0.0, range),
                "task-38: 4.51 blocks is outside the 4.5 Giant reach");
        final List<HeavyMobRules.GiantMeleeCandidate> candidates = List.of(
                new HeavyMobRules.GiantMeleeCandidate(0, 1.0, 0.0, true, true),
                new HeavyMobRules.GiantMeleeCandidate(1, -3.0, 3.0, true, true),
                new HeavyMobRules.GiantMeleeCandidate(2, 0.0, 4.0, true, false),
                new HeavyMobRules.GiantMeleeCandidate(3, 4.51, 0.0, true, true),
                new HeavyMobRules.GiantMeleeCandidate(4, 0.0, 0.0, false, true),
                new HeavyMobRules.GiantMeleeCandidate(5, 4.5, 0.0, true, true));
        eq(List.of(0, 1, 5), HeavyMobRules.giantMeleeTargets(range, candidates),
                "task-38: Giant sweep hits every living, in-range, unobstructed player (not only the nearest)");
        eq(List.of(), HeavyMobRules.giantMeleeTargets(range, List.of(
                        new HeavyMobRules.GiantMeleeCandidate(0, 0.0, 4.0, true, false),
                        new HeavyMobRules.GiantMeleeCandidate(1, 4.6, 0.0, true, true),
                        new HeavyMobRules.GiantMeleeCandidate(2, 0.0, 0.0, false, true))),
                "task-38: wall / out-of-range / dead candidates are never hit (no eligible -> no damage)");
        eq(List.of(), HeavyMobRules.giantMeleeTargets(range, List.of()),
                "task-38: empty candidate list -> no targets");
        check(HeavyMobRules.giantMeleeTargets(Double.NaN, candidates).isEmpty()
                        && HeavyMobRules.giantMeleeTargets(-1.0, candidates).isEmpty(),
                "task-38: invalid range -> no targets");

        // --- task-21 Iron Golem authoritative knockback: Vy 0.8 / Vxz 0.4 ---
        check(HeavyMobRules.IRON_GOLEM_KNOCKBACK_ENABLED,
                "task-21: Iron Golem knockback path is enabled with authoritative values");
        final HeavyMobRules.Velocity golemPush =
                HeavyMobRules.ironGolemKnockbackVelocity(3.0, 4.0);
        eq(0.8, golemPush.y(), "task-21: Iron Golem vertical knockback Vy = 0.8 blocks/tick");
        check(Math.abs(golemPush.x() - 0.4 * 3.0 / 5.0) < 1e-9,
                "task-21: horizontal knockback Vxz = 0.4 along the normalized direction (x)");
        check(Math.abs(golemPush.z() - 0.4 * 4.0 / 5.0) < 1e-9,
                "task-21: horizontal knockback Vxz = 0.4 along the normalized direction (z)");
        final HeavyMobRules.Velocity zeroDir =
                HeavyMobRules.ironGolemKnockbackVelocity(0.0, 0.0);
        eq(0.0, zeroDir.x(), "task-21: zero-length direction produces no push (x)");
        eq(0.0, zeroDir.y(), "task-21: zero-length direction produces no push (y)");
        eq(0.0, zeroDir.z(), "task-21: zero-length direction produces no push (z)");

        // --- unchanged values / regression pins ---
        eq(18.0, ZombieRoundStats.GIANT_MELEE_DAMAGE, "task-38: Giant melee stays 18.0");
        eq(0.0, ZombieKind.IRON_GOLEM.attackDamage(), "task-38: Iron Golem xAlign table attack stays 0.0");
        eq(0.0, ZombieRoundStats.effectiveAttackDamage(ZombieKind.IRON_GOLEM),
                "task-21: Iron Golem ATTACK_DAMAGE attribute stays 0.0 (manual 1.0-2.0 HP melee)");
        eq(7.0, ZombieRoundStats.defensePoints(ZombieKind.RAINBOW_GIANT),
                "task-38: Rainbow Giant defence stays 7.0");
        check(Math.abs(DamageReductionRules.armorReductionFactor(7.0, 6.0, 0.0) - 0.28) < 1e-9,
                "task-38: Rainbow Giant defence 7 -> 28% flat 1.8 reduction");
        check(!ZombieRoundStats.isStationaryKind(ZombieKind.BLAZE)
                        && ZombieRoundStats.isStationaryKind(ZombieKind.WORLD_ENDER),
                "task-21: Blaze is no longer stationary; World Ender stays fixed");
        eq(5_000L, EndgameRules.WORLD_ENDER_WIPE_DELAY_MILLIS, "task-38: World Ender wipe stays 5.0 s");
        eq(100L, EndgameRules.WORLD_ENDER_WIPE_DELAY_TICKS, "task-38: World Ender wipe stays 100 ticks");
        check(EndgameRules.isPaperOldOneRound(102) && !EndgameRules.isPaperOldOneRound(101),
                "task-38: R102 paper Old One boundary unchanged");
        check(UfoDropRules.isAirdropKind(ZombieKind.SENTINEL),
                "task-38: Sentinel remains an airdrop kind");
    }

    /** Sum of {@code kind} across all waves of {@code round} (0 when absent). */
    private static int countKind(final RoundDefinition round, final ZombieKind kind) {
        int total = 0;
        for (final WaveDefinition wave : round.waves()) {
            total += wave.zombies().getOrDefault(kind, 0);
        }
        return total;
    }

    public static void main(final String[] args) throws Exception {
        testGiantWarningSequence();
        testUfoVisualRules();
        testRainbowArmorPalette();
        testEndgameRules();
        testSpaceBlasterRules();
        testTask35RangedRules();
        testTask38HeavyMobRules();
        testPigZombieAlwaysAngryWiring();
        System.out.println("ZOMBIE_MECHANICS_SELFTEST_PASS=" + passed);
    }
}
