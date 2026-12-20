package io.github.zombiesaa.zombie;

/**
 * Pure rules for four R61-R105 special-mob mechanics (gap G-02, implemented
 * 2026-12-20):
 *
 * <ul>
 *   <li><b>Molten Zombie death split</b>: when a tracked
 *       {@link ZombieKind#MOLTEN_ZOMBIE} dies, 3 small
 *       {@link ZombieKind#MAGMA_BLOB} children spawn 0.4-0.8 blocks around the
 *       death spot and are added to the remaining-zombie counter. <b>Mapping
 *       note (task-37):</b> the xAlign table lists a separate "Magma Cube R65:
 *       60 HP" as the Molten summon; this plugin has no separate {@code
 *       magma_cube} kind, so the summon uses {@link ZombieKind#MAGMA_BLOB} at
 *       fixed Size 2 [remake], flagged in {@code ZombieManager.fixedMagmaCubes}
 *       with the task-37 fixed stats: 60 HP, defense 6, fast (0.42), no
 *       growth, no split (see {@link CubeSplitRules#MAGMA_CUBE_HEALTH} etc.).</li>
 *   <li><b>Da Bomb death explosion</b>: when a tracked
 *       {@link ZombieKind#DA_BOMB} dies, a plugin-controlled blast deals
 *       linear fall-off damage to living participants inside radius 4, plays
 *       the vanilla explosion sound, and never breaks blocks, starts fire or
 *       hurts other zombies. Task-36 round scaling [remake]: the R66 baseline
 *       14→8 is multiplied by {@code maxHealth(DA_BOMB, round) / 50} (clamped
 *       1×–2×), following the xAlign HP anchors R66 50 / R86 75 / R96 100, so
 *       the centre→edge damage grows 14→8 at R66, 21→12 at R86 and 28→16 at
 *       R96+.</li>
 *   <li><b>Fire Lord burning aura</b>: every second, a living tracked
 *       {@link ZombieKind#FIRE_LORD} ignites (60 ticks = 3 s) and deals 1.0
 *       direct damage to living participants within 3.5 blocks, with a flame
 *       ring particle cue.</li>
 *   <li><b>Guardian Zombie periodic laser</b>: every 3.5 s a living tracked
 *       {@link ZombieKind#GUARDIAN_ZOMBIE} fires a particle beam at the
 *       nearest living participant within 12 blocks (blocked by solid blocks,
 *       [remake] line-of-sight check), dealing 5.0 damage.</li>
 *   <li><b>Task-35 caster/ranged mechanics</b>: real-source Chagluglu
 *       blindness window 0.4-0.7 s (8..14 ticks); the ranged-only
 *       melee-disable classification (Rainbow Zombie, Chagluglu/carrier);
 *       and PENDING_AUTHORITY placeholder constants for Chagluglu ink,
 *       Clown juggling ball and Blaze ground fire. Those three attacks have
 *       no authoritative combat numbers in the sources and are DISABLED by
 *       default; their placeholder values must not be presented as real.</li>
 * </ul>
 *
 * <p>The original G-02 numbers (Molten / Da Bomb / Fire Lord / Guardian) are
 * explicit {@code [remake]} choices because the local AA archive only names
 * the attacks without radii/cadence/damage. Task-35 adds one real-source
 * value (Chagluglu blindness 0.4-0.7 s from tofix3) and a clearly isolated
 * {@code PENDING_AUTHORITY} block of default-OFF placeholders for attacks with
 * no authoritative numbers. The class is pure JDK so self-tests can pin the
 * rules without Paper.</p>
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
    /** Da Bomb xAlign R66 base HP: reference for the task-36 round damage scale. */
    public static final double DA_BOMB_SCALE_REFERENCE_HEALTH = 50.0;
    /** [remake] cap of the Da Bomb round damage multiplier (R96 100 HP = 2×). */
    public static final double DA_BOMB_MAX_SCALE = 2.0;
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

    // ------------------------------------- Chagluglu ink blindness (real range)
    // tofix3.txt line 73 (Chagluglu): "blinds the player for a very short time
    // (about 0.4 to 0.7 seconds)". Only this duration range is authoritative;
    // the exact value is rolled uniformly inside the real 0.4-0.7 s window at
    // 50 ms/tick granularity (8..14 ticks = 400..700 ms). Everything else
    // about the ink hit (damage/cooldown/range/hit method) is PENDING_AUTHORITY
    // below and the ink attack is disabled by default.
    /** Real source lower bound (tofix3: about 0.4 s): 400 ms. */
    public static final long CHAGLUGLU_INK_BLINDNESS_MIN_MILLIS = 400L;
    /** Real source upper bound (tofix3: about 0.7 s): 700 ms. */
    public static final long CHAGLUGLU_INK_BLINDNESS_MAX_MILLIS = 700L;
    /** 400 ms / 50 ms per tick = 8 ticks. */
    public static final int CHAGLUGLU_INK_BLINDNESS_MIN_TICKS = 8;
    /** 700 ms / 50 ms per tick = 14 ticks. */
    public static final int CHAGLUGLU_INK_BLINDNESS_MAX_TICKS = 14;

    // ============================================================ PENDING_AUTHORITY
    // 2026-12-21 user 00:17 directive: the three task-35 attacks below have NO
    // authoritative damage/cadence/range/etc. values in the workspace or the
    // original tofix3.txt. The numbers in this block are PLACEHOLDERS ONLY, kept
    // so the isolated attack methods remain compilable/switchable for later
    // tuning. They are NOT real AA data, must NOT be presented as verified, and
    // are NOT used in normal play: every ENABLED switch defaults to false and
    // the scheduler/projectile methods do nothing while it is false. Replace
    // these only after the user/owner supplies authoritative values or confirms.
    // ============================================================ PENDING_AUTHORITY
    /** PENDING AUTHORITY default OFF: Chagluglu ink (damage/cooldown/range unknown). */
    public static final boolean PENDING_AUTHORITY_CHAGLUGLU_INK_ENABLED = false;
    /** PENDING AUTHORITY placeholder (NOT real): Chagluglu ink cooldown ms. */
    public static final long PENDING_AUTHORITY_CHAGLUGLU_INK_INTERVAL_MILLIS = 6_000L;
    /** PENDING AUTHORITY placeholder (NOT real): ink retry when no target. */
    public static final long PENDING_AUTHORITY_CHAGLUGLU_INK_RETRY_MILLIS = 250L;
    /** PENDING AUTHORITY placeholder (NOT real): ink range blocks. */
    public static final double PENDING_AUTHORITY_CHAGLUGLU_INK_RANGE = 14.0;
    /** PENDING AUTHORITY placeholder (NOT real): ink damage. */
    public static final double PENDING_AUTHORITY_CHAGLUGLU_INK_DAMAGE = 8.0;

    /** PENDING AUTHORITY default OFF: Clown juggling ball (all combat numbers unknown). */
    public static final boolean PENDING_AUTHORITY_CLOWN_THROW_ENABLED = false;
    /** PENDING AUTHORITY placeholder (NOT real): Clown throw interval ms. */
    public static final long PENDING_AUTHORITY_CLOWN_THROW_INTERVAL_MILLIS = 4_000L;
    /** PENDING AUTHORITY placeholder (NOT real): Clown retry when no target. */
    public static final long PENDING_AUTHORITY_CLOWN_THROW_RETRY_MILLIS = 250L;
    /** PENDING AUTHORITY placeholder (NOT real): Clown throw / acquisition range blocks. */
    public static final double PENDING_AUTHORITY_CLOWN_THROW_RANGE = 20.0;
    /** PENDING AUTHORITY placeholder (NOT real): juggling-ball initial speed. */
    public static final double PENDING_AUTHORITY_CLOWN_BALL_SPEED = 1.15;
    /** PENDING AUTHORITY placeholder (NOT real): safety fuse duration ms. */
    public static final long PENDING_AUTHORITY_CLOWN_BALL_MAX_FLIGHT_MILLIS = 5_000L;
    /** PENDING AUTHORITY placeholder (NOT real): juggling-ball explosion radius blocks. */
    public static final double PENDING_AUTHORITY_CLOWN_BALL_EXPLOSION_RADIUS = 4.0;
    /** PENDING AUTHORITY placeholder (NOT real): juggling-ball centre damage. */
    public static final double PENDING_AUTHORITY_CLOWN_BALL_MAX_DAMAGE = 12.0;
    /** PENDING AUTHORITY placeholder (NOT real): juggling-ball edge damage. */
    public static final double PENDING_AUTHORITY_CLOWN_BALL_MIN_DAMAGE = 5.0;

    // Blaze ground fire is part of the Blaze fireball path and is gated by
    // FireballRules.PENDING_AUTHORITY_BLAZE_FIREBALL_ENABLED (default false).
    /** PENDING AUTHORITY placeholder (NOT real): Blaze ground-fire radius blocks. */
    public static final double PENDING_AUTHORITY_BLAZE_GROUND_FIRE_RADIUS = 2.0;
    /** PENDING AUTHORITY placeholder (NOT real): ground-fire duration ms. */
    public static final long PENDING_AUTHORITY_BLAZE_GROUND_FIRE_DURATION_MILLIS = 4_000L;
    /** PENDING AUTHORITY placeholder (NOT real): ground-fire pulse cadence ms. */
    public static final long PENDING_AUTHORITY_BLAZE_GROUND_FIRE_PULSE_MILLIS = 1_000L;
    /** PENDING AUTHORITY placeholder (NOT real): fire ticks applied to standing players. */
    public static final int PENDING_AUTHORITY_BLAZE_GROUND_FIRE_FIRE_TICKS = 40;
    /** PENDING AUTHORITY placeholder (NOT real): direct damage per ground-fire pulse. */
    public static final double PENDING_AUTHORITY_BLAZE_GROUND_FIRE_DAMAGE = 1.0;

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
     * [remake] Da Bomb damage multiplier for {@code roundNumber}, derived from
     * the existing xAlign HP anchors (R66 50 / R86 75 / R96 100): 1.0× at
     * R66, 1.5× at R86, 2.0× at R96+, clamped to {@code [1, 2]}. Rounds below
     * R66 clamp to 1×. This is the task-36 "Da Bomb 死亡爆炸随回合增强" rule;
     * the exact scaling formula is a [remake] derivation from HP growth, not a
     * published explosion table.
     */
    public static double daBombRoundScale(final int roundNumber) {
        final double health = ZombieRoundStats.maxHealth(ZombieKind.DA_BOMB,
                Math.max(66, roundNumber));
        if (Double.isNaN(health) || health <= 0.0) {
            return 1.0;
        }
        return Math.max(1.0, Math.min(DA_BOMB_MAX_SCALE, health / DA_BOMB_SCALE_REFERENCE_HEALTH));
    }

    /** Da Bomb centre damage at round {@code roundNumber} (14 × scale). */
    public static double daBombMaxDamage(final int roundNumber) {
        return DA_BOMB_MAX_DAMAGE * daBombRoundScale(roundNumber);
    }

    /** Da Bomb edge damage at round {@code roundNumber} (8 × scale). */
    public static double daBombMinDamage(final int roundNumber) {
        return DA_BOMB_MIN_DAMAGE * daBombRoundScale(roundNumber);
    }

    /**
     * Player damage of the Da Bomb death blast at {@code distance} blocks from
     * the bomb for a per-round-scaled blast. Same radius gate, 0 outside the
     * radius / for negative or NaN input.
     */
    public static double daBombExplosionDamage(final double distance, final int roundNumber) {
        if (!withinRadius(distance, DA_BOMB_EXPLOSION_RADIUS)) {
            return 0.0;
        }
        final double maxDamage = daBombMaxDamage(roundNumber);
        final double minDamage = daBombMinDamage(roundNumber);
        final double t = distance / DA_BOMB_EXPLOSION_RADIUS;
        return maxDamage - (maxDamage - minDamage) * t;
    }

    /**
     * Legacy R66-baseline Da Bomb damage overload (14→8): equal to
     * {@link #daBombExplosionDamage(double, int)} at round 66.
     */
    public static double daBombExplosionDamage(final double distance) {
        return daBombExplosionDamage(distance, 66);
    }

    /**
     * Roll the real-source Chagluglu blindness window: uniformly 8..14 ticks
     * (400..700 ms inclusive), matching tofix3's "about 0.4 to 0.7 seconds".
     */
    public static int chaglugluInkBlindnessTicks(final java.util.Random random) {
        if (random == null) {
            return CHAGLUGLU_INK_BLINDNESS_MIN_TICKS;
        }
        return random.nextInt(CHAGLUGLU_INK_BLINDNESS_MIN_TICKS,
                CHAGLUGLU_INK_BLINDNESS_MAX_TICKS + 1);
    }

    /** PENDING AUTHORITY helper: true within the placeholder Chagluglu ink range (disabled by default). */
    public static boolean isInChaglugluInkRange(final double distance) {
        return withinRadius(distance, PENDING_AUTHORITY_CHAGLUGLU_INK_RANGE);
    }

    /** PENDING AUTHORITY helper: true within the placeholder Clown throw range (disabled by default). */
    public static boolean isInClownThrowRange(final double distance) {
        return withinRadius(distance, PENDING_AUTHORITY_CLOWN_THROW_RANGE);
    }

    /**
     * PENDING AUTHORITY placeholder falloff (NOT real data; Clown path disabled
     * by default): linear interpolation of the placeholder centre/edge values
     * over the placeholder radius; 0 outside and for invalid input.
     */
    public static double clownBallExplosionDamage(final double distance) {
        if (!withinRadius(distance, PENDING_AUTHORITY_CLOWN_BALL_EXPLOSION_RADIUS)) {
            return 0.0;
        }
        final double t = distance / PENDING_AUTHORITY_CLOWN_BALL_EXPLOSION_RADIUS;
        return PENDING_AUTHORITY_CLOWN_BALL_MAX_DAMAGE - (PENDING_AUTHORITY_CLOWN_BALL_MAX_DAMAGE - PENDING_AUTHORITY_CLOWN_BALL_MIN_DAMAGE) * t;
    }

    /** PENDING AUTHORITY helper: true inside the placeholder Blaze ground-fire radius (disabled by default). */
    public static boolean isInBlazeGroundFire(final double distance) {
        return withinRadius(distance, PENDING_AUTHORITY_BLAZE_GROUND_FIRE_RADIUS);
    }

    /**
     * Ranged-only kinds whose contact/melee attacks are disabled (task-35):
     * Rainbow Zombie must stay at range, and Chagluglu (plus its hidden
     * carrier) must not melee (real source: tofix3 lines 40 and 73). This
     * behavioural restriction carries no numeric tuning and stays active even
     * while the pending Chagluglu ink attack is disabled.
     */
    public static boolean isMeleeDisabled(final ZombieKind kind) {
        return kind == ZombieKind.RAINBOW_ZOMBIE || kind == ZombieKind.CHAGLUGLU;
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
