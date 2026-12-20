package io.github.zombiesaa.game;

/**
 * Pure combat-number rules shared by the runtime and the dependency-free
 * self-tests.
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
 * <p><b>2026-12-20 10:16 original-mechanics correction (task-39): a critical
 * hit does NOT multiply damage — it deals the FULL base damage and IGNORES
 * ARMOR</b> (vanilla armor and the Mega Magma 90-armor custom layer alike);
 * normal hits keep vanilla armor reduction. Source (C grade): NamuWiki weapon
 * page — {@code 공격이 방어력을 무시하고 들어감과 동시에 일반적으로 1.5배의
 * 골드를 얻게 된다. 또한, 황금탄 퍼크를 소유하고 있다면 3 골드를 추가로 얻는다.}
 * ("the attack goes through ignoring defense and normally grants 1.5x gold;
 * with the Golden Bullets perk another 3 gold") — and Hypixel forum 2018
 * Eldo123's in-game test (critical = full damage ignoring armor; body hits
 * follow vanilla armor: pistol 6 → leather 4 / chain 3 / iron 2.5, zombies
 * having 2 innate defense + equipped armor). The {@code y >= 0.03} threshold
 * remains {@code [remake]}; the {@code 1.5x GOLD} rule and the Golden Bullets
 * {@code +3} gold formula are unchanged (Golden Bullets is not sold in AA;
 * the runtime passes {@code false}).</p>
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
 */
public final class CombatRules {
    /** Minimum upward y component of the projectile's own direction (after spread) for a critical hit (about 1.72 degrees up). */
    public static final double CRIT_MIN_AIM_Y = 0.03;

    /**
     * Critical <b>gold</b> multiplier in percent (150 = 1.5x gold on a critical
     * hit). Damage is never multiplied: a critical hit deals the full base
     * damage and bypasses armor (task-39, 2026-12-20).
     */
    public static final long CRIT_PERCENT = 150L;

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

    /**
     * Gold for one landed projectile before the session's Double Gold
     * multiplier is applied. On a critical hit the base is multiplied by
     * 1.5 and floored; Golden Bullets then adds +3. A non-critical hit is
     * exactly {@code baseHitGold}, preserving the M3-0 numbers (Pistol 10,
     * Rifle 7, Shotgun 8 per pellet, Knife 10).
     */
    public static long hitGold(final long baseHitGold, final boolean critical,
                               final boolean goldenBullets) {
        if (baseHitGold < 0L) {
            throw new IllegalArgumentException("baseHitGold must be >= 0: " + baseHitGold);
        }
        if (!critical) {
            return baseHitGold;
        }
        final long scaled = GameRules.applyPercent(baseHitGold, CRIT_PERCENT);
        if (!goldenBullets) {
            return scaled;
        }
        return scaled > Long.MAX_VALUE - GOLDEN_BULLETS_CRIT_BONUS
                ? Long.MAX_VALUE : scaled + GOLDEN_BULLETS_CRIT_BONUS;
    }

    /**
     * Damage of one pellet / projectile whose own launch direction has vertical
     * component {@code directionY}. <b>2026-12-20 original-mechanics correction
     * (task-39): a critical hit does NOT multiply damage</b> — it deals the
     * full base damage and bypasses armor. So this helper always returns
     * {@code max(0, baseDamage)}; the critical share is carried separately by
     * {@link #pelletArmorBypassFor(double, double)} (damage that ignores armor)
     * and {@link #pelletHitGoldFor(long, double)} (1.5x gold).
     */
    public static double pelletDamageFor(final double baseDamage, final double directionY) {
        return Math.max(0.0, baseDamage);
    }

    /**
     * The armor-bypassing share of one hit (task-39): for a critical hit the
     * whole base damage ({@code max(0, baseDamage)}) ignores armor; for a
     * non-critical hit nothing bypasses armor (0), so vanilla armor reduction
     * applies as before. This is the {@code bypassDamage} fed into
     * {@code GameRuntimeBase.damageZombieFromSession(..., armorBypassAmount)}
     * and {@code DamageReductionRules.applyArmorWithBypass}.
     */
    public static double armorBypassDamage(final double baseDamage, final boolean critical) {
        return critical ? Math.max(0.0, baseDamage) : 0.0;
    }

    /** Per-projectile armor bypass: {@link #armorBypassDamage(double, boolean)} with the critical rolled from {@code directionY}. */
    public static double pelletArmorBypassFor(final double baseDamage, final double directionY) {
        return armorBypassDamage(baseDamage, isCriticalShot(directionY));
    }

    /**
     * Adjusts vanilla's negative {@code DamageModifier.ARMOR} correction when a
     * hit carries an armor-bypassing (critical) share.
     *
     * <p>Vanilla builds the event as {@code BASE + ARMOR(+RESISTANCE...)} where
     * {@code ARMOR} is the negative armor reduction on the whole base damage.
     * Only the non-critical part of a hit may be reduced by armor, so the armor
     * correction is scaled down to that share:
     * {@code armorModifier * (base - clamp(bypass, 0, base)) / base}. A fully
     * critical hit (bypass == base) leaves {@code ARMOR = 0} → the hit lands
     * for full damage; a mixed hit (e.g. Shotgun pellets) keeps armor reduction
     * only on its non-critical share. Returns {@code armorModifier} unchanged
     * when {@code baseDamage <= 0} or {@code armorModifier >= 0} (nothing to
     * shrink, or no negative armor correction present).</p>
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
        return hitGold(baseHitGold, isCriticalShot(directionY), false);
    }

    /** Applies a percentage to a base fire interval, floored, never negative. */
    public static long intervalMillis(final long baseMillis, final long percent) {
        return GameRules.applyPercent(Math.max(0L, baseMillis), Math.max(0L, percent));
    }
}
