package io.github.zombiesaa.core.content;

/**
 * Pure numbers for the Yuanliu mage-lane skill <b>Myriad Beam</b>
 * (Z3 / "万妙之法"; 2027-01-02 user rework): an instant 150-degree,
 * 6-block sector AOE with visible sky-blue laser links between the caster and
 * every enemy in the fan. The former 4-second channel and its 20% self-slow
 * penalty are removed. The user supplied only the 150-degree / 6-block shape
 * and the slow removal; the ordinary-target AOE damage (160) is a
 * {@code [remake]} large-AOE value above the former 96 beam / 64 link totals,
 * while hero-class targets keep the previous 5 x 40 = 200 energy-bolt total.
 * Link visuals and sector-arc samples are {@code [remake]} presentation
 * choices.
 */
public final class MyriadBeamRules {
    /** Supplied: 150-degree sector centred on the caster's horizontal aim. */
    public static final double SECTOR_ANGLE_DEGREES = 150.0;
    /** Cosine of the sector half-angle (75 degrees). */
    public static final double SECTOR_HALF_ANGLE_COSINE =
            Math.cos(Math.toRadians(SECTOR_ANGLE_DEGREES * 0.5));
    /** Supplied: 6-block sector radius. */
    public static final double SECTOR_RADIUS = 6.0;
    /** [remake] vertical tolerance for enemies counted inside the sector. */
    public static final double SECTOR_VERTICAL_TOLERANCE = 4.0;
    /** [remake] ordinary-target AOE damage (large-AOE value above old 96 / 64). */
    public static final double AOE_DAMAGE = 160.0;
    /** [remake] hero-class AOE damage (preserves 5 x 40 energy bolts). */
    public static final double HERO_AOE_DAMAGE = 200.0;
    /** [remake] how long the cast's laser links remain visibly animated. */
    public static final int LINK_VISUAL_TICKS = 8;
    /** [remake] maximum number of targets drawn with a persistent link. */
    public static final int MAX_LINK_VISUALS = 12;
    /** [remake] spacing between link particle samples in blocks. */
    public static final double LINK_SAMPLE_SPACING = 0.3;
    /** [remake] sample count for the 150-degree sector arc outline. */
    public static final int SECTOR_ARC_SAMPLES = 28;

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
