package io.github.zombiesaa.core.session;
import io.github.zombiesaa.core.content.UltimatePerkRules;

/**
 * Pure combat-number rules shared by the runtime.
 *
 * <h2>Critical hits</h2>
 * The local Wiki/NamuWiki notes describe the original critical as "the bullet
 * direction is slightly upward", without publishing an angle threshold.
 * 2026-12-20 user feedback: "暴击应当改成随子弹发射角度暴击 而不是指针；原作中
 * 霰弹枪是可以打出暴击+非暴击的伤害的" — the critical roll follows the
 * <b>projectile's own launch direction (after the weapon's spread)</b>, not the
 * player's crosshair aim. The runtime uses a deliberately small, documented
 * {@code [remake]} threshold: a projectile whose own direction vector (after
 * spread) has {@code y >= 0.03} (about 1.72 degrees upward) is a critical; the
 * {@code 0.03} is tested against the direction vector's vertical component
 * ({@code dir.getY()}), never against the aim/crosshair vector. Critical hits
 * pay 1.5x gold, floored like every other gold calculation. With Golden
 * Bullets the critical hit pays an additional +3 gold. Horizontal/downward
 * directions are unchanged from the accepted M3-0 behaviour.
 *
 * <p><b>Critical damage and armor bypass are separate settings.</b> Official
 * uses 1.5x base damage, Enhanced uses 2.0x; the damage multiplier is selected
 * through {@link GameplayOption#ENHANCED_CRIT_DAMAGE}. The separate
 * {@link GameplayOption#CRIT_ARMOR_BYPASS} switch is on in all three presets and
 * lets the full critical damage ignore the flat 1.8 armor and the Mega Magma
 * 90-armor layer; turning it off applies normal armor to the multiplied hit.
 * Critical <b>gold</b> always stays 1.5x, floored (Golden Bullets adds +3; not
 * sold in AA, the runtime passes {@code false}). Source (C grade): NamuWiki
 * weapon page — {@code 공격이
 * 방어력을 무시하고 들어감과 동시에 일반적으로 1.5배의 골드를 얻게 된다.}
 * ("the attack goes through ignoring defense and normally grants 1.5x gold")
 * plus the user's 2026-12-20 10:42 clarification "暴击就是1.5x伤害 不过可以等同
 * 无无视护甲 但就是1.5x伤害". The {@code y >= 0.03} threshold remains
 * {@code [remake]}.</p>
 *
 * <p><b>Per-weapon granularity (2026-12-20):</b> a Shotgun / Ultimate Shotgun
 * / Double Barrel Shotgun rolls <b>every pellet</b> from its own spread
 * direction, so one trigger pull can mix critical and non-critical pellets
 * (e.g. {@code +12 Gold (Critical Hit)} and {@code +8 Gold} chat lines);
 * Rainbow Rifle / Ultimate Pistol roll <b>each burst round</b> from that
 * round's own spread direction; the Flamethrower samples <b>one random cone
 * direction per trigger pull</b>; zero-spread weapons (Pistol, Rifle, Gold
 * Digger, Zombie Zapper) have {@code direction == aim}, so their direction's
 * y component equals the aim's y component.</p>
 *
 * <p><b>Stacked headshot and slime rules (2026-12-24 user feedback, stacked on top of
 * the unchanged upward-direction rule above):</b></p>
 * <ul>
 *   <li><b>Head region on any target height</b> ("目前低矮僵尸被打击是无法爆头的", then
 *       "高打低的正常僵尸也无法暴击 …… 在原先……的基础上叠加新的爆头判定"): a hit whose
 *       impact height on the target's unexpanded bounding box lies in its head region is
 *       a critical hit even when the trajectory is horizontal or downward. Head region =
 *       top {@link #LOW_HEADSHOT_ZONE_FRACTION} (30 %) of the box height for short targets
 *       (height {@code <=} {@link #LOW_HEADSHOT_ZONE_MAX_HEIGHT} = 1.40 m, e.g. baby
 *       zombies), or top {@link #HEADSHOT_ZONE_FRACTION} (15 %) for taller targets
 *       (standing zombie 1.95 m -> y >= 1.6575, crown/forehead above the 1.62 m eye line,
 *       so horizontal body/eye-level shots still follow the original rule while head hits
 *       and high-ground downward headshots crit).</li>
 *   <li><b>Slime / Magma Cube rule</b> ("为史莱姆新增规则: 大于中心0.5必定暴击"): on slimes
 *       and magma cubes, a hit landing strictly above {@code centerY + 0.5}
 *       ({@link #SLIME_CENTER_CRIT_OFFSET}) is always critical regardless of angle.</li>
 * </ul>
 * <p>Body hits outside these positional zones keep the original
 * {@code directionY >= 0.03} rule. Spread weapons (Shotgun per pellet, Rainbow per round)
 * still roll per projectile, so one trigger pull can mix critical and non-critical hits.</p>
 */
public final class CombatRules {
    /**
     * Neutral baseline; the temporary 2.0x default-damage balance pass was
     * reverted. Non-crit, no-perk hits use the published weapon/skill tables
     * unchanged; only the gameplay switches and ULTIMATE PERK may amplify them.
     * Kept as a named constant so tooltip/test helpers share one baseline.
     */
    public static final double BASE_PLAYER_DAMAGE_MULTIPLIER = 1.0;

    /** Minimum upward y component of the projectile's own direction (after spread) for a critical hit (about 1.72 degrees up). */
    public static final double CRIT_MIN_AIM_Y = 0.03;

    /**
     * Bounding-box height (blocks) up to which a target uses the deep
     * {@link #LOW_HEADSHOT_ZONE_FRACTION} head region (baby zombies ~0.98 m,
     * wolves ~0.85 m, small slimes). Taller targets use
     * {@link #HEADSHOT_ZONE_FRACTION}.
     */
    public static final double LOW_HEADSHOT_ZONE_MAX_HEIGHT = 1.40;

    /** Top fraction of a short target's box used as its head region (0.30 = top 30%). */
    public static final double LOW_HEADSHOT_ZONE_FRACTION = 0.30;

    /**
     * Top fraction of a taller target's box used as its head region (0.15 =
     * top 15%; on a 1.95 m standing zombie that is y >= 1.6575, crown/forehead
     * above the 1.62 m eye line so level body/eye shots keep the direction
     * rule while downward high-ground headshots crit). {@code [remake]}.
     */
    public static final double HEADSHOT_ZONE_FRACTION = 0.15;

    /**
     * Slime / Magma Cube positional crit offset: a hit strictly more than
     * this many blocks above the box's vertical center is guaranteed critical
     * (2026-12-24 user: "为史莱姆新增规则: 大于中心0.5必定暴击").
     */
    public static final double SLIME_CENTER_CRIT_OFFSET = 0.5;

    /**
     * Critical <b>gold</b> multiplier in percent (150 = 1.5x, floored). Gold
     * stays on the official 1.5x value in both gameplay presets; the damage
     * multiplier is selected separately from {@link GameplayOptions}.
     */
    public static final long CRIT_PERCENT = 150L;
    public static final long ENHANCED_CRIT_PERCENT = 200L;

    /** Official critical damage multiplier (1.5x). */
    public static final double OFFICIAL_CRIT_DAMAGE_MULTIPLIER = 1.5;
    /** Enhanced critical damage multiplier (2.0x), configurable independently. */
    public static final double ENHANCED_CRIT_DAMAGE_MULTIPLIER = 2.0;

    /** Extra gold paid on a critical hit while Golden Bullets is owned. */
    public static final long GOLDEN_BULLETS_CRIT_BONUS = 3L;

    /**
     * Frozen Bullets slow duration in milliseconds. The original only says
     * "slowed by 25% for several seconds"; 4 seconds is a {@code [remake]}
     * duration.
     */
    public static final long FROZEN_BULLETS_DURATION_MILLIS = 4_000L;

    /**
     * Flame Bullets / Flamethrower burn duration in milliseconds.
     * {@code [remake]} duration: the original does not publish a fixed value.
     */
    public static final long FLAME_BURN_DURATION_MILLIS = 5_000L;

    private CombatRules() {
    }

    /**
     * Whether a projectile travelling in a direction whose vertical component
     * is {@code directionY} is a critical hit under the documented
     * approximation. Callers pass the projectile's OWN post-spread direction
     * ({@code direction.getY()}); for zero-spread weapons that equals the
     * aim's y. The value is never the crosshair aim's y for a spread shot.
     */
    public static boolean isCriticalShot(final double directionY) {
        return directionY >= CRIT_MIN_AIM_Y;
    }

    /** Axis-aligned bounding box in world coordinates (pure JDK value). */
    public record BoxBounds(double minX, double minY, double minZ,
                            double maxX, double maxY, double maxZ) {
        public double height() {
            return maxY - minY;
        }

        public double centerY() {
            return (minY + maxY) * 0.5;
        }

        public boolean valid() {
            return Double.isFinite(minX) && Double.isFinite(maxX)
                    && Double.isFinite(minY) && Double.isFinite(maxY)
                    && Double.isFinite(minZ) && Double.isFinite(maxZ)
                    && maxX >= minX && maxY >= minY && maxZ >= minZ;
        }
    }

    /**
     * Whether {@code hitY} lies inside the head region of {@code box}: top
     * {@link #LOW_HEADSHOT_ZONE_FRACTION} (30 %) for short targets (height
     * {@code <=} {@link #LOW_HEADSHOT_ZONE_MAX_HEIGHT}) or top
     * {@link #HEADSHOT_ZONE_FRACTION} (15 %) for taller targets. Applies to
     * every target height (stacked on the direction rule); points outside the
     * box's vertical extent never count.
     */
    public static boolean isHeadshotZone(final double hitY, final BoxBounds box) {
        if (box == null || !box.valid() || !Double.isFinite(hitY) || box.height() <= 0.0) {
            return false;
        }
        final double fraction = box.height() <= LOW_HEADSHOT_ZONE_MAX_HEIGHT
                ? LOW_HEADSHOT_ZONE_FRACTION : HEADSHOT_ZONE_FRACTION;
        final double headMinY = box.maxY() - box.height() * fraction;
        return hitY >= headMinY - 1.0e-6 && hitY <= box.maxY() + 1.0e-6
                && hitY >= box.minY() - 1.0e-6;
    }

    /**
     * Slime / Magma Cube rule ("大于中心0.5必定暴击"): true when {@code hitY} is
     * strictly above {@code centerY + SLIME_CENTER_CRIT_OFFSET} (and inside the
     * box's vertical span).
     */
    public static boolean isSlimeAboveCenterCrit(final double hitY, final BoxBounds box) {
        if (box == null || !box.valid() || !Double.isFinite(hitY)) {
            return false;
        }
        return hitY > box.centerY() + SLIME_CENTER_CRIT_OFFSET
                && hitY <= box.maxY() + 1.0e-6 && hitY >= box.minY() - 1.0e-6;
    }

    /**
     * Full stacked critical decision for a projectile landing at height
     * {@code hitY} on a target with bounding box {@code box}:
     * <ol>
     *   <li>original upward launch direction ({@link #isCriticalShot(double)}, {@code directionY >= 0.03});</li>
     *   <li>head-region hit on any target height ({@link #isHeadshotZone});</li>
     *   <li>slime / magma cube hit above {@code centerY + 0.5} when {@code slime} is true.</li>
     * </ol>
     */
    public static boolean isCriticalShot(final double directionY, final double hitY,
                                         final BoxBounds box, final boolean slime) {
        if (isCriticalShot(directionY) || isHeadshotZone(hitY, box)) {
            return true;
        }
        return slime && isSlimeAboveCenterCrit(hitY, box);
    }

    /** Non-slime overload of {@link #isCriticalShot(double, double, BoxBounds, boolean)}. */
    public static boolean isCriticalShot(final double directionY, final double hitY,
                                         final BoxBounds box) {
        return isCriticalShot(directionY, hitY, box, false);
    }

    /**
     * World Y of the point where the ray from {@code (originX, originY, originZ)}
     * along {@code (dirX, dirY, dirZ)} first enters {@code box}, or
     * {@code Double.NaN} when the ray misses the real (unexpanded) box within
     * {@code maxDistance} blocks. The direction is normalised internally, so
     * non-unit vectors yield the same entry point; if the origin is already
     * inside the box the entry height is the origin's own Y.
     */
    public static double rayBoxEntryY(final double originX, final double originY, final double originZ,
                                      final double dirX, final double dirY, final double dirZ,
                                      final BoxBounds box, final double maxDistance) {
        if (box == null || !box.valid() || !(maxDistance > 0.0) || !Double.isFinite(maxDistance)) {
            return Double.NaN;
        }
        if (!Double.isFinite(originX) || !Double.isFinite(originY) || !Double.isFinite(originZ)
                || !Double.isFinite(dirX) || !Double.isFinite(dirY) || !Double.isFinite(dirZ)) {
            return Double.NaN;
        }
        final double length = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
        if (!(length > 1.0e-12) || !Double.isFinite(length)) {
            return Double.NaN;
        }
        final double[] o = {originX, originY, originZ};
        final double[] d = {dirX / length, dirY / length, dirZ / length};
        final double[] min = {box.minX(), box.minY(), box.minZ()};
        final double[] max = {box.maxX(), box.maxY(), box.maxZ()};
        double tMin = 0.0;
        double tMax = maxDistance;
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(d[axis]) < 1.0e-12) {
                if (o[axis] < min[axis] || o[axis] > max[axis]) {
                    return Double.NaN;
                }
                continue;
            }
            double t1 = (min[axis] - o[axis]) / d[axis];
            double t2 = (max[axis] - o[axis]) / d[axis];
            if (t1 > t2) {
                final double swap = t1;
                t1 = t2;
                t2 = swap;
            }
            if (t1 > tMin) {
                tMin = t1;
            }
            if (t2 < tMax) {
                tMax = t2;
            }
            if (tMin > tMax) {
                return Double.NaN;
            }
        }
        final double y = o[1] + d[1] * tMin;
        return Math.max(min[1], Math.min(max[1], y));
    }

    /**
     * Gold for one landed projectile before the session's Double Gold
     * multiplier is applied. On a critical hit the base is multiplied by
     * 1.5 and floored; Golden Bullets then adds +3. A non-critical hit is
     * exactly {@code baseHitGold}, preserving the M3-0 numbers (Pistol 10,
     * Rifle 7, Shotgun 8 per pellet, Knife 10).
     */
    /** Selected critical gold percent: official 150% (1.5x), enhanced 200% (2.0x). */
    public static long criticalGoldPercent(final GameplayOptions options) {
        return options != null && options.enhancedCritDamage()
                ? ENHANCED_CRIT_PERCENT : CRIT_PERCENT;
    }

    public static long hitGold(final long baseHitGold, final boolean critical,
                               final boolean goldenBullets) {
        return hitGold(baseHitGold, critical, goldenBullets, GameplayOptions.OFFICIAL);
    }

    public static long hitGold(final long baseHitGold, final boolean critical,
                               final boolean goldenBullets, final GameplayOptions options) {
        if (baseHitGold < 0L) {
            throw new IllegalArgumentException("baseHitGold must be >= 0: " + baseHitGold);
        }
        if (!critical) {
            return baseHitGold;
        }
        final long scaled = GameRules.applyPercent(baseHitGold, criticalGoldPercent(options));
        if (!goldenBullets) {
            return scaled;
        }
        return scaled > Long.MAX_VALUE - GOLDEN_BULLETS_CRIT_BONUS
                ? Long.MAX_VALUE : scaled + GOLDEN_BULLETS_CRIT_BONUS;
    }

    /** Selected critical damage multiplier: official 1.5x, enhanced 2.0x. */
    public static double criticalDamageMultiplier(final GameplayOptions options) {
        return options != null && options.enhancedCritDamage()
                ? ENHANCED_CRIT_DAMAGE_MULTIPLIER : OFFICIAL_CRIT_DAMAGE_MULTIPLIER;
    }

    /**
     * Critical hit damage for a base hit under the supplied session switches:
     * {@code max(0, baseDamage) × 1.5} (Official) or {@code × 2.0} (Enhanced).
     */
    public static double criticalDamage(final double baseDamage, final GameplayOptions options) {
        return Math.max(0.0, baseDamage) * criticalDamageMultiplier(options);
    }

    /** Official-default overload retained for pure rules/tests. */
    public static double criticalDamage(final double baseDamage) {
        return criticalDamage(baseDamage, GameplayOptions.OFFICIAL);
    }

    /**
     * Damage of one pellet / projectile whose own launch direction has vertical
     * component {@code directionY}: {@code criticalDamage(baseDamage)} (= base
     * × 1.5) on a critical direction, {@code max(0, baseDamage)} otherwise.
     * The critical 1.5x damage also ignores armor via
     * {@link #pelletArmorBypassFor(double, double)}.
     */
    public static double pelletDamageFor(final double baseDamage, final double directionY,
                                         final GameplayOptions options) {
        return isCriticalShot(directionY)
                ? criticalDamage(baseDamage, options) : Math.max(0.0, baseDamage);
    }

    /** Official-default overload retained for pure rules/tests. */
    public static double pelletDamageFor(final double baseDamage, final double directionY) {
        return pelletDamageFor(baseDamage, directionY, GameplayOptions.OFFICIAL);
    }

    /**
     * The armor-bypassing (critical) share of one hit: for a critical hit the
     * whole DEALT damage ignores armor when the separate
     * {@link GameplayOption#CRIT_ARMOR_BYPASS} switch is on; when it is off or
     * the hit is not critical, nothing bypasses armor. {@code dealtDamage} is
     * already the selected critical damage amount. This is the
     * {@code bypassDamage} fed into
     * {@code RuntimeSupport.damageZombieFromSession(..., armorBypassAmount)}.
     */
    public static double armorBypassDamage(final double dealtDamage, final boolean critical,
                                           final GameplayOptions options) {
        final boolean bypass = options == null || options.critArmorBypass();
        return critical && bypass ? Math.max(0.0, dealtDamage) : 0.0;
    }

    /** Official-default overload: critical armor bypass is on in the official preset. */
    public static double armorBypassDamage(final double dealtDamage, final boolean critical) {
        return armorBypassDamage(dealtDamage, critical, GameplayOptions.OFFICIAL);
    }

    /**
     * Per-projectile armor bypass: a critical direction bypasses its full
     * critical damage ({@code criticalDamage(baseDamage)} = base × 1.5);
     * any other direction bypasses 0.
     */
    public static double pelletArmorBypassFor(final double baseDamage, final double directionY,
                                              final GameplayOptions options) {
        if (!isCriticalShot(directionY)) {
            return 0.0;
        }
        final double critDamage = criticalDamage(baseDamage, options);
        return armorBypassDamage(critDamage, true, options);
    }

    /** Official-default overload retained for pure rules/tests. */
    public static double pelletArmorBypassFor(final double baseDamage, final double directionY) {
        return pelletArmorBypassFor(baseDamage, directionY, GameplayOptions.OFFICIAL);
    }

    /**
     * Pure legacy helper from task-39: scales a negative modern
     * {@code DamageModifier.ARMOR} correction down to the non-critical share
     * ({@code armorModifier * (base - clamp(bypass, 0, base)) / base}; a fully
     * critical hit returns 0, e.g. {@code (9, 9, -5) → 0}, {@code (9, 4.5, -5)
     * → -2.5}). <b>Since task-40 (2026-12-20) the runtime no longer calls
     * this</b>: {@code GameManager.applySessionArmorRules} computes the flat
     * 1.8 armor modifier itself and overwrites {@code ARMOR} with
     * {@code -(base - bypass) × factor}. The function is kept (and stays
     * unit-tested) as a general tool only.
     *
     * <p>Returns {@code armorModifier} unchanged when {@code baseDamage <= 0}
     * or {@code armorModifier >= 0}.</p>
     */
    public static double armorModifierAfterBypass(final double baseDamage, final double bypassDamage,
                                                   final double armorModifier) {
        if (baseDamage <= 0.0 || armorModifier >= 0.0) {
            return armorModifier;
        }
        final double bypass = Math.min(Math.max(0.0, bypassDamage), baseDamage);
        final double remaining = baseDamage - bypass;
        if (remaining <= 0.0) {
            return 0.0;
        }
        return armorModifier * remaining / baseDamage;
    }

    /**
     * Hit gold of one pellet / projectile whose own launch direction has
     * vertical component {@code directionY}: {@link #hitGold(long, boolean, boolean)}
     * with the critical flag rolled from that direction (Golden Bullets is not
     * part of these weapon hit-gold awards, so the bonus flag is false).
     */
    public static long pelletHitGoldFor(final long baseHitGold, final double directionY) {
        return pelletHitGoldFor(baseHitGold, directionY, GameplayOptions.OFFICIAL);
    }

    public static long pelletHitGoldFor(final long baseHitGold, final double directionY,
                                        final GameplayOptions options) {
        return hitGold(baseHitGold, isCriticalShot(directionY), false, options);
    }

    /** Applies a percentage to a base fire interval, floored, never negative. */
    public static long intervalMillis(final long baseMillis, final long percent) {
        return GameRules.applyPercent(Math.max(0L, baseMillis), Math.max(0L, percent));
    }

    /**
     * Final direct-damage multiplier for one player: neutral baseline times
     * the player's ULTIMATE PERK multiplier. Damage is kept
     * as {@code double}; never floor it (Shotgun pellets are 4.5 base).
     */
    public static double playerDamageMultiplier(final int playerCount, final int ultimatePerkLevel) {
        return BASE_PLAYER_DAMAGE_MULTIPLIER
                * io.github.zombiesaa.core.content.UltimatePerkRules.damageMultiplier(
                        playerCount, ultimatePerkLevel);
    }

    /**
     * Base to which the flat player armor reduction applies. Official sword
     * blocking is applied first (the BLOCKING modifier is negative), so armor
     * must only see the remaining positive damage. Enhanced deliberately keeps
     * the legacy behavior of applying armor to the full pre-block base (which
     * can stack to full immunity with high armor).
     */
    public static double playerArmorDamageBase(final double baseDamage,
                                               final double blockingModifier,
                                               final boolean enhancedSwordBlock) {
        if (enhancedSwordBlock) {
            return Math.max(0.0, baseDamage);
        }
        return Math.max(0.0, baseDamage + Math.min(0.0, blockingModifier));
    }
}
