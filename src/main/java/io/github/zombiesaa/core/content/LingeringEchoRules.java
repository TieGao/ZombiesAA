package io.github.zombiesaa.core.content;

/**
 * Pure numbers for the Yuanliu support-lane skill <b>Lingering Echo</b>
 * (Z5 / "余音绕梁"): a 3 s +25% speed window and eight sound waves fired
 * along the crosshair every 0.25 s, each 10 blocks long and 2.5 blocks
 * wide. A wave reflects once off a wall (damage ×0.75), heals the caster
 * 1.5 HP when it hits at least one enemy and heals teammates it passes
 * through (+2 HP) within 6 blocks of the caster. Design-document numbers
 * are annotated; timings, corridor padding and particle details are
 * {@code [remake]}.
 */
public final class LingeringEchoRules {
    /** Supplied: 3 s speed boost. */
    public static final int SPEED_DURATION_TICKS = 60;
    /** Supplied: +25% movement speed (exact attribute scalar). */
    public static final double SPEED_BONUS_SCALAR = 0.25;
    /** Supplied: eight sound waves. */
    public static final int WAVE_COUNT = 8;
    /** Supplied: one wave every 0.25 s. */
    public static final int WAVE_INTERVAL_TICKS = 5;
    /** Supplied: each wave is 10 blocks long. */
    public static final double WAVE_LENGTH = 10.0;
    /** Supplied: each wave is 2.5 blocks wide. */
    public static final double WAVE_WIDTH = 2.5;
    /** Supplied: 8 damage per enemy hit by a wave. */
    public static final double WAVE_DAMAGE = 8.0;
    /** Supplied: reflected wave damage ×0.75. */
    public static final double REFLECT_DAMAGE_FACTOR = 0.75;
    /** Supplied: at most one wall reflection per wave. */
    public static final int REFLECT_COUNT = 1;
    /** Supplied: heal the caster 1.5 HP when a wave hits at least one enemy. */
    public static final double SELF_HEAL_PER_WAVE = 1.5;
    /** Supplied: per-wave self-heal cap 4.5 HP. */
    public static final double SELF_HEAL_WAVE_CAP = 4.5;
    /** Supplied: heal a teammate crossed by a wave 2 HP. */
    public static final double ALLY_HEAL_PER_WAVE = 2.0;
    /** Supplied: teammate must be within 6 blocks of the caster. */
    public static final double ALLY_RANGE = 6.0;
    /** [remake] vertical tolerance for zombies in a wave corridor. */
    public static final double WAVE_VERTICAL_TOLERANCE = 2.5;
    /** [remake] extra corridor radius used to detect teammates crossed by a wave. */
    public static final double ALLY_CORRIDOR_PADDING = 0.4;

    private LingeringEchoRules() {
    }
}
