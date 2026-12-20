package io.github.zombiesaa.zombie;

/**
 * Pure rules for four R61-R105 special-mob mechanics (gap G-02, implemented
 * 2026-12-20):
 *
 * <ul>
 *   <li><b>Molten Zombie death split</b>: when a tracked
 *       {@link ZombieKind#MOLTEN_ZOMBIE} dies, 3 small
 *       {@link ZombieKind#MAGMA_BLOB} children spawn 0.4-0.8 blocks around the
 *       death spot and are added to the remaining-zombie counter. They are
 *       ordinary growing magma blobs (not Mega chain children). <b>Mapping
 *       note:</b> the user's 2026-12-20 xAlign table lists a separate
 *       "Magma Cube R65: 60 HP" as the Molten summon; this plugin has no
 *       {@code magma_cube} kind — the summon is represented by the
 *       {@link ZombieKind#MAGMA_BLOB} kind at Size 2 with the normal growth
 *       chain (4 → 16 → 206 HP), so the 60 HP row is not applied here and is
 *       reported as an open mapping decision.</li>
 *   <li><b>Da Bomb death explosion</b>: when a tracked
 *       {@link ZombieKind#DA_BOMB} dies, a plugin-controlled blast deals
 *       linear fall-off damage (14 at the centre to 8 at the edge) to living
 *       participants inside radius 4, plays the vanilla explosion sound, and
 *       never breaks blocks, starts fire or hurts other zombies.</li>
 *   <li><b>Fire Lord burning aura</b>: every second, a living tracked
 *       {@link ZombieKind#FIRE_LORD} ignites (60 ticks = 3 s) and deals 1.0
 *       direct damage to living participants within 3.5 blocks, with a flame
 *       ring particle cue.</li>
 *   <li><b>Guardian Zombie periodic laser</b>: every 3.5 s a living tracked
 *       {@link ZombieKind#GUARDIAN_ZOMBIE} fires a particle beam at the
 *       nearest living participant within 12 blocks (blocked by solid blocks,
 *       [remake] line-of-sight check), dealing 5.0 damage.</li>
 * </ul>
 *
 * <p><b>Every number in this class is an explicit {@code [remake]} choice.</b>
 * The local AA archive ({@code 02_数值表/AA全回合刷怪表.json}) only names the
 * attacks ("死亡分裂 3 只岩浆怪", "死亡爆炸", "燃烧光环", "周期激光") without
 * radii, cadences or damage. Values were picked to be playable, bounded and
 * easy to tune in one place; see {@code verify/2026-12-20_special_mobs.md}.
 * The class is pure JDK so the self-test can pin every rule without Paper.</p>
 */
public final class SpecialMobRules {
    // ------------------------------------------------- Molten Zombie split
    /** [remake] magma blobs spawned when a Molten Zombie dies (archive: 3). */
    public static final int MOLTEN_SPLIT_COUNT = 3;
    /** [remake] child NBT Size: small magma blob (grows 2 -> 4 -> 9 as a normal magma_blob). */
    public static final int MOLTEN_SPLIT_SIZE = 2;
    /** [remake] minimum horizontal offset of a child from the death position (blocks). */
    public static final double MOLTEN_SPLIT_MIN_OFFSET = 0.4;
    /** [remake] maximum horizontal offset of a child from the death position (blocks). */
    public static final double MOLTEN_SPLIT_MAX_OFFSET = 0.8;

    // --------------------------------------------------- Da Bomb explosion
    /** [remake] player-damage radius of the Da Bomb death blast (requested ~4 blocks). */
    public static final double DA_BOMB_EXPLOSION_RADIUS = 4.0;
    /** [remake] damage at the centre of the Da Bomb blast (requested 8-14 linear). */
    public static final double DA_BOMB_MAX_DAMAGE = 14.0;
    /** [remake] damage at the edge of the Da Bomb blast (requested 8-14 linear). */
    public static final double DA_BOMB_MIN_DAMAGE = 8.0;
    /** [remake] ENTITY_GENERIC_EXPLODE volume for the Da Bomb blast. */
    public static final float DA_BOMB_SOUND_VOLUME = 1.0f;
    /** [remake] ENTITY_GENERIC_EXPLODE pitch for the Da Bomb blast. */
    public static final float DA_BOMB_SOUND_PITCH = 0.9f;

    // ---------------------------------------------------- Fire Lord aura
    /** [remake] Fire Lord aura pulse period: 1 s. */
    public static final long FIRE_LORD_AURA_INTERVAL_MILLIS = 1_000L;
    /** [remake] Fire Lord aura player radius (blocks). */
    public static final double FIRE_LORD_AURA_RADIUS = 3.5;
    /** [remake] fire ticks applied to players in the aura (60 ticks = 3 s). */
    public static final int FIRE_LORD_AURA_FIRE_TICKS = 60;
    /** [remake] direct damage per 1 s pulse (chosen at the low 1.0-1.5 end; vanilla burning adds its own ticks). */
    public static final double FIRE_LORD_AURA_DAMAGE = 1.0;
    /** [remake] flame-ring particle points drawn around the Fire Lord each pulse. */
    public static final int FIRE_LORD_AURA_PARTICLE_POINTS = 12;

    // ------------------------------------------------ Guardian Zombie laser
    /** [remake] Guardian laser period: 3.5 s. */
    public static final long GUARDIAN_LASER_INTERVAL_MILLIS = 3_500L;
    /** [remake] short retry when the laser has no target in range / line of sight (does not reset the 3.5 s cadence after a shot). */
    public static final long GUARDIAN_LASER_RETRY_MILLIS = 250L;
    /** [remake] maximum player target distance (blocks). */
    public static final double GUARDIAN_LASER_RANGE = 12.0;
    /** [remake] direct damage per laser hit (chosen at the middle of the requested 4-6 range). */
    public static final double GUARDIAN_LASER_DAMAGE = 5.0;
    /** [remake] block-hit distance margin (blocks): a wall closer than targetDistance - margin blocks the beam. */
    public static final double GUARDIAN_LASER_BLOCK_MARGIN = 0.25;
    /** [remake] spacing between beam particle samples (blocks). */
    public static final double GUARDIAN_BEAM_SPACING = 0.35;
    /** [remake] ENTITY_GUARDIAN_ATTACK volume for a laser shot. */
    public static final float GUARDIAN_LASER_SOUND_VOLUME = 0.8f;
    /** [remake] ENTITY_GUARDIAN_ATTACK pitch for a laser shot. */
    public static final float GUARDIAN_LASER_SOUND_PITCH = 1.0f;

    private SpecialMobRules() {
    }

    // ------------------------------------------------------------- helpers

    /** True when {@code distance} is a finite, non-negative value within {@code radius}. */
    public static boolean withinRadius(final double distance, final double radius) {
        return !Double.isNaN(distance) && distance >= 0.0 && distance <= radius;
    }

    /**
     * Evenly spaced base angle in radians for Molten split child {@code index}
     * (0-based): 0, 2π/3, 4π/3 for the 3 children. The runtime adds a small
     * random jitter/offset on top.
     */
    public static double moltenSplitAngleRadians(final int index) {
        final int count = Math.max(1, MOLTEN_SPLIT_COUNT);
        final int slot = Math.floorMod(index, count);
        return 2.0 * Math.PI * slot / count;
    }

    /**
     * Clamps a random offset unit value to the documented child scatter range
     * {@link #MOLTEN_SPLIT_MIN_OFFSET}..{@link #MOLTEN_SPLIT_MAX_OFFSET}.
     */
    public static double moltenSplitOffset(final double randomUnit) {
        final double t = Double.isNaN(randomUnit) ? 0.0 : Math.max(0.0, Math.min(1.0, randomUnit));
        return MOLTEN_SPLIT_MIN_OFFSET + (MOLTEN_SPLIT_MAX_OFFSET - MOLTEN_SPLIT_MIN_OFFSET) * t;
    }

    /**
     * Player damage of the Da Bomb death blast at {@code distance} blocks from
     * the bomb: {@link #DA_BOMB_MAX_DAMAGE} at the centre falling linearly to
     * {@link #DA_BOMB_MIN_DAMAGE} at {@link #DA_BOMB_EXPLOSION_RADIUS}; 0
     * outside the radius (and for negative / NaN input).
     */
    public static double daBombExplosionDamage(final double distance) {
        if (!withinRadius(distance, DA_BOMB_EXPLOSION_RADIUS)) {
            return 0.0;
        }
        final double t = distance / DA_BOMB_EXPLOSION_RADIUS;
        return DA_BOMB_MAX_DAMAGE - (DA_BOMB_MAX_DAMAGE - DA_BOMB_MIN_DAMAGE) * t;
    }

    /** True when a player at {@code distance} is inside the Fire Lord aura radius. */
    public static boolean isInFireLordAura(final double distance) {
        return withinRadius(distance, FIRE_LORD_AURA_RADIUS);
    }

    /** True when a player at {@code distance} is inside the Guardian laser target range. */
    public static boolean isInGuardianRange(final double distance) {
        return withinRadius(distance, GUARDIAN_LASER_RANGE);
    }

    /**
     * Number of particle-spacing intervals along a Guardian beam of
     * {@code distance} blocks (at least 2 for any positive distance; 0 for
     * invalid distances). The runtime draws {@code steps + 1} points inclusive.
     */
    public static int guardianBeamSteps(final double distance) {
        if (Double.isNaN(distance) || distance <= 0.0) {
            return 0;
        }
        return Math.max(2, (int) Math.ceil(distance / GUARDIAN_BEAM_SPACING));
    }
}
