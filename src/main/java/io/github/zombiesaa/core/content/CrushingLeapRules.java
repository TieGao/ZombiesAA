package io.github.zombiesaa.core.content;

/**
 * Pure numbers for the tank-lane Yuanliu skill <b>Crushing Leap</b>
 * (Z1 / "倾注一击"). The user-facing values come from the Yuanliu design
 * document: a 6-block leap, a 4.5-block landing blast whose inner 1.8-block
 * ring deals 50% more damage, and an outward knockback. Minecraft-only
 * landing-search tolerances are marked {@code [remake]}.
 */
public final class CrushingLeapRules {
    /** Horizontal leap distance in blocks. */
    public static final double MAX_DISTANCE = 6.0;
    /** Shortest fallback landing distance when the full jump is blocked. */
    public static final double MIN_DISTANCE = 2.0;
    /** [remake] landing-search distance step. */
    public static final double LANDING_SEARCH_STEP = 0.5;
    /** [remake] vertical scan above the caster's feet for a standable block. */
    public static final int LANDING_SCAN_UP = 2;
    /** [remake] vertical scan below the caster's feet for a standable block. */
    public static final int LANDING_SCAN_DOWN = 4;
    /** Full landing blast radius in blocks. */
    public static final double BLAST_RADIUS = 4.5;
    /** Inner "center" radius whose damage gets the +50% bonus. */
    public static final double CENTER_RADIUS = 1.8;
    /** Edge damage. */
    public static final double EDGE_DAMAGE = 60.0;
    /** Center damage (edge x1.5). */
    public static final double CENTER_DAMAGE = 90.0;
    /** Outward horizontal knockback speed for edge targets. */
    public static final double EDGE_KNOCKBACK = 1.2;
    /** Extra upward velocity for center targets. */
    public static final double CENTER_LIFT = 0.45;

    private CrushingLeapRules() {
    }
}
