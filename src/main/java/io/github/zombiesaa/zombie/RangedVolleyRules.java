package io.github.zombiesaa.zombie;

/**
 * Pure logic for the Rainbow Zombie's periodic multi-shot volley
 * (2026-12-19 18:12-18:15 user feedback: the Rainbow Zombie should fire
 * "隔一段时间射击多发子弹、间隔很大" instead of continuously shooting).
 *
 * <p>The original game has a Rainbow Zombie armed with a rainbow rifle; this
 * project previously had no ranged attack for it at all, so the volley is a
 * fresh <strong>[remake]</strong> behaviour. 2026-12-19 feedback ("彩虹僵尸应
 * 射出类似玩家的特效 而不是箭矢") replaced the visible arrow entity with a
 * player-rifle-style hit-scan bolt plus a rainbow dust streak; these numbers
 * are unchanged and remain placeholders until official data is available:</p>
 * <ul>
 *   <li>one volley every 5.0 s (100 ticks) — a long gap between volleys;</li>
 *   <li>3 bolts per volley;</li>
 *   <li>4 ticks (200 ms) between bolts inside a volley;</li>
 *   <li>3.0 damage per bolt (deliberately low — must never one-shot a player);</li>
 *   <li>2° random spread per arrow;</li>
 *   <li>only fires at the nearest living participant within 12 blocks and only
 *       with a clear line of sight.</li>
 * </ul>
 *
 * <p>Kept free of Bukkit types on purpose so it can be exercised by pure-JDK
 * unit tests / self-tests, matching the other {@code zombie/} rule classes
 * ({@link CubeSplitRules}, {@link RainbowArmorPalette}).</p>
 *
 * <p><b>Task-35 (2026-12-20):</b> the same pure rules class also pins the
 * Eye Hunter active bow from the real 1.8 EntityAIArrowAttack source note:
 * 15-block sight/attack range, 20 ticks of continuous line of sight before
 * standing still to fire, a distance-scaled 20..60 tick cooldown with charge
 * factor {@code clamp(distance / 15, 0.1, 1.0)}, and the vanilla 1.8 skeleton
 * arrow base damage (2.0 * charge) / launch speed 1.6. The server resolves the
 * real arrow hit and the existing flat armor rule applies without any special
 * diamond/netherite reduction. See the EYE_HUNTER_* constants below.</p>
 */
public final class RangedVolleyRules {
    /** [remake] interval between two volleys of the same zombie: 5.0 s. */
    public static final long VOLLEY_INTERVAL_MILLIS = 5_000L;

    /** [remake] bolts fired per volley. */
    public static final int VOLLEY_SIZE = 3;

    /** [remake] delay between bolts inside one volley: 4 ticks = 200 ms. */
    public static final int SHOT_INTERVAL_TICKS = 4;

    /** [remake] damage of a single volley bolt (low; cannot one-shot a player). */
    public static final double SHOT_DAMAGE = 3.0;

    /** [remake] per-arrow random spread half-angle in degrees. */
    public static final double SPREAD_DEGREES = 2.0;

    /** [remake] maximum distance (blocks) at which a target is acquired. */
    public static final double MAX_TARGET_DISTANCE = 12.0;

    /** Squared form of {@link #MAX_TARGET_DISTANCE} for cheap distance checks. */
    public static final double MAX_TARGET_DISTANCE_SQ = MAX_TARGET_DISTANCE * MAX_TARGET_DISTANCE;

    // ------------------------------------------- Eye Hunter bow (task-35)
    // Real-source 1.8 EntityAIArrowAttack ("E:\下载\1.8骷髅.txt", lines 14-16,
    // 34, 55, 61): attackRadius 15.0, seeTime >= 20 ticks before standing,
    // minRangedAttackTime 20, maxRangedAttackTime 60, charge factor
    // clamp(distance / attackRadius, 0.1, 1.0). Arrow uses the vanilla 1.8
    // skeleton base damage (2.0F * charge) and launch speed 1.6; the server
    // resolves the real arrow hit and the existing flat armor rule applies
    // unchanged (no special diamond/netherite reduction).
    /** Real source (1.8骷髅.txt): Eye Hunter sight / bow range in blocks. */
    public static final double EYE_HUNTER_RANGE = 15.0;
    /** Real source (1.8骷髅.txt): continuous line-of-sight ticks required before standing/shooting. */
    public static final int EYE_HUNTER_SEE_TICKS = 20;
    /** Real source (1.8骷髅.txt): minimum attack cooldown ticks (point blank). */
    public static final int EYE_HUNTER_MIN_COOLDOWN_TICKS = 20;
    /** Real source (1.8骷髅.txt): maximum attack cooldown ticks (at 15 blocks). */
    public static final int EYE_HUNTER_MAX_COOLDOWN_TICKS = 60;
    /** Vanilla 1.8 skeleton arrow launch speed (EntityArrow constructor 1.6F, blocks/tick). */
    public static final double EYE_HUNTER_ARROW_SPEED = 1.6;
    /**
     * Vanilla 1.8 skeleton base arrow damage multiplier: 2.0F * charge factor
     * (EntitySkeleton.attackEntityWithRangedAttack). This is the real bow base
     * damage, not a player-description target; the server's arrow hit and the
     * existing flat armor formula apply normally.
     */
    public static final double EYE_HUNTER_ARROW_DAMAGE = 2.0;
    /** Vanilla arrow gravity per tick used only for the aim-lift geometry. */
    public static final double EYE_HUNTER_ARROW_GRAVITY = 0.05;

    private RangedVolleyRules() {
    }

    /** Number of bolts delivered by one volley. */
    public static int volleySize() {
        return VOLLEY_SIZE;
    }

    /** Ticks between two bolts inside one volley. */
    public static int shotIntervalTicks() {
        return SHOT_INTERVAL_TICKS;
    }

    /** Milliseconds between two volleys of the same zombie. */
    public static long volleyIntervalMillis() {
        return VOLLEY_INTERVAL_MILLIS;
    }

    /** Damage dealt by a single volley bolt. */
    public static double shotDamage() {
        return SHOT_DAMAGE;
    }

    /** Per-arrow random spread half-angle in degrees. */
    public static double spreadDegrees() {
        return SPREAD_DEGREES;
    }

    /** Maximum target distance in blocks. */
    public static double maxTargetDistance() {
        return MAX_TARGET_DISTANCE;
    }

    /**
     * True when a volley is due at {@code nowMillis} given the zombie's
     * {@code nextVolleyAtMillis} deadline. A deadline of 0 (never fired) is
     * treated as ready.
     */
    public static boolean ready(final long nextVolleyAtMillis, final long nowMillis) {
        return nowMillis >= nextVolleyAtMillis;
    }

    /** Deadline of the next volley when one fires at {@code nowMillis}. */
    public static long nextVolleyAt(final long nowMillis) {
        return nowMillis + VOLLEY_INTERVAL_MILLIS;
    }

    /** True when a squared distance is inside the acquisition radius. */
    public static boolean inRange(final double distanceSquared) {
        return distanceSquared >= 0.0 && distanceSquared <= MAX_TARGET_DISTANCE_SQ;
    }

    /**
     * Scheduler delay (ticks) for shot {@code shotIndex} (0-based) inside one
     * volley: 0, 4, 8 … for {@link #SHOT_INTERVAL_TICKS} = 4.
     */
    public static int shotDelayTicks(final int shotIndex) {
        return Math.max(0, shotIndex) * SHOT_INTERVAL_TICKS;
    }

    /** True when a squared distance is within Eye Hunter's 15-block bow range. */
    public static boolean eyeHunterInRange(final double distanceSquared) {
        return distanceSquared >= 0.0 && distanceSquared <= EYE_HUNTER_RANGE * EYE_HUNTER_RANGE;
    }

    /**
     * 1.8 skeleton "charge" factor for Eye Hunter at {@code distance}:
     * {@code clamp(distance / 15, 0.1, 1.0)}. NaN clamps to the minimum 0.1.
     */
    public static double eyeHunterChargeFactor(final double distance) {
        final double ratio = Double.isNaN(distance) ? 0.0 : distance / EYE_HUNTER_RANGE;
        return Math.max(0.1, Math.min(1.0, ratio));
    }

    /**
     * [remake/source 1.8 skeleton] Eye Hunter attack cooldown in ticks:
     * linearly 20 ticks at distance 0 to 60 ticks at range 15 (held inside
     * those endpoints; NaN / negative treated as 0, above-range clamped).
     */
    public static int eyeHunterCooldownTicks(final double distance) {
        final double clamped = Double.isNaN(distance) ? 0.0 : Math.max(0.0, Math.min(EYE_HUNTER_RANGE, distance));
        final double t = clamped / EYE_HUNTER_RANGE;
        return (int) Math.round(EYE_HUNTER_MIN_COOLDOWN_TICKS
                + (EYE_HUNTER_MAX_COOLDOWN_TICKS - EYE_HUNTER_MIN_COOLDOWN_TICKS) * t);
    }

    /** Eye Hunter cooldown in milliseconds (50 ms per server tick). */
    public static long eyeHunterCooldownMillis(final double distance) {
        return eyeHunterCooldownTicks(distance) * 50L;
    }

    /**
     * Approximate vertical aim lead (blocks) so a 1.6-speed arrow reaches the
     * target eye despite vanilla gravity 0.05/tick: {@code 0.5 · g · (d/v)²},
     * clamped to distance 0..15. Purely a simple ballistic compensation; real
     * arrow drag is left to the server.
     */
    public static double eyeHunterAimLift(final double distance) {
        final double clamped = Double.isNaN(distance) ? 0.0
                : Math.max(0.0, Math.min(EYE_HUNTER_RANGE, distance));
        final double flightTicks = clamped / EYE_HUNTER_ARROW_SPEED;
        return 0.5 * EYE_HUNTER_ARROW_GRAVITY * flightTicks * flightTicks;
    }

    /**
     * Value to pass to {@code Arrow#setDamage} at {@code distance}: vanilla
     * 1.8 skeleton base damage {@code 2.0 * chargeFactor(distance)} (0.2 at
     * point blank up to 2.0 at 15 blocks). The server then resolves the actual
     * arrow hit using real arrow physics and the existing flat armor formula;
     * no inverse compensation or player-description-based reduction is applied.
     */
    public static double eyeHunterArrowBaseDamage(final double distance) {
        return EYE_HUNTER_ARROW_DAMAGE * eyeHunterChargeFactor(distance);
    }

    /** {@link #eyeHunterArrowBaseDamage(double)} at full 15-block charge (2.0). */
    public static double eyeHunterArrowBaseDamage() {
        return eyeHunterArrowBaseDamage(EYE_HUNTER_RANGE);
    }
}
