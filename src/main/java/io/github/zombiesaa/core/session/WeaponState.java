package io.github.zombiesaa.core.session;
import io.github.zombiesaa.core.content.WeaponType;

import java.util.Objects;

/**
 * Pure weapon logic: magazine/reserve ammo, fire-rate cooldown and reload
 * timing. No Bukkit/Paper types and no system clock: every time-aware method
 * takes the caller's monotonic millisecond timestamp as {@code now}. A single
 * instance is not thread-safe and is meant to be used from the server thread.
 *
 * <h2>Semantics</h2>
 * <ul>
 *   <li>Shot cooldown: a successful {@link #tryFire(long)} deducts one round
 *       (finite weapons only) and sets {@code nextFireAt = now + fireInterval}.
 *       Firing is allowed again exactly at {@code now >= nextFireAt}; a later
 *       shot restarts the interval from that shot's {@code now}.</li>
 *   <li>Fire refusal order in {@link #tryFire(long)}: {@code RELOADING} (an
 *       active reload), then {@code COOLDOWN} (fire interval still running),
 *       then {@code EMPTY} (finite weapon, empty magazine). A refused shot
 *       never changes ammo or the cooldown timestamp.</li>
 *   <li>Reload: {@link #beginReload(long)} only succeeds for a finite weapon
 *       that is not in an active reload, whose magazine is not full and whose
 *       reserve is positive. Repeating it while reloading returns
 *       {@code false} and neither resets the completion time nor touches
 *       ammo. Neither starting nor finishing a reload resets the shot
 *       cooldown.</li>
 *   <li>Settlement: a reload completes at {@code reloadCompleteAt = start +
 *       reloadMillis}. {@link #tick(long)} / {@link #finishReload(long)}
 *       settle it when {@code now >= reloadCompleteAt} and return
 *       {@code true} on the call that performed the settlement (otherwise
 *       {@code false}). Settlement moves up to the magazine's missing rounds
 *       from the reserve into the magazine; it never exceeds the magazine
 *       capacity and never makes either count negative.</li>
 *   <li>Time-aware convenience: {@link #tryFire(long)} and
 *       {@link #beginReload(long)} first settle a due reload themselves, so
 *       shooting at or after the completion instant works immediately even
 *       if {@code tick} was not called that tick. {@link #isReloading(long)}
 *       and {@link #getReloadRemainingMillis(long)} are pure queries: once
 *       {@code now >= reloadCompleteAt} they report not-reloading / 0 even
 *       before settlement runs. {@link #canReload(long)} is also pure and
 *       evaluates the state as it would be after settling a due reload.</li>
 *   <li>Knife (infinite/melee): never consumes ammo, never reports
 *       {@code EMPTY}, cannot reload; it only obeys the fire-rate cooldown.</li>
 * </ul>
 */
public final class WeaponState {
    /** Result of {@link WeaponState#tryFire(long)}. */
    public enum FireResult {
        /** Shot accepted; finite weapons consumed one round. */
        FIRED,
        /** Refused: the fire-rate cooldown has not elapsed yet. */
        COOLDOWN,
        /** Refused: a reload is still in progress. */
        RELOADING,
        /** Refused: the magazine is empty (finite weapons only). */
        EMPTY
    }

    public static final int MAX_OVERCLOCK_LEVEL = 3;
    public static final int OVERCLOCK_UNLOCK_ROUND = 106;
    private static final long[] OVERCLOCK_COSTS = {10_000L, 20_000L, 35_000L};

    private static final long NOT_FIRED_YET = Long.MIN_VALUE;

    private final WeaponType type;

    private int ammoInMagazine;
    private int reserveAmmo;
    /** RIP R106+ Overclock tier (0..3): +15% damage & +20% max reserve ammo per tier. */
    private int overclockLevel;

    /** Absolute time at which the next shot becomes legal; NOT_FIRED_YET initially. */
    private long nextFireAtMillis = NOT_FIRED_YET;

    /** True from a successful beginReload until the reload is settled. */
    private boolean reloading;
    /** Absolute completion time of the active reload; only meaningful while reloading. */
    private long reloadCompleteAtMillis;

    /**
     * Creates a weapon state with a full magazine and full reserve for finite
     * weapons; unlimited weapons start at 0/0 (see {@link WeaponType#KNIFE}).
     *
     * @param type weapon type, non-null
     * @throws NullPointerException if {@code type} is null
     */
    public WeaponState(final WeaponType type) {
        this.type = Objects.requireNonNull(type, "type");
        this.ammoInMagazine = type.isInfiniteAmmo() ? 0 : type.getMagazineSize();
        this.reserveAmmo = type.isInfiniteAmmo() ? 0 : type.getReserveAmmo();
    }

    public WeaponType getType() {
        return type;
    }

    /** Convenience for {@code getType().isInfiniteAmmo()}. */
    public boolean isInfiniteAmmo() {
        return type.isInfiniteAmmo();
    }

    /**
     * Rounds currently in the magazine. Always 0 for the Knife (unlimited
     * weapons do not track rounds).
     */
    public int getAmmoInMagazine() {
        return ammoInMagazine;
    }

    /** Rounds currently in reserve. Always 0 for the Knife. */
    public int getReserveAmmo() {
        return reserveAmmo;
    }

    /** Current Overclock level (0..3). */
    public int getOverclockLevel() {
        return overclockLevel;
    }

    /** Sets Overclock level (clamped to 0..3) and refills ammo when upgraded. */
    public void setOverclockLevel(final int level) {
        this.overclockLevel = Math.max(0, Math.min(MAX_OVERCLOCK_LEVEL, level));
        if (!type.isInfiniteAmmo()) {
            this.ammoInMagazine = getMaxMagazineSize();
            this.reserveAmmo = getMaxReserveAmmo();
            this.reloading = false;
            this.reloadCompleteAtMillis = 0L;
        }
    }

    /** Updates Overclock level from held item PDC without resetting cooldown or refilling ammo. */
    public void syncOverclockLevelWithoutRefill(final int level) {
        this.overclockLevel = Math.max(0, Math.min(MAX_OVERCLOCK_LEVEL, level));
        if (!type.isInfiniteAmmo()) {
            this.ammoInMagazine = Math.min(this.ammoInMagazine, getMaxMagazineSize());
            this.reserveAmmo = Math.min(this.reserveAmmo, getMaxReserveAmmo());
        }
    }

    /** Gold cost to upgrade from {@code currentLevel} to {@code currentLevel + 1}. */
    public static long overclockCostForNextLevel(final int currentLevel) {
        if (currentLevel < 0 || currentLevel >= OVERCLOCK_COSTS.length) {
            return 0L;
        }
        return OVERCLOCK_COSTS[currentLevel];
    }

    /** Outgoing weapon damage multiplier from Overclock (1.0 / 1.15 / 1.30 / 1.45). */
    public double getOverclockDamageMultiplier() {
        return 1.0 + 0.15 * overclockLevel;
    }

    /** Effective magazine capacity including Overclock (+20% per tier, Rainbow Rifle III: 60/80/99). */
    public int getMaxMagazineSize() {
        if (type.isInfiniteAmmo()) {
            return 0;
        }
        if (overclockLevel <= 0) {
            return type.getMagazineSize();
        }
        if (type == WeaponType.RAINBOW_RIFLE_III) {
            return switch (overclockLevel) {
                case 1 -> 60;
                case 2 -> 80;
                default -> 99;
            };
        }
        final int scaled = (int) Math.round(type.getMagazineSize() * (1.0 + 0.20 * overclockLevel));
        return Math.min(99, Math.max(type.getMagazineSize() + overclockLevel, scaled));
    }

    /** Effective maximum reserve ammo including Overclock (+20% per tier, Rainbow Rifle III: 480/640/792). */
    public int getMaxReserveAmmo() {
        if (type.isInfiniteAmmo()) {
            return 0;
        }
        if (type == WeaponType.RAINBOW_RIFLE_III && overclockLevel > 0) {
            return getMaxMagazineSize() * 8;
        }
        return (int) Math.round(type.getReserveAmmo() * (1.0 + 0.20 * overclockLevel));
    }

    /**
     * Absolute timestamp at which the next shot becomes legal, or
     * {@link Long#MIN_VALUE} if this weapon has not fired yet. Firing,
     * reloading and {@link #refill()} never move it earlier; only a
     * successful shot advances it to {@code now + fireIntervalMillis}.
     */
    public long getNextFireAtMillis() {
        return nextFireAtMillis;
    }

    /** Clears only the shot-rate cooldown (used when /zgui no-cooldown turns on). */
    public void clearFireCooldown() {
        nextFireAtMillis = NOT_FIRED_YET;
    }

    /** Restores exact saved magazine and reserve counts (used by /zb continue). */
    public void restoreAmmo(final int magazine, final int reserve) {
        if (type.isInfiniteAmmo()) {
            this.ammoInMagazine = 0;
            this.reserveAmmo = 0;
        } else {
            this.ammoInMagazine = Math.max(0, Math.min(getMaxMagazineSize(), magazine));
            this.reserveAmmo = Math.max(0, Math.min(getMaxReserveAmmo(), reserve));
        }
        this.reloading = false;
        this.reloadCompleteAtMillis = 0L;
        this.nextFireAtMillis = NOT_FIRED_YET;
    }

    /**
     * Attempts to fire at caller time {@code now}.
     *
     * <p>A due reload is settled first. Refusal priority: active reload ->
     * cooldown -> empty magazine. On {@link FireResult#FIRED} a finite weapon
     * loses exactly one round and {@code nextFireAt} becomes
     * {@code now + fireIntervalMillis}; the Knife consumes nothing.</p>
     *
     * @param now caller-provided monotonic milliseconds
     * @return {@link FireResult#FIRED} or the reason the shot was refused
     */
    public FireResult tryFire(final long now) {
        return tryFire(now, type.getFireIntervalMillis());
    }

    /**
     * Attempts to fire with an explicit effective fire interval (milliseconds).
     * This is the variant used by the runtime so perks such as Quick Fire can
     * shorten the interval without changing the weapon's base data. The
     * interval is clamped at 0; all other semantics are identical to
     * {@link #tryFire(long)}.
     *
     * @param now                   caller-provided monotonic milliseconds
     * @param fireIntervalMillis    effective delay before the next shot, >= 0
     *                              (negative values are treated as 0)
     * @return {@link FireResult#FIRED} or the reason the shot was refused
     */
    public FireResult tryFire(final long now, final long fireIntervalMillis) {
        return tryFire(now, fireIntervalMillis, true);
    }

    /**
     * /zgui no-cooldown / infinite-ammo variant. When {@code consumesAmmo} is
     * false, an empty magazine is accepted and no round is removed, so the
     * debug toggle can keep firing without a reload. All other refusal rules
     * and the next-fire timestamp are unchanged.
     */
    public FireResult tryFire(final long now, final long fireIntervalMillis,
                              final boolean consumesAmmo) {
        if (!type.isInfiniteAmmo()) {
            settleIfDue(now);
        }
        if (reloading) {
            return FireResult.RELOADING;
        }
        if (now < nextFireAtMillis) {
            return FireResult.COOLDOWN;
        }
        if (!type.isInfiniteAmmo() && consumesAmmo && ammoInMagazine <= 0) {
            return FireResult.EMPTY;
        }
        if (!type.isInfiniteAmmo() && consumesAmmo) {
            ammoInMagazine--;
        }
        nextFireAtMillis = now + Math.max(0L, fireIntervalMillis);
        return FireResult.FIRED;
    }

    /**
     * Consumes additional rounds for a multi-round trigger pull (for example
     * the second round of Ultimate Pistol's "一次两发" or rounds 2-4 of an
     * upgraded Rainbow Rifle burst). Never takes more than the magazine holds
     * and never makes ammo negative; infinite-ammo weapons consume nothing.
     *
     * @param requestedRounds number of extra rounds desired (negative treated as 0)
     * @return how many extra rounds were actually consumed (0..requestedRounds)
     */
    public int consumeAmmo(final int requestedRounds) {
        return consumeAmmo(requestedRounds, true);
    }

    /**
     * /zgui infinite-ammo variant: when {@code consumesAmmo} is false, report
     * the requested rounds as available without changing the magazine. A
     * multi-round burst uses its normal follow-up path while the magazine
     * display stays full.
     */
    public int consumeAmmo(final int requestedRounds, final boolean consumesAmmo) {
        if (type.isInfiniteAmmo() || requestedRounds <= 0) {
            return 0;
        }
        if (!consumesAmmo) {
            return requestedRounds;
        }
        final int consumed = Math.min(requestedRounds, Math.max(ammoInMagazine, 0));
        ammoInMagazine -= consumed;
        return consumed;
    }

    /**
     * Pure query: whether {@link #beginReload(long)} would succeed at the same
     * {@code now}. True only for a finite weapon that is not in an active
     * reload, whose magazine is not full and whose reserve is positive. A due
     * (not yet ticked) reload is evaluated as if already settled.
     */
    public boolean canReload(final long now) {
        if (type.isInfiniteAmmo()) {
            return false;
        }
        if (reloading) {
            if (now < reloadCompleteAtMillis) {
                return false;
            }
            // The reload is due: evaluate the state as it will be after settlement.
            final int moved = Math.min(magazineSpace(), Math.max(reserveAmmo, 0));
            return ammoInMagazine + moved < getMaxMagazineSize() && reserveAmmo - moved > 0;
        }
        return ammoInMagazine < getMaxMagazineSize() && reserveAmmo > 0;
    }

    /**
     * Starts a reload at caller time {@code now} if allowed (see
     * {@link #canReload(long)}). The reload completes at
     * {@code now + type.getReloadMillis()}. A due reload is settled before
     * starting a new one.
     *
     * <p>Repeated calls during an active reload return {@code false} and do
     * not reset the completion time, ammo or the shot cooldown. A failed call
     * changes nothing.</p>
     *
     * @return {@code true} if a reload was started
     */
    public boolean beginReload(final long now) {
        if (type.isInfiniteAmmo()) {
            return false;
        }
        if (reloading && now < reloadCompleteAtMillis) {
            return false;
        }
        settleIfDue(now);
        if (!canReload(now)) {
            return false;
        }
        reloading = true;
        reloadCompleteAtMillis = now + type.getReloadMillis();
        return true;
    }

    /**
     * Settles an active reload if {@code now >= reloadCompleteAt}. Moves
     * {@code min(missing magazine rounds, reserve)} rounds from the reserve
     * into the magazine, ends the reload and leaves the shot cooldown
     * untouched.
     *
     * @return {@code true} only if this call performed the settlement; false
     *         when not reloading or before the completion time (never settles
     *         early)
     */
    public boolean tick(final long now) {
        return settleIfDue(now);
    }

    /**
     * Alias of {@link #tick(long)}: settles a reload only when it is due.
     *
     * @return {@code true} only if this call performed the settlement
     */
    public boolean finishReload(final long now) {
        return tick(now);
    }

    /**
     * Pure query: whether a reload is still in progress at {@code now}. False
     * once {@code now >= reloadCompleteAt}, even if {@link #tick(long)} has
     * not run yet. Always false for infinite/melee weapons.
     */
    public boolean isReloading(final long now) {
        return reloading && now < reloadCompleteAtMillis;
    }

    /**
     * Pure query: milliseconds left until the active reload completes, or 0
     * when not reloading or the completion time has been reached.
     */
    public long getReloadRemainingMillis(final long now) {
        if (!reloading || now >= reloadCompleteAtMillis) {
            return 0L;
        }
        return reloadCompleteAtMillis - now;
    }

    /**
     * Refills the weapon to its initial state: full magazine and full reserve;
     * any active reload is cancelled. Intended for the M4 Max Ammo power-up.
     * The shot cooldown ({@link #getNextFireAtMillis()}) is not reset. Has no
     * effect on unlimited-ammo (Knife) weapons.
     */
    public void refill() {
        if (type.isInfiniteAmmo()) {
            return;
        }
        ammoInMagazine = getMaxMagazineSize();
        reserveAmmo = getMaxReserveAmmo();
        reloading = false;
        reloadCompleteAtMillis = 0L;
    }

    /**
     * Replaces the ammo state with an explicit loadout (used by the separate
     * preparation-phase Pistol: 10 in the magazine, 999 in reserve). Clamps the
     * magazine to the weapon's capacity, cancels reloads and clears the shot
     * cooldown so the pre-game gun starts ready to fire.
     */
    public void setAmmoForLoadout(final int magazine, final int reserve) {
        if (type.isInfiniteAmmo()) {
            return;
        }
        this.ammoInMagazine = Math.max(0, Math.min(type.getMagazineSize(), magazine));
        this.reserveAmmo = Math.max(0, reserve);
        this.reloading = false;
        this.reloadCompleteAtMillis = 0L;
        this.nextFireAtMillis = NOT_FIRED_YET;
    }

    /**
     * Restores the weapon's published defaults (ammo, no reload, no shot
     * cooldown). Used when leaving the preparation phase for round 1 so the
     * temporary pre-game Pistol ammo never leaks into the real game.
     */
    public void resetToTypeDefaults() {
        this.ammoInMagazine = type.isInfiniteAmmo() ? 0 : type.getMagazineSize();
        this.reserveAmmo = type.isInfiniteAmmo() ? 0 : type.getReserveAmmo();
        this.reloading = false;
        this.reloadCompleteAtMillis = 0L;
        this.nextFireAtMillis = NOT_FIRED_YET;
    }

    /**
     * Settles the reload when due. Returns true only when this call ended an
     * active reload by moving rounds; a second call at the same time returns
     * false.
     */
    private boolean settleIfDue(final long now) {
        if (!reloading || now < reloadCompleteAtMillis) {
            return false;
        }
        final int moved = Math.min(magazineSpace(), Math.max(reserveAmmo, 0));
        ammoInMagazine += moved;
        reserveAmmo -= moved;
        reloading = false;
        reloadCompleteAtMillis = 0L;
        return true;
    }

    private int magazineSpace() {
        return Math.max(getMaxMagazineSize() - ammoInMagazine, 0);
    }
}
