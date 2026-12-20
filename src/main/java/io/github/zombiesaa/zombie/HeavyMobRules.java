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
 *   <li><b>Iron Golem knockback</b> — no authoritative strength value exists in
 *       the archive (tofix3/Fandom only say the Iron Golem "mostly deals
 *       knockback" / launches players). Per the user's strict-real-numbers
 *       rule the mechanism is written as an independent path but is
 *       <b>disabled by default</b> ({@link #PENDING_AUTHORITY_IRON_GOLEM_KNOCKBACK_ENABLED}
 *       {@code = false}) with a placeholder strength of {@code 0.0}; the
 *       {@link #ironGolemKnockbackVelocity} math is only exercised by pure
 *       tests with a synthetic strength and never runs in combat until an
 *       authoritative value/flag is supplied. Damage itself stays at
 *       {@link ZombieRoundStats#IRON_GOLEM_MELEE_DAMAGE} (8.0; xAlign Attack
 *       Power 0.0).</li>
 * </ul>
 */
public final class HeavyMobRules {
    /**
     * Task-38 Iron Golem knockback switch — <b>pending authority, OFF</b>.
     * No real knockback strength value is available; the path in
     * {@code GameManager.handleEntityDamage} returns immediately while this
     * is {@code false}, so it never changes combat.
     */
    public static final boolean PENDING_AUTHORITY_IRON_GOLEM_KNOCKBACK_ENABLED = false;

    /**
     * Task-38 Iron Golem knockback strength placeholder — <b>no authoritative
     * value exists</b>, so this is not a tuned number: it is {@code 0.0} until
     * an authoritative value is provided. Do not invent a value; fill this in
     * together with {@link #PENDING_AUTHORITY_IRON_GOLEM_KNOCKBACK_ENABLED}.
     */
    public static final double PENDING_AUTHORITY_IRON_GOLEM_KNOCKBACK_STRENGTH = 0.0;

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
    // Iron Golem knockback math (pending authority, disabled by default)
    // ------------------------------------------------------------------

    /** Resulting player velocity after the (pending-authority) Iron Golem push. */
    public record Velocity(double x, double y, double z) {
    }

    /**
     * Pure horizontal push math for the pending-authority Iron Golem knockback
     * path: adds {@code strength} along the normalized horizontal direction
     * from the golem to the player ({@code dx = playerX - golemX},
     * {@code dz = playerZ - golemZ}) onto the player's current velocity and
     * never adds upward velocity (Y is clamped to {@code <= 0}, so the push is
     * a flat ground slide and never a launch).
     *
     * <p>A non-positive / non-finite strength, a non-finite direction or a
     * zero-length direction returns the current velocity unchanged (only Y is
     * clamped to {@code <= 0}). This is pure math only: the real strength is
     * not known ({@link #PENDING_AUTHORITY_IRON_GOLEM_KNOCKBACK_STRENGTH} is
     * {@code 0.0}) and the runtime path is gated by
     * {@link #PENDING_AUTHORITY_IRON_GOLEM_KNOCKBACK_ENABLED} ({@code false}).</p>
     */
    public static Velocity ironGolemKnockbackVelocity(final double currentVx, final double currentVy,
                                                       final double currentVz, final double dx,
                                                       final double dz, final double strength) {
        final double safeVx = Double.isFinite(currentVx) ? currentVx : 0.0;
        final double safeVz = Double.isFinite(currentVz) ? currentVz : 0.0;
        final double safeVy = Double.isFinite(currentVy) ? Math.min(0.0, currentVy) : 0.0;
        if (!(strength > 0.0) || !Double.isFinite(strength)
                || !Double.isFinite(dx) || !Double.isFinite(dz)) {
            return new Velocity(safeVx, safeVy, safeVz);
        }
        final double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-4) {
            return new Velocity(safeVx, safeVy, safeVz);
        }
        final double scale = strength / length;
        return new Velocity(safeVx + dx * scale, safeVy, safeVz + dz * scale);
    }
}
