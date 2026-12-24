package io.github.zombiesaa.weapon;
import io.github.zombiesaa.core.session.WeaponState;

/**
 * Pure rules for the server-driven gun cooldown display.
 *
 * <p><b>2026-12-22 rewrite.</b> The previous implementation put the vanilla
 * {@code minecraft:use_cooldown} component on every firearm and called
 * {@code Player#setCooldown(ItemStack, ticks)} after each shot. Minecraft gates
 * <b>both</b> {@code useItem} and {@code useItemOn} on that cooldown
 * ({@code ServerPlayerGameMode#useItem} returns {@code PASS} while
 * {@code ItemCooldowns#isOnCooldown(stack)}), and the plugin fires from
 * {@code PlayerInteractEvent}, which runs before {@code gameMode.useItem}. The
 * first shot's cooldown therefore prevented the server from ever entering the
 * silent {@code CONSUMABLE} "using item" state: {@code Player#isHandRaised()}
 * stayed false and hold-right-click auto fire died. The same gate also killed
 * every right-click machine/door interaction for the cooldown window, because
 * the client suppresses {@code useItemOn} while the held item is cooling. The
 * component and all {@code setCooldown} calls are gone.</p>
 *
 * <p>The cooldown is now shown without touching vanilla item cooldowns:
 * {@code HudManager.updateXpBar} draws the existing XP-bar progress, and
 * {@code WeaponCombat.weaponBarDamage} draws a hotbar durability fill bar.
 * Both read the pure progress function below, so the visual and the actual
 * {@link WeaponState#getNextFireAtMillis()} clock can never disagree.</p>
 */
public final class WeaponCooldownRules {
    private WeaponCooldownRules() {
    }

    /**
     * Elapsed fraction of the shot cooldown in {@code [0,1]}. {@code 0}
     * immediately after a shot, {@code 1} once the gun is ready again (also
     * for a gun that has never fired and for non-positive intervals).
     *
 * @param now               current wall-clock milliseconds
     * @param nextFireAtMillis  weapon's next legal shot time, or
     *                          {@link Long#MIN_VALUE} if it has never fired
     * @param intervalMillis    effective shot interval (after Quick Fire)
     */
    public static double progress(final long now, final long nextFireAtMillis,
                                  final long intervalMillis) {
        if (intervalMillis <= 0L || nextFireAtMillis == Long.MIN_VALUE || now >= nextFireAtMillis) {
            return 1.0;
        }
        final long interval = intervalMillis;
        final long remaining = Math.min(interval, nextFireAtMillis - now);
        return Math.max(0.0, Math.min(1.0,
                (double) (interval - remaining) / (double) interval));
    }

    /** True while the weapon's own shot cooldown is still running. */
    public static boolean isCoolingDown(final long now, final long nextFireAtMillis) {
        return nextFireAtMillis != Long.MIN_VALUE && now < nextFireAtMillis;
    }

    /**
     * Durability damage that renders {@code progress} as the vanilla hotbar
     * fill bar: {@code max-1} (empty) at 0, {@code 1} (full) at 1. Materials
     * without a usable durability bar ({@code max <= 1}) return 0 so nothing
     * is drawn.
     */
    public static int barDamage(final int maxDurability, final double progress) {
        if (maxDurability <= 1) {
            return 0;
        }
        final double clamped = Math.max(0.0, Math.min(1.0, progress));
        final int damage = (int) Math.round((maxDurability - 1) * (1.0 - clamped));
        return Math.max(1, Math.min(maxDurability - 1, damage));
    }
}
