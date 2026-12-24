package io.github.zombiesaa.zombie;

import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.session.GameDifficulty;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure rules and provenance metadata for Dead End's monster profiles
 * (P7 R7-02).
 *
 * <p>Dead End reuses existing {@link ZombieKind} <b>slot ids</b> in its round
 * tables so no new enum constants are added to {@code ZombieKind} (keeping the
 * R0-04 characterization snapshot of {@code ZombieKind.values()} intact).
 * Each slot is mapped 1:1 to a dedicated {@code ZombieAppearance} id
 * ({@code de_*}) via the map's {@code zombie-skins}; a spawn whose
 * {@code zombie-skins} override resolved is tagged with
 * {@code zombiesaa_profile_<appearanceId>} and is driven by the DE profile
 * behaviour service instead of AA slot mechanics. AA has no
 * {@code zombie-skins} overrides and never carries these tags.</p>
 *
 * <p><b>Provenance.</b> Boss HP (Bombie 240/550/750, Inferno 330/550/750,
 * Broodmother 520/550/750 in N/H/R order) and Blaze HP (40/48/55) come from
 * {@code 02_数值表/DE_BB_PR_三图机制数值机器与特色武器探查.md} §1.5. Regular DE
 * mob HP/speed/attack values are <b>NOT published</b> in our sources; the
 * per-map {@code zombie-stats} tables for regular mobs are labelled
 * {@code [remake]} placeholders in {@code maps/deadend.yml}. Behaviour
 * constants not given by sources are marked {@code [remake]} below; sourced
 * numbers say {@code sourced}.</p>
 */
public final class DeadEndMobRules {
    // Profile (appearance) ids — all distinct from AA ZombieKind ids.
    public static final String P_ZOMBIE = "de_zombie";
    public static final String P_PIG_ZOMBIE = "de_pig_zombie";
    public static final String P_ZOMBIE_WOLF = "de_zombie_wolf";
    public static final String P_LIL_BOMBIE = "de_lil_bombie";
    public static final String P_EMPOWERED = "de_empowered_zombie";
    public static final String P_FIRE_ZOMBIE = "de_fire_zombie";
    public static final String P_MAGMA_ZOMBIE = "de_magma_zombie";
    public static final String P_BLAZE = "de_blaze";
    public static final String P_GUARDIAN_ZOMBIE = "de_guardian_zombie";
    public static final String P_ENDER_ZOMBIE = "de_ender_zombie";
    public static final String P_SKELEFISH = "de_skelefish";
    public static final String P_BOMBIE = "de_bombie";
    public static final String P_INFERNO = "de_inferno";
    public static final String P_BROODMOTHER = "de_broodmother";

    /**
     * Ordered 1:1 mapping of the 14 DE profile ids to the existing
     * {@link ZombieKind} slot used in {@code maps/deadend.yml} round tables.
     * Every slot's AA special hooks are either bypassed when a profile tag is
     * present or explicitly desired (e.g. Pig Zombie fire immunity/anger).
     */
    private static final Map<String, ZombieKind> PROFILE_SLOTS;
    static {
        final Map<String, ZombieKind> m = new LinkedHashMap<>();
        m.put(P_ZOMBIE, ZombieKind.ALIEN);
        m.put(P_PIG_ZOMBIE, ZombieKind.PIG_ZOMBIE);
        m.put(P_ZOMBIE_WOLF, ZombieKind.ZOMBIE_WOLF);
        m.put(P_LIL_BOMBIE, ZombieKind.DA_BOMB);
        m.put(P_EMPOWERED, ZombieKind.SENTINEL);
        m.put(P_FIRE_ZOMBIE, ZombieKind.SPACE_GRUNT);
        m.put(P_MAGMA_ZOMBIE, ZombieKind.EARTHWORM);
        m.put(P_BLAZE, ZombieKind.BLAZE);
        m.put(P_GUARDIAN_ZOMBIE, ZombieKind.GUARDIAN_ZOMBIE);
        m.put(P_ENDER_ZOMBIE, ZombieKind.THE_OLD_ONE);
        m.put(P_SKELEFISH, ZombieKind.EYE_HUNTER);
        m.put(P_BOMBIE, ZombieKind.MOLTEN_ZOMBIE);
        m.put(P_INFERNO, ZombieKind.FIRE_LORD);
        m.put(P_BROODMOTHER, ZombieKind.WORM_ZOMBIE);
        PROFILE_SLOTS = Collections.unmodifiableMap(m);
    }

    /** Round-table game type names (02_数值表/全地图刷怪机制.json) -> DE profile id. */
    private static final Map<String, String> GAME_TYPE_TO_PROFILE;
    static {
        final Map<String, String> m = new LinkedHashMap<>();
        m.put("Zombie", P_ZOMBIE);
        m.put("PigZombie", P_PIG_ZOMBIE);
        m.put("ZombieWolf", P_ZOMBIE_WOLF);
        m.put("LilBombie", P_LIL_BOMBIE);
        m.put("EmpoweredZombie", P_EMPOWERED);
        m.put("FireZombie", P_FIRE_ZOMBIE);
        m.put("MagmaZombie", P_MAGMA_ZOMBIE);
        m.put("Blaze", P_BLAZE);
        m.put("GuardianZombie", P_GUARDIAN_ZOMBIE);
        m.put("EnderZombie", P_ENDER_ZOMBIE);
        // Fandom lists the bow skeleton as "Skeleton (Vex-like head)";
        // zombiesutils/community tables also call it "Skelefish". Both map to
        // the same DE bow-archer profile and share one slot.
        m.put("Skelefish", P_SKELEFISH);
        m.put("Skeleton", P_SKELEFISH);
        m.put("Bombie", P_BOMBIE);
        m.put("Inferno", P_INFERNO);
        m.put("Broodmother", P_BROODMOTHER);
        GAME_TYPE_TO_PROFILE = Collections.unmodifiableMap(m);
    }

    private DeadEndMobRules() {
    }

    // ---------------------------------------------------------- boss stats
    /** Bombie HP: EZ 240 / NORMAL 550 / RIP 750 (sourced, N/H/R). */
    public static final double BOMBIE_HP_EZ = 240.0;
    public static final double BOMBIE_HP_NORMAL = 550.0;
    public static final double BOMBIE_HP_RIP = 750.0;
    /** Inferno HP: EZ 330 / NORMAL 550 / RIP 750 (sourced). */
    public static final double INFERNO_HP_EZ = 330.0;
    public static final double INFERNO_HP_NORMAL = 550.0;
    public static final double INFERNO_HP_RIP = 750.0;
    /** Broodmother HP: EZ 520 / NORMAL 550 / RIP 750 (sourced). */
    public static final double BROODMOTHER_HP_EZ = 520.0;
    public static final double BROODMOTHER_HP_NORMAL = 550.0;
    public static final double BROODMOTHER_HP_RIP = 750.0;
    /** DE Blaze HP: EZ 40 / NORMAL 48 / RIP 55 (sourced N/H/R). */
    public static final double BLAZE_HP_EZ = 40.0;
    public static final double BLAZE_HP_NORMAL = 48.0;
    public static final double BLAZE_HP_RIP = 55.0;

    /** Sourced boss HP for a boss profile at a difficulty, or -1 for non-boss. */
    public static double bossHealth(final String profileId, final GameDifficulty difficulty) {
        final GameDifficulty d = difficulty == null ? GameDifficulty.NORMAL : difficulty;
        return switch (profileId == null ? "" : profileId) {
            case P_BOMBIE -> switch (d) {
                case EZ -> BOMBIE_HP_EZ;
                case NORMAL -> BOMBIE_HP_NORMAL;
                case RIP -> BOMBIE_HP_RIP;
            };
            case P_INFERNO -> switch (d) {
                case EZ -> INFERNO_HP_EZ;
                case NORMAL -> INFERNO_HP_NORMAL;
                case RIP -> INFERNO_HP_RIP;
            };
            case P_BROODMOTHER -> switch (d) {
                case EZ -> BROODMOTHER_HP_EZ;
                case NORMAL -> BROODMOTHER_HP_NORMAL;
                case RIP -> BROODMOTHER_HP_RIP;
            };
            default -> -1.0;
        };
    }

    /** Sourced Blaze HP for a difficulty (40 / 48 / 55). */
    public static double blazeHealth(final GameDifficulty difficulty) {
        final GameDifficulty d = difficulty == null ? GameDifficulty.NORMAL : difficulty;
        return switch (d) {
            case EZ -> BLAZE_HP_EZ;
            case NORMAL -> BLAZE_HP_NORMAL;
            case RIP -> BLAZE_HP_RIP;
        };
    }

    // --------------------------------------------------- behaviour constants
    /** Bombie explosion cadence [sourced band 1.3–1.4 s, upper endpoint chosen; Fandom also says ~2 s]. */
    public static final long BOMBIE_EXPLOSION_INTERVAL_MILLIS = 1_400L;
    /** Bombie summon cadence: 5 s (sourced: "每 5 秒生成一只 Lil' Bombie"). */
    public static final long BOMBIE_SUMMON_INTERVAL_MILLIS = 5_000L;
    /** [remake] Cap on live Lil' Bombie summons owned by one Bombie boss, to prevent unbounded flooding. */
    public static final int BOMBIE_SUMMON_CAP = 6;
    /** [remake] Bombie boss blast radius / centre-to-edge damage (player-only, no block damage). */
    public static final double BOMBIE_BLAST_RADIUS = 4.0;
    public static final double BOMBIE_BLAST_MAX_DAMAGE = 10.0;
    public static final double BOMBIE_BLAST_MIN_DAMAGE = 5.0;
    /** [remake] Li'l Bombie death blast radius / damage (source only says "death explodes"). */
    public static final double LIL_BOMBIE_BLAST_RADIUS = 3.0;
    public static final double LIL_BOMBIE_BLAST_MAX_DAMAGE = 8.0;
    public static final double LIL_BOMBIE_BLAST_MIN_DAMAGE = 4.0;

    /** Fire Zombie melee ignite ticks: ~4 s = 80 ticks (sourced "附魔火焰棒点燃约 4s"). */
    public static final int FIRE_ZOMBIE_BURN_TICKS = 80;
    /** Inferno melee ignite ticks [remake: reuses the 4 s fire burn convention]. */
    public static final int INFERNO_BURN_TICKS = 80;
    /** Inferno fireball volley max size: 5 (sourced "一次最多 5 个火球"). */
    public static final int INFERNO_VOLLEY_COUNT = 5;
    /** [remake] Inferno volley cooldown and per-shot spacing (source gives no cooldown). */
    public static final long INFERNO_VOLLEY_COOLDOWN_MILLIS = 4_500L;
    public static final long INFERNO_SHOT_INTERVAL_MILLIS = 140L;
    /** [remake] Inferno fireball range and ground-trail settings. */
    public static final double INFERNO_FIREBALL_RANGE = 26.0;
    /** Sourced trail duration ~2 s ("移动留火约 2s"); trail is particles + timed burn aura, never real FIRE blocks. */
    public static final long INFERNO_TRAIL_DURATION_MILLIS = 2_000L;
    public static final double INFERNO_TRAIL_RADIUS = 1.2;
    public static final int INFERNO_TRAIL_BURN_TICKS = 30;
    public static final double INFERNO_TRAIL_DAMAGE = 1.0;

    /** Guardian Zombie DE laser cadence [remake: reuses the AA G-02 laser numbers]. */
    public static final long GUARDIAN_LASER_INTERVAL_MILLIS = 3_500L;
    public static final long LASER_RETRY_INTERVAL_MILLIS = 500L;
    public static final double GUARDIAN_LASER_RANGE = 12.0;
    public static final double GUARDIAN_LASER_DAMAGE = 5.0;
    /** Broodmother: simultaneous lasers at all attackable players (sourced target rule); interval/range [remake]. */
    public static final long BROODMOTHER_LASER_INTERVAL_MILLIS = 3_500L;
    public static final double BROODMOTHER_LASER_RANGE = 18.0;
    public static final double BROODMOTHER_LASER_DAMAGE = 5.0;

    /** Magma Zombie death split: 3 magma cubes (sourced); child HP < 6 (sourced ceiling). */
    public static final int MAGMA_SPLIT_COUNT = 3;
    /** [remake] Exact HP inside the sourced "<6 HP" rule. */
    public static final double MAGMA_CHILD_HP = 5.0;
    /** [remake] Small magma-cube NBT Size (1 → tiny cube, not the AA Size-9 blob). */
    public static final int MAGMA_CHILD_SIZE = 1;
    public static final double MAGMA_CHILD_ATTACK = 2.0;
    /** [remake] Proximity radius for "在窗口内被击杀则不生成岩浆怪" (no exact block radius in source). */
    public static final double MAGMA_WINDOW_NO_SPLIT_DISTANCE = 4.0;

    /** Ender Zombie death summon [remake: Fandom says "死亡时生成末影螨" without count/HP]. */
    public static final int ENDER_SUMMON_COUNT = 2;
    public static final double ENDERMITE_HP = 10.0;
    public static final double ENDERMITE_ATTACK = 2.0;

    private static final Set<String> BOSS_PROFILES = Set.of(P_BOMBIE, P_INFERNO, P_BROODMOTHER);
    private static final Set<String> KNOCKBACK_IMMUNE_PROFILES = Set.of(
            P_BOMBIE, P_INFERNO, P_BROODMOTHER, P_ENDER_ZOMBIE);

    public static boolean isProfileId(final String profileId) {
        return profileId != null && PROFILE_SLOTS.containsKey(profileId);
    }

    public static boolean isBossProfile(final String profileId) {
        return profileId != null && BOSS_PROFILES.contains(profileId);
    }

    /** Knockback immunity for DE profiles ("免击退" on Bombie/Inferno + Fandom Ender Zombie/Boss). */
    public static boolean isKnockbackImmuneProfile(final String profileId) {
        return profileId != null && KNOCKBACK_IMMUNE_PROFILES.contains(profileId);
    }

    /** Existing {@link ZombieKind} slot for a DE profile id, or null when unknown. */
    public static ZombieKind slotForProfile(final String profileId) {
        return profileId == null ? null : PROFILE_SLOTS.get(profileId);
    }

    /** All DE profile ids in deterministic order. */
    public static List<String> profileIds() {
        return List.copyOf(PROFILE_SLOTS.keySet());
    }

    /** Existing {@link ZombieKind} slot for a round-table game type name, or null. */
    public static ZombieKind slotForGameType(final String gameType) {
        final String profile = profileForGameType(gameType);
        return profile == null ? null : PROFILE_SLOTS.get(profile);
    }

    /** DE profile id for a round-table game type name (supports both Skelefish and Skeleton names), or null. */
    public static String profileForGameType(final String gameType) {
        return gameType == null ? null : GAME_TYPE_TO_PROFILE.get(gameType.trim());
    }

    /** All game-type aliases in deterministic order (for generator/tests). */
    public static Map<String, String> gameTypeToProfile() {
        return GAME_TYPE_TO_PROFILE;
    }

    /**
     * Pure linear fall-off blast damage: {@code maxDamage} at distance 0 down to
     * {@code minDamage} at the radius boundary, 0 outside the radius.
     */
    public static double blastDamage(final double distance, final double radius,
                                     final double maxDamage, final double minDamage) {
        if (!Double.isFinite(distance) || distance < 0.0 || radius <= 0.0 || distance > radius) {
            return 0.0;
        }
        final double t = distance / radius;
        final double value = maxDamage - (maxDamage - minDamage) * t;
        return Math.max(0.0, value);
    }

    /** Magma Zombie split gate: false when killed within the window zone or when distance is invalid. */
    public static boolean shouldSplitMagma(final double nearestWindowDistance) {
        // NaN means unknown/invalid measurement -> refuse split; +Infinity
        // means no windows exist -> split allowed (like open-area spawns).
        return !Double.isNaN(nearestWindowDistance)
                && nearestWindowDistance > MAGMA_WINDOW_NO_SPLIT_DISTANCE;
    }

    /**
     * Nearest Euclidean 3D distance from a point to a list of window anchor
     * coordinates (each {@code double[]{x,y,z}}); {@link Double#POSITIVE_INFINITY}
     * when no anchors exist. Pure JDK so window-zone suppression is unit-testable.
     */
    public static double nearestWindowDistance(final double x, final double y, final double z,
                                               final List<double[]> windowAnchors) {
        if (windowAnchors == null || windowAnchors.isEmpty()) {
            return Double.POSITIVE_INFINITY;
        }
        double best = Double.POSITIVE_INFINITY;
        for (final double[] a : windowAnchors) {
            if (a == null || a.length < 3) {
                continue;
            }
            final double dx = a[0] - x;
            final double dy = a[1] - y;
            final double dz = a[2] - z;
            final double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < best) {
                best = d;
            }
        }
        return best;
    }

    /** Window anchors (board-block positions + trigger) from plain int triples for pure tests. */
    public static List<double[]> anchorsFromIntTriples(final List<int[]> triples) {
        final List<double[]> out = new ArrayList<>();
        if (triples != null) {
            for (final int[] t : triples) {
                if (t != null && t.length >= 3) {
                    out.add(new double[]{t[0], t[1], t[2]});
                }
            }
        }
        return List.copyOf(out);
    }

    /**
     * Symmetric horizontal spread (in degrees) around 0 for a multi-projectile
     * volley: for 5 shots and total spread 16°, returns
     * {@code [-8, -4, 0, 4, 8]} by shot index. Out-of-range indices clamp.
     */
    public static double fanAngleDegrees(final int shotIndex, final int count, final double totalSpreadDegrees) {
        if (count <= 1) {
            return 0.0;
        }
        final int idx = Math.max(0, Math.min(count - 1, shotIndex));
        return -totalSpreadDegrees / 2.0 + totalSpreadDegrees * idx / (double) (count - 1);
    }

    /** Offset {dx, dz} at {@code angleRadians} and horizontal distance {@code radius}. */
    public static double[] splitOffset(final int index, final double radius, final double angleRadians) {
        return new double[]{Math.cos(angleRadians) * radius, Math.sin(angleRadians) * radius};
    }
}
