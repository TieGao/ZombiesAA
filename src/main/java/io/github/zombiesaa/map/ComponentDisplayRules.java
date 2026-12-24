package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ComponentType;

/**
 * Pure (JDK-only) rule for the floating drop-item icon that
 * {@code MapRuntime.spawnComponentDisplays()} spawns above each purchasable
 * machine/shop. Kept free of Bukkit types so the complete type → icon table can
 * be asserted by the offline component self-tests.
 *
 * <p>2026-12-20 17:2x feedback (“删终极机器悬浮铁砧”): the Ultimate Machine's
 * floating ANVIL drop is gone. Its name/price hologram (Ultimate — 1,500 G at
 * 20.5, 75.0, 32.5) and its right-click interaction are unchanged; only the
 * drop Item disappears. The Armor Shop (removed 2026-12-19, “把盔甲店的物品
 * 删了”) and the Lucky Chest (its own double chest is the body, removed 14:4x)
 * already had no drop Item, so {@link IconKind#NONE} now covers all three.
 * Every other machine keeps its icon: enchanted book for the perk machines
 * (Perk Machine / Vending Machine), comparator for the Team Machine, lever for
 * the Power Switch, the supplied "Refill Ammo" player head for the Ammo Refill
 * (2026-12-24: replaced the vanilla arrow — the Max Ammo power-up's arrow is a
 * different item and is untouched), and the sold base gun for a Weapon Shop.
 */
public final class ComponentDisplayRules {
    /** Which floating drop item (if any) a component type shows. */
    public enum IconKind {
        /** No floating drop Item at all (Armor Shop, Lucky Chest, Ultimate Machine). */
        NONE,
        /** Enchanted book (Perk Machine, Perk Vending Machine). */
        ENCHANTED_BOOK,
        /** Comparator (Team Machine). */
        COMPARATOR,
        /** Lever (Power Switch). */
        LEVER,
        /** "Refill Ammo" player head (Ammo Refill; replaced the vanilla arrow 2026-12-24). */
        REFILL_AMMO_HEAD,
        /** The sold base gun's material (Weapon Shop); resolved by MapRuntime from weaponId. */
        WEAPON
    }

    private ComponentDisplayRules() {
    }

    /**
     * Floating drop-item kind for a component type. A null type has no drop
     * item. Only {@link IconKind#WEAPON} is dynamic (it depends on the shop's
     * {@code weaponId}); every other kind is a fixed icon or
     * {@link IconKind#NONE}.
     */
    public static IconKind iconKind(final ComponentType type) {
        if (type == null) {
            return IconKind.NONE;
        }
        return switch (type) {
            case ARMOR_SHOP, LUCKY_CHEST, ULTIMATE_MACHINE -> IconKind.NONE;
            case PERK_MACHINE, PERK_VENDING -> IconKind.ENCHANTED_BOOK;
            case TEAM_MACHINE -> IconKind.COMPARATOR;
            case POWER_SWITCH -> IconKind.LEVER;
            case AMMO_REFILL -> IconKind.REFILL_AMMO_HEAD;
            case WEAPON_SHOP -> IconKind.WEAPON;
        };
    }
}
