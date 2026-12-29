package io.github.zombiesaa.core.content;

/**
 * Pure numbers for the Yuanliu archer-lane skill <b>Arrow Barrage</b>
 * (Z4 / "万箭齐发"): a targeted area volley of seven waves. The target area,
 * wave count and per-wave damage come from the Yuanliu design document; the
 * Minecraft-only vertical tolerance and target probe are marked {@code [remake]}.
 */
public final class ArrowBarrageRules {
    /** Maximum aim distance for the locked area. */
    public static final double TARGET_RANGE = 12.0;
    /** [remake] fallback aim distance when the crosshair ray hits no block. */
    public static final double MIN_TARGET_DISTANCE = 2.0;
    /** Circular damage radius. */
    public static final double RADIUS = 4.0;
    /** [remake] vertical tolerance for targets above/below the aimed area. */
    public static final double VERTICAL_TOLERANCE = 6.0;
    /** Delay before the first wave (0.3 s). */
    public static final int INITIAL_DELAY_TICKS = 6;
    /** Gap between waves (0.35 s). */
    public static final int WAVE_INTERVAL_TICKS = 7;
    /** Total number of volleys. */
    public static final int WAVES = 7;
    /** Damage per zombie per wave. */
    public static final double DAMAGE_PER_WAVE = 15.0;
    /** Optional critical roll: 10% chance for a double-damage arrow. */
    public static final double CRIT_CHANCE = 0.10;
    public static final double CRIT_MULTIPLIER = 2.0;
    /** Movement-speed bonus while the barrage is active (Speed I = 20%). */
    public static final int SPEED_DURATION_TICKS = 49;

    private ArrowBarrageRules() {
    }
}
