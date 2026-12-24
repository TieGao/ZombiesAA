package io.github.zombiesaa.weapon;

import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

/**
 * Static weapon-bar/ammo-message helpers kept for {@code RuntimeSelfTest} (R4-04):
 * {@code reloadBarDamage}, {@code weaponBarDamage}, {@code emptyMagazineBarDamage}
 * and the out-of-ammo message factory, outputs unchanged. No instance state and
 * not part of the runtime chain: combat logic lives in
 * {@code runtime.weapon.WeaponCombatService}.
 */
public final class WeaponCombat {

    private WeaponCombat() {
    }

    public static int currentItemDamage(final ItemStack item) {
        if (item == null || !(item.getItemMeta() instanceof Damageable damageable)) {
            return 0;
        }
        return damageable.hasDamage() ? damageable.getDamage() : 0;
    }

    /**
     * Durability damage for reload progress in [0,1]. At progress 0 the item
     * has max-1 damage (a tiny bar), at progress 1 damage is 1 (full green
     * bar); the next tick hides the bar by resetting damage to 0. Materials
     * without durability (max <= 1) never get a bar.
     */
    public static int reloadBarDamage(final ItemStack item, final double progress) {
        if (item == null) {
            return 0;
        }
        return WeaponCooldownRules.barDamage(item.getType().getMaxDurability(), progress);
    }

    /**
     * Desired durability damage for one tagged weapon item at {@code now} --
     * the single pure rule behind {@link #syncWeaponItems}. Never mutates
     * {@code state} or {@code item}.
     *
     * <ul>
     *   <li>Reloading (and the weapon actually has a reload time): the reload
     *       fill bar, {@link #reloadBarDamage(ItemStack, double)} from max-1 at
     *       progress 0 down to 1 at progress 1.</li>
     *   <li>Firearm with an empty magazine that is not reloading (reserve 0,
     *       or an idle empty gun that still has reserve): the out-of-ammo bar
     *       {@link #emptyMagazineBarDamage(ItemStack)} = max-1, i.e. the bar
     *       completely empty/red (the "-1 durability" effect). A reload that
     *       has reached its completion time but has not been settled yet is
     *       excluded: see {@link #reloadSettlementPending}.</li>
     *   <li>A firearm with rounds in the magazine and an active shot cooldown:
     *       the shot-cooldown fill bar from {@link WeaponCooldownRules}, 0
     *       (empty) right after the shot and filling to 1 as the next shot
     *       becomes legal.</li>
     *   <li>Everything else (melee Knife/Puncher, ready firearm, materials
     *       without durability): 0, the bar hidden.</li>
     * </ul>
     */
    public static int weaponBarDamage(final WeaponType type, final WeaponState state,
                                      final long now, final ItemStack item) {
        return weaponBarDamage(type, state, now, item,
                type == null ? 0L : type.getFireIntervalMillis());
    }

    /**
     * Variant using the player's effective fire interval (Quick Fire
     * included), so the hotbar cooldown fill matches the real shot cadence.
     */
    public static int weaponBarDamage(final WeaponType type, final WeaponState state,
                                      final long now, final ItemStack item,
                                      final long intervalMillis) {
        if (type == null || state == null || item == null) {
            return 0;
        }
        if (state.isReloading(now)) {
            if (type.getReloadMillis() <= 0L) {
                return 0;
            }
            final long remaining = state.getReloadRemainingMillis(now);
            final double progress = 1.0 - Math.min(1.0,
                    Math.max(0.0, (double) remaining / (double) type.getReloadMillis()));
            return reloadBarDamage(item, progress);
        }
        if (type.isFirearm() && state.getAmmoInMagazine() <= 0
                && !reloadSettlementPending(state, now)) {
            return emptyMagazineBarDamage(item);
        }
        final long nextFireAt = state.getNextFireAtMillis();
        if (type.isFirearm() && state.getAmmoInMagazine() > 0
                && WeaponCooldownRules.isCoolingDown(now, nextFireAt)) {
            return WeaponCooldownRules.barDamage(item.getType().getMaxDurability(),
                    WeaponCooldownRules.progress(now, nextFireAt, intervalMillis));
        }
        return 0;
    }

    /**
     * Durability damage for the out-of-ammo bar: a firearm with an empty
     * magazine shows the bar completely empty -- damage {@code max-1}
     * (remaining durability 1), the same look the reload fill animation starts
     * from at progress 0 ("-1 durability" effect). Materials without a usable
     * durability bar ({@code max <= 1}) return 0 so they are never touched;
     * {@code null} also returns 0. Pure helper: only the item's material is
     * read, no state is modified. The firearm-only rule (melee Knife/Puncher
     * never get a bar) lives in {@link #weaponBarDamage}; this helper is just
     * the item-only max-1 mapping, mirroring
     * {@link #reloadBarDamage(ItemStack, double)} at progress 0.
     */
    public static int emptyMagazineBarDamage(final ItemStack item) {
        if (item == null) {
            return 0;
        }
        return reloadBarDamage(item, 0.0);
    }

    /**
     * True only for the short window in which an empty-magazine firearm's
     * reload has already reached its completion time but
     * {@link WeaponState#tick(long)} has not settled it yet. Settlement runs on
     * the 10-tick HUD task ({@code tickSession}) while
     * {@link #syncWeaponItems} runs every tick, so for a few ticks
     * {@link WeaponState#isReloading(long)} already reports {@code false}
     * while {@link WeaponState#getAmmoInMagazine()} still reads 0. Those ticks
     * must keep the bar hidden (damage 0) instead of flashing the out-of-ammo
     * max-1 bar just before the reloaded rounds arrive.
     *
     * <p>Uses pure queries only: with an empty magazine and positive reserve,
     * {@link WeaponState#canReload(long)} is {@code true} for a truly idle
     * weapon and {@code false} once a due reload is evaluated as settled
     * (settlement fills the magazine and/or spends the remaining reserve).</p>
     */
    private static boolean reloadSettlementPending(final WeaponState state, final long now) {
        return !state.isReloading(now)
                && state.getAmmoInMagazine() <= 0
                && state.getReserveAmmo() > 0
                && !state.canReload(now);
    }

    /**
     * Chat line shown when the player tries to fire with an empty magazine and
     * no reserve ammo (2026-12-20 screenshot ③):
     * {@code This weapon is out of ammo! You can refill ammo at the place that
     * you purchased the weapon, with the Max Ammo Power Up, or at the Refill
     * Ammo wall shop.}
     * Red sentence, with "Max Ammo" and "Power Up" highlighted in bold blue.
     * Sent through chat, never the actionbar, and throttled per player.
     */
    public static Component outOfAmmoMessage() {
        return outOfAmmoMessage(TextLang.EN);
    }

    /** task-49: localised out-of-ammo chat hint with the same colour breakdown as EN. */
    public static Component outOfAmmoMessage(final String lang) {
        final GameFeedbackText.OutOfAmmoParts parts = GameFeedbackText.outOfAmmoParts(lang);
        final Component message = Component.text(parts.prefix(), NamedTextColor.RED)
                .append(Component.text(parts.maxAmmo(), NamedTextColor.BLUE, TextDecoration.BOLD));
        final Component spaced = TextLang.isChinese(lang)
                ? message.append(Component.text(parts.powerUp(), NamedTextColor.BLUE, TextDecoration.BOLD))
                : message.append(Component.text(" "))
                        .append(Component.text(parts.powerUp(), NamedTextColor.BLUE, TextDecoration.BOLD));
        return spaced
                .append(Component.text(parts.middle(), NamedTextColor.RED))
                .append(Component.text(parts.wallShop(), NamedTextColor.RED))
                .append(Component.text(parts.suffix(), NamedTextColor.RED));
    }
}
