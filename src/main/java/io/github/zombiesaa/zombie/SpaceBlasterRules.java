package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

/**
 * Pure logic and tuning constants for the Space Blaster / Mini Space Blaster
 * hit-scan bullet (2026-12-20 16:0x user feedback: "space blaster 攻击方式与
 * 彩虹僵尸类似 都是发射子弹 但是单次伤害高").
 *
 * <h2>What the source material says (NamuWiki/tofix3 + Fandom)</h2>
 * <ul>
 *   <li><b>Space Blaster</b> (tofix3, archived in
 *       {@code verify/2026-12-19_1719_tofix3_round.md} §4): it is a ranged
 *       enemy holding an iron horse armor "as a gun"; within its effective
 *       range it fires bullets with a <b>100% hit rate</b>. When a bullet is
 *       fired at the target player, another player standing in the bullet path
 *       is the one that gets hit. A player wearing diamond leggings or better
 *       takes no actual damage from it; from round 55 its attack power rises
 *       sharply and from round 60 dozens of stronger mini versions appear.
 *       The archived source says it can also melee, but the user's 2026-12-22
 *       rule makes the Space Blaster family ranged-only like the Rainbow
 *       Zombie: no melee target acquisition and no contact damage.</li>
 *   <li><b>Mini Space Blaster</b> (tofix3): a baby Space Blaster, 250 HP,
 *       3/4 iron armor + iron horse armor; even a full diamond set loses
 *       "about 5 HP" per hit, so its attack power is far superior to the
 *       regular one; "bullets rain down from all directions" and it also has a
 *       100% hit rate within its attack range.</li>
 *   <li>Fandom wiki: the Space Blaster "causes little damage but is a
 *       significant threat in swarms"; R60+ baby variants have 250 HP and
 *       increased attack damage.</li>
 * </ul>
 *
 * <h2>[remake] tuning (no official fire-rate/damage numbers exist)</h2>
 * <p>The user's stat table lists Attack Power 3.0 for the Space Blaster, but
 * the user explicitly asked for a higher single-hit ranged damage than the
 * Rainbow Zombie's 3.0 bolt. All numbers below are <b>[remake]</b> choices
 * guided by the lead's 6.0–8.0 suggestion, the source notes and balance
 * against the plugin's flat 1.8 armor rule ({@code armor / 25} reduction, so
 * full diamond = 80%):</p>
 * <ul>
 *   <li><b>Separate timers per kind</b> (2026-12-24 user: "space blaster/mini
 *       space blaster 共用了一个 timer" is a bug — do not confuse the two):
 *       regular Space Blaster keeps <b>4.5 s (90 ticks)</b> between shots;
 *       Mini Space Blaster uses its own faster <b>1.5 s (30 ticks)</b>
 *       interval ("bullets rain down from all directions"). One volley is a
 *       single shot. Each zombie also stores its deadline by its own entity
 *       UUID, so firing/spawning one kind never resets or delays another.
 *       The existing 500 ms {@code maintainZombies} pass adds at most 0.5 s of
 *       scheduling jitter, exactly like the Rainbow volley.</li>
 *   <li><b>±0.3 s timer jitter (Enhanced; 2026-12-25 user):</b> the
 *       {@code space_blaster_timer_jitter} gameplay option (Enhanced default,
 *       AA only) makes every Space Blaster family timer — the first shot
 *       after spawn and each subsequent shot, regular and Mini alike — roll
 *       uniformly within ±0.3 s ({@link #VOLLEY_JITTER_MILLIS} = ±300 ms) of
 *       that kind's base interval. Regular: 4.2–4.8 s around 4.5 s; Mini:
 *       1.2–1.8 s around 1.5 s. Official (option off) keeps the fixed
 *       4.5 s / 1.5 s timers with no jitter. The Rainbow Zombie's 5 s timer
 *       is never jittered.</li>
 *   <li><b>1 bullet per volley</b>, 0 ticks between bullets (a single shot,
 *       no burst).</li>
 *   <li><b>8.0 damage</b> for a regular Space Blaster: top of the lead's
 *       6.0–8.0 range, 2.67× a Rainbow bolt. After flat 1.8 armor: 8.0
 *       unarmored, 3.2 vs full iron (60%), 1.6 vs full diamond (80%). It
 *       cannot one-shot a 20 HP player from full health.</li>
 *   <li><b>10.0 damage</b> for a Mini Space Blaster (+25%): the source says
 *       the mini's attack is far superior to the regular one (and 250 HP /
 *       3/4 iron armor is archived). A literal reading of "about 5 HP even
 *       through full diamond" would mean ~25 raw damage under the flat 1.8
 *       rule, which would one-shot any unarmored/low-health player and, with
 *       up to 60 minis in R60, be unplayable; 10.0 keeps it the hardest
 *       non-boss ranged hit (Rainbow 3.0, Guardian laser 5.0, Ghast fireball
 *       up to 10.0) without one-shotting a full-health player.</li>
 *   <li><b>0° spread</b> — the source's "100% hit rate within range": the
 *       bolt is aimed straight at the target's eyes; it can still be stopped
 *       by a solid block or hit another session player standing in the line
 *       (the source explicitly says the player in the bullet path is hit).</li>
 *   <li><b>16.0 blocks</b> effective range — slightly longer than the
 *       Rainbow volley's 12 blocks, fitting a firearm-style enemy.</li>
 *   <li><b>Hit-scan</b> ("弹速": instant, 0 tick travel): no arrow/fireball
 *       entity, the ray is evaluated when the shot fires, exactly like the
 *       Rainbow bolt.</li>
 * </ul>
 *
 * <p>Kept free of Bukkit types so it can be exercised by pure-JDK callers,
 * matching {@link RangedVolleyRules}, {@link FireballRules} and
 * {@link SpecialMobRules}.</p>
 */
public final class SpaceBlasterRules {
    /** [remake] interval between two shots of a regular Space Blaster: 4.5 s. */
    public static final long SPACE_BLASTER_VOLLEY_INTERVAL_MILLIS = 4_500L;

    /** [remake] interval between two shots of a Mini Space Blaster: 1.5 s (independent, faster timer). */
    public static final long MINI_SPACE_BLASTER_VOLLEY_INTERVAL_MILLIS = 1_500L;

    /**
     * [remake] uniform ±0.3 s (±300 ms) jitter applied to each Space Blaster
     * family timer (regular and Mini alike) when the Enhanced timer-jitter
     * option is on; inclusive at both ends. Official keeps the base interval.
     */
    public static final long VOLLEY_JITTER_MILLIS = 300L;

    /**
     * Legacy alias for the regular Space Blaster interval. Prefer
     * {@link #volleyIntervalMillis(ZombieKind)} so Mini Space Blaster never
     * shares the regular kind's timer.
     */
    public static final long VOLLEY_INTERVAL_MILLIS = SPACE_BLASTER_VOLLEY_INTERVAL_MILLIS;

    /** [remake] bullets per volley: a single high-damage shot. */
    public static final int VOLLEY_SIZE = 1;

    /** [remake] delay between bolts inside one volley: none (single shot). */
    public static final int SHOT_INTERVAL_TICKS = 0;

    /** [remake] damage of one regular Space Blaster bullet. */
    public static final double SPACE_BLASTER_DAMAGE = 8.0;

    /** [remake] damage of one Mini Space Blaster bullet (stronger than the regular kind). */
    public static final double MINI_SPACE_BLASTER_DAMAGE = 10.0;

    /** [remake] no spread: the source gives the Space Blaster a 100% hit rate inside its range. */
    public static final double SPREAD_DEGREES = 0.0;

    /** [remake] maximum effective range (blocks) of the bullet / target acquisition. */
    public static final double MAX_TARGET_DISTANCE = 16.0;

    /** Squared form of {@link #MAX_TARGET_DISTANCE} for cheap distance checks. */
    public static final double MAX_TARGET_DISTANCE_SQ = MAX_TARGET_DISTANCE * MAX_TARGET_DISTANCE;

    private SpaceBlasterRules() {
    }

    /** True for the two Space Blaster family kinds that use this bullet. */
    public static boolean isSpaceBlaster(final ZombieKind kind) {
        return kind == ZombieKind.SPACE_BLASTER || kind == ZombieKind.MINI_SPACE_BLASTER;
    }

    /** [remake] damage of one bullet for {@code kind}; 0.0 for every other kind. */
    public static double shotDamage(final ZombieKind kind) {
        if (kind == ZombieKind.MINI_SPACE_BLASTER) {
            return MINI_SPACE_BLASTER_DAMAGE;
        }
        if (kind == ZombieKind.SPACE_BLASTER) {
            return SPACE_BLASTER_DAMAGE;
        }
        return 0.0;
    }

    /** Number of bullets delivered by one volley. */
    public static int volleySize() {
        return VOLLEY_SIZE;
    }

    /** Ticks between two bullets inside one volley. */
    public static int shotIntervalTicks() {
        return SHOT_INTERVAL_TICKS;
    }

    /** Milliseconds between two volleys of the same zombie. */
    public static long volleyIntervalMillis() {
        return SPACE_BLASTER_VOLLEY_INTERVAL_MILLIS;
    }

    /**
     * Base per-kind shot interval in milliseconds: regular Space Blaster
     * 4500 ms, Mini Space Blaster 1500 ms, and 0 for kinds outside the family.
     * {@link #volleyIntervalMillis(ZombieKind, boolean, RandomGenerator)}
     * adds the optional ±{@link #VOLLEY_JITTER_MILLIS} jitter.
     */
    public static long volleyIntervalMillis(final ZombieKind kind) {
        if (kind == ZombieKind.SPACE_BLASTER) {
            return SPACE_BLASTER_VOLLEY_INTERVAL_MILLIS;
        }
        if (kind == ZombieKind.MINI_SPACE_BLASTER) {
            return MINI_SPACE_BLASTER_VOLLEY_INTERVAL_MILLIS;
        }
        return 0L;
    }

    /**
     * Actual timer interval for one Space Blaster family shot. With
     * {@code jitter} true (Enhanced option) the kind's base interval gets a
     * uniform random offset in
     * {@code [-VOLLEY_JITTER_MILLIS, +VOLLEY_JITTER_MILLIS]} (both ends
     * inclusive); with {@code jitter} false (Official) the base interval is
     * returned unchanged. Kinds outside the family always return 0. A fresh
     * offset is rolled for every timer, including the first shot after spawn.
     */
    public static long volleyIntervalMillis(final ZombieKind kind, final boolean jitter,
                                            final RandomGenerator random) {
        final long base = volleyIntervalMillis(kind);
        if (!jitter || base <= 0L || VOLLEY_JITTER_MILLIS <= 0L) {
            return base;
        }
        return base + random.nextLong(-VOLLEY_JITTER_MILLIS, VOLLEY_JITTER_MILLIS + 1L);
    }

    /** Per-bullet spread half-angle in degrees. */
    public static double spreadDegrees() {
        return SPREAD_DEGREES;
    }

    /** Maximum target distance in blocks. */
    public static double maxTargetDistance() {
        return MAX_TARGET_DISTANCE;
    }

    /** True when a squared distance is inside the effective range. */
    public static boolean inRange(final double distanceSquared) {
        return distanceSquared >= 0.0 && distanceSquared <= MAX_TARGET_DISTANCE_SQ;
    }

    /** True when a bullet is due at {@code nowMillis}; 0 (never fired) is treated as ready. */
    public static boolean ready(final long nextVolleyAtMillis, final long nowMillis) {
        return nowMillis >= nextVolleyAtMillis;
    }

    /**
     * Legacy fixed-base deadline for the regular Space Blaster (no jitter).
     * Prefer {@link #nextVolleyAt(ZombieKind, long, boolean)}.
     */
    public static long nextVolleyAt(final long nowMillis) {
        return nowMillis + SPACE_BLASTER_VOLLEY_INTERVAL_MILLIS;
    }

    /**
     * Per-kind deadline of the next shot when one fires (or first spawns) at
     * {@code nowMillis}. {@code jitter} selects the Enhanced ±0.3 s roll
     * (true) or the fixed Official base interval (false).
     */
    public static long nextVolleyAt(final ZombieKind kind, final long nowMillis,
                                    final boolean jitter) {
        return nextVolleyAt(kind, nowMillis, jitter, ThreadLocalRandom.current());
    }

    /** Per-kind deadline with an explicit random source and jitter switch. */
    public static long nextVolleyAt(final ZombieKind kind, final long nowMillis,
                                    final boolean jitter, final RandomGenerator random) {
        return nowMillis + volleyIntervalMillis(kind, jitter, random);
    }

    /**
     * Scheduler delay (ticks) for shot {@code shotIndex} (0-based) inside one
     * volley: 0 for every shot because {@link #SHOT_INTERVAL_TICKS} is 0.
     */
    public static int shotDelayTicks(final int shotIndex) {
        return Math.max(0, shotIndex) * SHOT_INTERVAL_TICKS;
    }
}
