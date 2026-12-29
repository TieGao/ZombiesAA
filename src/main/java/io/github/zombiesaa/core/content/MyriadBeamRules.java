package io.github.zombiesaa.core.content;

/**
 * Pure numbers for the Yuanliu mage-lane skill <b>Myriad Beam</b>
 * (Z3 / "万妙之法", second-generation structure): a four-second channeled
 * beam. Hero-class targets are pulled toward the beam and struck by five
 * energy bolts; ordinary zombies take beam ticks plus side laser links.
 */
public final class MyriadBeamRules {
    /** Channel length in blocks. */
    public static final double BEAM_LENGTH = 12.0;
    /** Full beam width in blocks. */
    public static final double BEAM_WIDTH = 2.2;
    /** Channel duration in ticks (4 s). */
    public static final int DURATION_TICKS = 80;
    /** [remake] hero lock radius around the caster. */
    public static final double HERO_LOCK_RADIUS = 8.0;
    /** Hero pull distance per tick. */
    public static final double HERO_PULL_PER_TICK = 0.15;
    /** Energy bolt cadence (0.8 s) and count (5 in 4 s). */
    public static final int ENERGY_BOLT_INTERVAL_TICKS = 16;
    public static final int ENERGY_BOLT_COUNT = 5;
    public static final double ENERGY_BOLT_HERO_DAMAGE = 40.0;
    public static final double ENERGY_BOLT_AOE_RADIUS = 2.5;
    public static final double ENERGY_BOLT_NORMAL_DAMAGE = 25.0;
    /** Ordinary-beam pulse cadence (0.5 s) and damage; 8 pulses in 4 s. */
    public static final int NORMAL_PULSE_INTERVAL_TICKS = 10;
    public static final double NORMAL_BEAM_DAMAGE = 12.0;
    public static final double NORMAL_LINK_DAMAGE = 8.0;
    /** Side-link search radius from the beam and maximum links per pulse. */
    public static final double LINK_RANGE = 6.0;
    public static final int MAX_LINK_TARGETS = 6;
    /** Exact 20% self slow while channeling. */
    public static final double SELF_SLOW_SCALAR = -0.20;

    private MyriadBeamRules() {
    }

    /**
     * Hero-class zombie kinds from the design document. FIRE_LORD is listed
     * there as an optional extra and is intentionally not included here; the
     * list can be extended in one place when the user confirms it.
     */
    public static boolean isHeroKind(final ZombieKind kind) {
        if (kind == null) {
            return false;
        }
        return switch (kind) {
            case WORLD_ENDER, THE_OLD_ONE, GIANT, GIANT_IRON, GIANT_DIAMOND,
                    RAINBOW_GIANT, MEGA_BLOB, MEGA_MAGMA -> true;
            default -> false;
        };
    }
}
