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
 *       melee reach 2.2 blocks, attack CD 1.5 s (constants in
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
}
