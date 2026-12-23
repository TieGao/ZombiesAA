package io.github.zombiesaa.zombie;

/**
 * Pure rules for the slime-to-player collision compensation.
 *
 * <p>The slime team's actual {@code pushOtherTeams} behaviour (MC-87984)
 * removes native collision with players as well as with Giants. This helper
 * turns an overlap into a bounded horizontal push away from the cube so
 * players still get pushed by every Blob/Magma Cube without changing the
 * team rule. Only player velocity is adjusted; no teleport and no vertical
 * impulse are used.</p>
 */
public final class SlimePlayerPushRules {
    /** Smallest outward velocity requested on contact (blocks/tick). */
    public static final double BASE_PUSH = 0.08;
    /** Velocity added per block of horizontal overlap depth. */
    public static final double OVERLAP_GAIN = 0.65;
    /** Upper bound for one cube's requested outward speed (0.30 blocks/tick = 6 blocks/s). */
    public static final double MAX_PUSH = 0.30;
    /** Overlaps at or below this are box-face contact, not penetration. */
    public static final double MIN_OVERLAP = 1.0e-4;

    private SlimePlayerPushRules() {
    }

    /** Minimal axis-aligned box input; mirrors Bukkit's entity bounding boxes without depending on Bukkit. */
    public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        public Box {
            if (!(Double.isFinite(minX) && Double.isFinite(minY) && Double.isFinite(minZ)
                    && Double.isFinite(maxX) && Double.isFinite(maxY) && Double.isFinite(maxZ))
                    || maxX < minX || maxY < minY || maxZ < minZ) {
                throw new IllegalArgumentException("invalid bounding box");
            }
        }

        public double centerX() {
            return (minX + maxX) * 0.5;
        }

        public double centerZ() {
            return (minZ + maxZ) * 0.5;
        }
    }

    /** Unit horizontal direction plus the desired outward speed for one overlapping cube. */
    public record Push(double x, double z, double strength) {
        public static final Push NONE = new Push(0.0, 0.0, 0.0);

        public boolean active() {
            return strength > 0.0 && (x != 0.0 || z != 0.0);
        }
    }

    /**
     * Returns the outward push for a player box overlapping a slime box.
     * Vertical overlap is required as well; merely standing above/below a cube
     * or touching its face is not a collision. Direction is from the cube's
     * horizontal centre to the player's centre. If both horizontal centres
     * coincide exactly, a deterministic +X direction is used so a player
     * standing in the centre of a stationary Mega cube is still pushed out
     * (never a random direction).
     */
    public static Push outwardPush(final Box slime, final Box player) {
        if (slime == null || player == null) {
            return Push.NONE;
        }
        final double overlapX = Math.min(slime.maxX(), player.maxX())
                - Math.max(slime.minX(), player.minX());
        final double overlapY = Math.min(slime.maxY(), player.maxY())
                - Math.max(slime.minY(), player.minY());
        final double overlapZ = Math.min(slime.maxZ(), player.maxZ())
                - Math.max(slime.minZ(), player.minZ());
        if (overlapX <= MIN_OVERLAP || overlapY <= MIN_OVERLAP || overlapZ <= MIN_OVERLAP) {
            return Push.NONE;
        }
        double dx = player.centerX() - slime.centerX();
        double dz = player.centerZ() - slime.centerZ();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0e-6) {
            dx = 1.0;
            dz = 0.0;
            length = 1.0;
        }
        dx /= length;
        dz /= length;
        final double depth = Math.min(overlapX, overlapZ);
        final double strength = Math.min(MAX_PUSH, BASE_PUSH + OVERLAP_GAIN * depth);
        return new Push(dx, dz, strength);
    }

    /**
     * Raises the player's velocity along the push normal to the requested
     * outward speed without touching the tangential component or Y. If the
     * existing horizontal velocity already points outward at least that fast,
     * no extra velocity is added (so repeated overlap does not accelerate
     * indefinitely and hit knockback is preserved rather than overwritten).
     *
     * @return new horizontal velocity {x, z}; inputs are never mutated
     */
    public static double[] applyPush(final double velocityX, final double velocityZ, final Push push) {
        if (push == null || !push.active() || !Double.isFinite(velocityX) || !Double.isFinite(velocityZ)) {
            return new double[] {velocityX, velocityZ};
        }
        final double outward = velocityX * push.x() + velocityZ * push.z();
        if (outward >= push.strength()) {
            return new double[] {velocityX, velocityZ};
        }
        final double add = push.strength() - outward;
        return new double[] {velocityX + push.x() * add, velocityZ + push.z() * add};
    }
}
