package io.github.zombiesaa.weapon;
import io.github.zombiesaa.core.session.WeaponState;

/**
 * Pure timing helper for held-right-click automatic fire.
 *
 * <p>Server tasks run once per tick (50 ms). If an automatic shot always
 * stamped its cooldown from the wall-clock time at which the tick happened to
 * run, a 100 ms or 200 ms weapon could drift to 150/250 ms because the due
 * time fell just after a tick boundary. While the trigger is held we instead
 * fire at the weapon's logical cooldown timestamp ({@code nextFireAt}) when
 * it is less than one interval late; this keeps the long-run cadence equal to
 * the weapon's configured interval. If the gap is one interval or more (for
 * example after a reload, a burst, or a fresh press) we restart from the
 * actual {@code now} so the weapon does not "catch up" with a burst of
 * overdue shots.</p>
 *
 * <p>This is an engine timing rule, not published weapon data. It applies
 * equally to a held trigger and to fast repeated clicks, both of which are
 * limited only by the weapon's normal fire interval.</p>
 */
public final class HeldFireCadence {
    private HeldFireCadence() {
    }

    /**
     * Chooses the timestamp to pass to {@code WeaponState.tryFire} for an
     * automatic held shot.
     *
     * @param now               current wall-clock milliseconds
     * @param nextFireAtMillis  weapon's next legal fire timestamp, or
     *                          {@link Long#MIN_VALUE} if it has never fired
     * @param intervalMillis    the weapon's effective fire interval (with
     *                          perks applied); negative values are treated as 0
     * @return {@code nextFireAtMillis} when it is in the past and less than
     *         one interval overdue, otherwise {@code now}
     */
    public static long logicalFireTime(final long now, final long nextFireAtMillis,
                                       final long intervalMillis) {
        final long interval = Math.max(0L, intervalMillis);
        if (nextFireAtMillis == Long.MIN_VALUE || nextFireAtMillis > now) {
            return now;
        }
        return now - nextFireAtMillis < interval ? nextFireAtMillis : now;
    }
}
