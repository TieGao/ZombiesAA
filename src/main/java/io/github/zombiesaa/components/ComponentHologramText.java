package io.github.zombiesaa.components;

import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.weapon.WeaponType;

/**
 * Pure text for the floating machine/shop holograms above every AA component.
 * No Bukkit types, no clock: the caller supplies the round and the nearest
 * player's armor/perk progression, so the same rules can be unit-tested.
 *
 * <h2>2026-12-19 feedback</h2>
 * <ul>
 *   <li>The Ammo Refill hologram must show the <b>current round's</b> price
 *       (400/500/600 G) instead of the old "400–600 G by round" wall of
 *       text. It is the generic point's flat price and never depends on who
 *       is nearby.</li>
 *   <li>Weapon-shop holograms show <b>fixed</b> prices: the base-gun purchase
 *       price (500 G) and the flat 400 G ammo refill once the family is owned.
 *       They no longer switch to a round-based "owned" price for the nearest
 *       player — ownership is per player, so one team-mate's purchase must not
 *       re-price the shop for everybody else.</li>
 *   <li>Every machine hologram is one short line ("Name — price"). The old
 *       names plus suffixes were too long to read in-game.</li>
 * </ul>
 */
public final class ComponentHologramText {
    /**
     * Longest hologram this rule may generate. Kept as a regression guard for
     * the 2026-12-19 "no long wall of text" feedback.
     */
    public static final int MAX_LENGTH = 28;

    private ComponentHologramText() {
    }

    /** Hologram for one configured component, using the nearest player's armor/perk state. */
    public static String text(final ComponentDefinition component, final ArmorTier armorTier,
                              final int extraHealthTier, final int round) {
        if (component == null) {
            return "";
        }
        return text(component.type(), component.name(), component.perkId(), component.weaponId(),
                component.cost(), armorTier, extraHealthTier, round);
    }

    /**
     * Hologram for one component type.
     *
     * @param armorTier       nearest player's current armor tier (null = none)
     * @param extraHealthTier nearest player's Extra Health tier
     * @param round           current AA round (drives the generic Ammo Refill price only)
     */
    public static String text(final ComponentType type, final String fallbackName, final String perkId,
                              final String weaponId, final long cost, final ArmorTier armorTier,
                              final int extraHealthTier, final int round) {
        if (type == null) {
            return "";
        }
        return switch (type) {
            case POWER_SWITCH -> "Power Switch";
            case ARMOR_SHOP -> {
                final ArmorTier next = ArmorTier.next(armorTier);
                yield next == null ? "Armor — MAX" : "Armor — " + next.getCost() + " G";
            }
            case PERK_MACHINE -> {
                final PerkType perk = PerkType.byId(perkId);
                if (perk == null) {
                    yield "Perk Machine";
                }
                final long price = perk.costForNextTier(extraHealthTier);
                yield perk.getDisplayName() + (price < 0L ? " — MAX" : " — " + price + " G");
            }
            // The vending machine sells the whole perk list; only its cheapest
            // shelf price is shown, the menu lists the rest.
            case PERK_VENDING -> "Perks — " + PerkType.SPEED.getBaseCost() + " G+";
            case ULTIMATE_MACHINE -> "Ultimate — " + WeaponType.UPGRADE_COST + " G";
            case LUCKY_CHEST -> "Lucky Chest — " + cost + " G";
            // The Team Machine opens its own priced menu.
            case TEAM_MACHINE -> "Team Machine";
            // Generic point: the flat round price (400/500/600 G), never player-specific.
            case AMMO_REFILL -> "Ammo Refill — " + AmmoRefillRules.priceLabel(round);
            case WEAPON_SHOP -> {
                final WeaponType weapon = WeaponType.byId(weaponId);
                final String name = weapon == null ? fallbackName : weapon.getDisplayName();
                // Fixed for everyone: `cost` is the base-gun purchase price
                // (500 G in aa.yml) and WEAPON_SHOP_REFILL_COST is the flat
                // refill price once the clicking player owns the family.
                // Owning the family changes what a click costs, never the text.
                final String base = name + " — " + cost + " G";
                final String withRefill = base + " / ammo "
                        + AmmoRefillRules.WEAPON_SHOP_REFILL_COST + " G";
                if (withRefill.length() <= MAX_LENGTH) {
                    yield withRefill;
                }
                if (base.length() <= MAX_LENGTH) {
                    yield base;
                }
                // Very long gun name: keep both fixed prices, drop the name.
                yield cost + " G / ammo " + AmmoRefillRules.WEAPON_SHOP_REFILL_COST + " G";
            }
        };
    }
}
