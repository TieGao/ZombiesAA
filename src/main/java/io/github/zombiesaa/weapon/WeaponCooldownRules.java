package io.github.zombiesaa.weapon;

import java.util.Objects;

/**
 * Pure rules for the vanilla {@code minecraft:use_cooldown} component on guns.
 *
 * <p>2026-12-22 user request: a gun's right-click shot must enter the vanilla
 * item-use cooldown so the client draws the inventory cooldown overlay /
 * countdown. The cooldown group is per weapon form ({@code zombiesaa:weapon/<id>})
 * so switching to another gun never inherits this gun's cooldown; switching
 * back to the same form uses the same vanilla cooldown group.</p>
 *
 * <p>The component is written once when the item is created
 * ({@link WeaponItemFactory#create(WeaponType)}). The runtime also calls
 * {@code Player#setCooldown(ItemStack, ticks)} after a successful shot with the
 * player's <em>effective</em> interval, so Quick Fire shortens the visible
 * countdown as well.</p>
 */
public final class WeaponCooldownRules {
    /** Namespace shared by all weapon cooldown groups. */
    public static final String NAMESPACE = "zombiesaa";

    /** Cooldown group prefix (the full value is {@code weapon/<weapon id>}). */
    public static final String GROUP_PREFIX = "weapon/";

    private WeaponCooldownRules() {
    }

    /**
     * Vanilla {@code use_cooldown.cooldown_group} for one weapon form.
     *
     * @throws NullPointerException if {@code type} is null
     */
    public static String groupId(final WeaponType type) {
        Objects.requireNonNull(type, "type");
        return NAMESPACE + ":" + GROUP_PREFIX + type.getId();
    }

    /**
     * Seconds written to the item's {@code minecraft:use_cooldown} component.
     * Uses the weapon's base interval; the runtime overrides the active
     * countdown with the effective (Quick Fire adjusted) interval per shot.
     */
    public static float seconds(final long fireIntervalMillis) {
        return Math.max(0.05f, fireIntervalMillis / 1000.0f);
    }

    /**
     * Rounds an interval up to whole Minecraft ticks (50 ms), with a minimum of
     * one tick so {@link org.bukkit.entity.HumanEntity#setCooldown(org.bukkit.inventory.ItemStack, int)}
     * never receives 0 for a live firearm.
     */
    public static int ticks(final long fireIntervalMillis) {
        final long millis = Math.max(0L, fireIntervalMillis);
        return (int) Math.max(1L, (millis + 49L) / 50L);
    }
}
