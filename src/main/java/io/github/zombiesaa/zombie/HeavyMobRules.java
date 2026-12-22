package io.github.zombiesaa.zombie;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-JDK rules for the Boss / elite mechanics of task-38:
 *
 * <ul>
 *   <li><b>Giant melee multi-target</b> — {@link #giantMeleeTargets(double, List)}
 *       takes the candidates gathered by {@code ZombieManager.tickHeavyChasers}
 *       (all session participants with their horizontal offset, living flag and
 *       per-player chest-to-eye line-of-sight result) and returns <b>every</b>
 *       eligible player index, not just the nearest one. The runtime keeps the
 *       existing {@code GIANT_ATTACK_RANGE = 4.5}, {@code 1000 ms} cooldown and
 *       {@code 18.0} damage (xAlign 50.0 − Weakness 8 × 4.0) unchanged; this
 *       helper only decides who is inside the same swing.</li>
 *   <li><b>Iron Golem knockback + melee</b> — task-22 / user 2026-12-21 11:05
 *       authoritative correction: Attack Power 0.0 with high Strength, melee
 *       damage {@code max(1.0, Strength/100)} = 1.0–2.0 HP
 *       ({@link StrengthRules#ironGolemMeleeDamage(int, int, int)}), vertical
 *       knockback {@code Vy = 0.8} and ordinary horizontal knockback
 *       {@code Vxz = 0.4} blocks/tick
 *       ({@link StrengthRules#IRON_GOLEM_KNOCKBACK_Y} /
 *       {@link StrengthRules#IRON_GOLEM_KNOCKBACK_XZ}). Aggro 16 blocks,
 *       melee reach 2.0 blocks, attack CD 1.5 s (constants in
 *       {@code ZombieManager}). The old 1.45 horizontal / 0.65 vertical
 *       design is superseded and never used.</li>
 *   <li><b>Iron Golem Strength source</b> — user-authoritative 18-row
 *       per-round / per-wave carry-forward table (2026-12-21 18:30) in
 *       {@link StrengthRules}: HP / speed / Strength (and therefore the melee
 *       damage above) are looked up by {@code (round, wave)} with no
 *       interpolation (R41 W1 1.0, R41 W2/W3 1.2, R46–R47 W1/W2 1.5, R47/R52 W3
 *       1.2, R54 2.0, R68/R70 1.0, R78+ 1.44). See {@link StrengthRules} for
 *       the full table and wave-resolution rules; this class only supplies
 *       the knockback vector and Giant target selection.</li>
 * </ul>
 */
public final class HeavyMobRules {
    /**
     * Task-22: Iron Golem knockback is now <b>enabled</b> with the authoritative
     * vanilla-derived vector (Vy 0.8 / Vxz 0.4 blocks per tick). Kept as a
     * constant so the runtime path can be asserted by tests.
     */
    public static final boolean IRON_GOLEM_KNOCKBACK_ENABLED = true;

    private HeavyMobRules() {
    }

    // ------------------------------------------------------------------
    // Giant melee multi-target (task-38)
    // ------------------------------------------------------------------

    /**
     * One candidate participant for a Giant's manual melee sweep. Pure data
     * gathered by the runtime: {@code index} maps back to the runtime's
     * player list; {@code dx}/{@code dz} are horizontal offsets from the
     * Giant's feet; {@code alive} is false for a downed / dead / offline /
     * spectator player or one in another world; {@code lineOfSight} is the
     * per-player chest-to-eye block-ray result.
     */
    public record GiantMeleeCandidate(int index, double dx, double dz, boolean alive,
                                      boolean lineOfSight) {
    }

    /**
     * True when a horizontal offset {@code (dx, dz)} lies inside the Giant's
     * melee reach. Non-finite offsets or a non-positive/NaN range are never in
     * range.
     */
    public static boolean withinGiantMeleeRange(final double dx, final double dz, final double range) {
        if (!Double.isFinite(dx) || !Double.isFinite(dz) || !Double.isFinite(range) || range <= 0.0) {
            return false;
        }
        return dx * dx + dz * dz <= range * range;
    }

    /**
     * Returns the {@code index} of <b>every</b> candidate that is alive,
     * inside the Giant's horizontal melee range and unobstructed (line of
     * sight), in the original candidate order. The old single-target code
     * damaged only the nearest player; a multi-target swing now hits the whole
     * returned list once. A candidate that is not alive, is out of range or is
     * behind a wall is excluded — no splash through walls and no damage when
     * the returned list is empty.
     */
    public static List<Integer> giantMeleeTargets(final double range,
                                                  final List<GiantMeleeCandidate> candidates) {
        if (candidates == null || candidates.isEmpty()
                || !Double.isFinite(range) || range <= 0.0) {
            return List.of();
        }
        final List<Integer> targets = new ArrayList<>(candidates.size());
        for (final GiantMeleeCandidate candidate : candidates) {
            if (candidate == null || !candidate.alive() || !candidate.lineOfSight()) {
                continue;
            }
            if (withinGiantMeleeRange(candidate.dx(), candidate.dz(), range)) {
                targets.add(candidate.index());
            }
        }
        return List.copyOf(targets);
    }

    // ------------------------------------------------------------------
    // Iron Golem knockback math (task-22, enabled)
    // ------------------------------------------------------------------

    /** Resulting player velocity after the (pending-authority) Iron Golem push. */
    public record Velocity(double x, double y, double z) {
    }

    /**
     * Authoritative Iron Golem knockback vector: horizontal
     * {@link StrengthRules#IRON_GOLEM_KNOCKBACK_XZ} (0.4) along the normalized
     * direction from the golem to the player ({@code dx = playerX - golemX},
     * {@code dz = playerZ - golemZ}) and vertical
     * {@link StrengthRules#IRON_GOLEM_KNOCKBACK_Y} (0.8). This replaces the
     * earlier rejected 1.45/0.65 design.
     *
     * <p>A non-finite or zero-length direction returns the zero vector (never a
     * random push); the caller then leaves the player untouched.</p>
     */
    public static Velocity ironGolemKnockbackVelocity(final double dx, final double dz) {
        if (!Double.isFinite(dx) || !Double.isFinite(dz)) {
            return new Velocity(0.0, 0.0, 0.0);
        }
        final double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-4) {
            return new Velocity(0.0, 0.0, 0.0);
        }
        final double scale = StrengthRules.IRON_GOLEM_KNOCKBACK_XZ / length;
        return new Velocity(dx * scale, StrengthRules.IRON_GOLEM_KNOCKBACK_Y, dz * scale);
    }

    // ------------------------------------------------------------------
    // Giant spawn clearance (task-36: east-window wedge)
    // ------------------------------------------------------------------
    //
    // 2026-12-21 19:33 user feedback: a Giant stays stuck by the Park
    // Entrance east window `win_parkentrance_e1`. Root cause (live RCON +
    // decoded map evidence): `ZombieManager.pickGiantSpawnLocation` only
    // validated the 1x2 feet/head column for a 3.6 x 10.8 Giant. Around the
    // plaza spawn point (10,71,12) +/- 1, the jitter columns at x=10.5/11.5
    // put the Giant's hitbox inside the east window's overhead barrier box
    // (barrier + red_terracotta/red_wool at x=12..17, y=74..86, z=7..16):
    // the Giant spawned wedged (live sample: Motion 0 at (10.80,71,13.20)
    // for its whole 128.7 s lifetime) or suffocated in the red blocks
    // (live log: `suffocated in a wall` at (11.20,71,11.99)). The hall floor
    // at x>=9 is y=71 while x=7..8 is the raised y=72 terrace, so the gap
    // between terrace and window box is only 3.0 blocks wide - narrower than
    // the Giant's 3.6-block hitbox.
    //
    // The helper below is pure JDK: the runtime supplies a probe returning
    // the highest collision-box top (world Y) of a block, or
    // NEGATIVE_INFINITY when the block has no collision shape. A collision
    // only blocks the spawn when it rises more than the Giant's step height
    // (1.0, set on spawn in ZombieManager) above its feet: the 1-block
    // terrace at x=7..8 and floor slabs/carpets are steppable, the window's
    // barrier/red blocks at y>=74 are not.

    /** Vanilla Giant hitbox width (blocks); same value documented on GIANT_ATTACK_RANGE. */
    public static final double GIANT_HITBOX_WIDTH = 3.6;
    /** Vanilla Giant hitbox height (blocks), see HANDOFF §43.5 / verify D6. */
    public static final double GIANT_HITBOX_HEIGHT = 10.8;
    /** Step height given to every Giant at spawn (`Attribute.STEP_HEIGHT = 1.0`). */
    public static final double GIANT_STEP_HEIGHT = 1.0;

    /**
     * Read-only block-collision view used by {@link #giantSpawnClear}. Returns
     * the highest collision-box top (world Y) of the block at the given cell,
     * or {@link Double#NEGATIVE_INFINITY} when the block has no collision
     * shape at all (air, grass, flowers, ...). Carpet returns its 0.0625-high
     * top; a full block at cell y returns {@code y + 1.0}.
     */
    @FunctionalInterface
    public interface GiantSpawnProbe {
        double collisionTop(int x, int y, int z);
    }

    /**
     * True when a Giant standing with its feet at {@code feetY} and its centre
     * at {@code (centerX, centerZ)} has no unsteppable block collision inside
     * its 3.6 x 10.8 hitbox. A block counts as blocking only when a collision
     * box top is strictly above {@code feetY + GIANT_STEP_HEIGHT} (1.0); the
     * 1-block plaza terrace, slabs, carpets and passable plants are therefore
     * allowed. Null/non-finite input is never a clear spawn.
     */
    public static boolean giantSpawnClear(final GiantSpawnProbe probe, final double centerX,
                                          final double feetY, final double centerZ) {
        if (probe == null || !Double.isFinite(centerX) || !Double.isFinite(feetY)
                || !Double.isFinite(centerZ)) {
            return false;
        }
        final double epsilon = 1.0E-9;
        final double half = GIANT_HITBOX_WIDTH * 0.5;
        final double loX = centerX - half;
        final double hiX = centerX + half;
        final double loZ = centerZ - half;
        final double hiZ = centerZ + half;
        final double topY = feetY + GIANT_HITBOX_HEIGHT;
        final double blockTopLimit = feetY + GIANT_STEP_HEIGHT + epsilon;
        final int minX = (int) Math.floor(loX + epsilon);
        final int maxX = (int) Math.ceil(hiX - epsilon) - 1;
        final int minZ = (int) Math.floor(loZ + epsilon);
        final int maxZ = (int) Math.ceil(hiZ - epsilon) - 1;
        final int minY = (int) Math.floor(feetY + epsilon);
        final int maxY = (int) Math.ceil(topY - epsilon) - 1;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = minY; y <= maxY; y++) {
                    if (probe.collisionTop(x, y, z) > blockTopLimit) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * 2026-12-21 21:xx user ("铁傀儡击飞索敌应当有y轴限制"): whether an Iron Golem
     * may acquire a player at the given offset. Recognition (Follow Range 16.0)
     * still bounds the full 3-D distance; additionally the vertical offset
     * {@code |dy|} must not exceed {@code maxVertical} so the golem never locks
     * onto a player on another floor / across a ceiling. Non-finite offsets or
     * non-positive limits are never eligible.
     *
     * @param dx          player x - golem x
     * @param dy          player y - golem y
     * @param dz          player z - golem z
     * @param range       Follow Range (16.0), measured as 3-D centre distance
     * @param maxVertical maximum allowed {@code |dy|} ([remake] band)
     */
    public static boolean ironGolemCanTargetPlayer(final double dx, final double dy, final double dz,
                                                   final double range, final double maxVertical) {
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)
                || !(range > 0.0) || !(maxVertical >= 0.0)) {
            return false;
        }
        if (Math.abs(dy) > maxVertical) {
            return false;
        }
        return dx * dx + dy * dy + dz * dz <= range * range;
    }
}

