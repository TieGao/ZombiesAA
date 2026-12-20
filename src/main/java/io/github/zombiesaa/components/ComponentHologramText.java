package io.github.zombiesaa.components;

import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.weapon.WeaponType;

import java.util.Locale;

/**
 * Pure text for the floating machine/shop holograms above every AA component.
 * No Bukkit types, no clock: the caller supplies the round and the nearest
 * player's armor/perk progression, so the same rules can be unit-tested.
 *
 * <h2>2026-12-20 screenshot fidelity: two-line holograms</h2>
 * The original Hypixel Zombies client shows every machine as two centred
 * lines with a dark translucent background: the machine / shop name on the
 * first line (green for shops, dark purple for Vending / Lucky Chest /
 * Carpenter-type machines) and the price on the second line in gold, with
 * thousands separators ({@code 1,500 Gold}) or the status {@code Unlocked}.
 * {@link #hologram(ComponentDefinition, ArmorTier, int, int, boolean)} is the
 * new, colour-aware rule used by {@code MapRuntime}; {@link #text} is kept
 * unchanged because the existing M4 / runtime self checks assert its legacy
 * single-line wording.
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

    /**
     * One two-line floating label. {@code purpleName} tells the renderer to
     * use {@code NamedTextColor.DARK_PURPLE} for the name line; every other
     * machine uses green. The price line is always gold.
     */
    public record Hologram(String name, String price, boolean purpleName) {
        /** Plain two-line text, mainly for tests/logging. */
        public String plainText() {
            return name + "\n" + price;
        }
    }

    /**
     * Two-line hologram for one configured component, using the nearest
     * player's armor/perk state and whether that player already owns the
     * weapon-shop family ({@code Unlocked}).
     */
    public static Hologram hologram(final ComponentDefinition component, final ArmorTier armorTier,
                                    final int extraHealthTier, final int round,
                                    final boolean ownsWeapon) {
        if (component == null) {
            return new Hologram("", "", false);
        }
        return hologram(component.type(), component.name(), component.perkId(), component.weaponId(),
                component.cost(), armorTier, extraHealthTier, round, ownsWeapon);
    }

    /**
     * Two-line hologram for one component type.
     *
     * <p>Colours follow the 2026-12-20 screenshots: ordinary shops / machines
     * (Armor, Weapon, Ammo, Ultimate) use green names; the Vending machine,
     * Lucky Chest and Carpenter-class machines use dark purple names. The
     * second line is gold with a thousands separator and the literal word
     * {@code Gold}; {@code Unlocked} is the gold status for an owned / maxed
     * purchase. The Vending machine opens a menu instead of selling one item,
     * so it keeps the original {@code Right-click to open!} second line.</p>
     */
    public static Hologram hologram(final ComponentType type, final String fallbackName, final String perkId,
                                    final String weaponId, final long cost, final ArmorTier armorTier,
                                    final int extraHealthTier, final int round, final boolean ownsWeapon) {
        if (type == null) {
            return new Hologram("", "", false);
        }
        return switch (type) {
            case POWER_SWITCH -> new Hologram("Power Switch", "Unlocked", false);
            case ARMOR_SHOP -> {
                final ArmorTier next = ArmorTier.next(armorTier);
                if (next == null) {
                    // 2026-12-20 original dump: the maxed shop shows the last
                    // piece's name (Diamond Chestplate) rather than "MAX".
                    yield new Hologram(armorHologramName(ArmorTier.DIAMOND_CHESTPLATE),
                            "Unlocked", false);
                }
                // Whole-set tiers read Leather Armor / Gold Armor / Iron Armor in
                // the original holograms; diamond pieces keep their piece names.
                yield new Hologram(armorHologramName(next), gold(next.getCost()), false);
            }
            case PERK_MACHINE -> {
                final PerkType perk = PerkType.byId(perkId);
                if (perk == null) {
                    yield new Hologram("Perk Machine", "Unlocked", true);
                }
                final long price = perk.costForNextTier(extraHealthTier);
                yield new Hologram(perk.getDisplayName(),
                        price < 0L ? "Unlocked" : gold(price), true);
            }
            // Original dump: dark-purple "Vending Machine" over a yellow
            // "RIGHT-CLICK TO OPEN!" line (menu, so no single price).
            case PERK_VENDING -> new Hologram("Vending Machine", "Right-click to open!", true);
            case ULTIMATE_MACHINE -> new Hologram("Ultimate Machine",
                    gold(WeaponType.UPGRADE_COST), false);
            // Original dump: dark-purple "Lucky Chest" over "1,000 Gold".
            case LUCKY_CHEST -> new Hologram("Lucky Chest", gold(cost), true);
            case TEAM_MACHINE -> new Hologram("Team Machine", "Unlocked", false);
            case AMMO_REFILL -> new Hologram("Refill Ammo",
                    gold(AmmoRefillRules.costForRound(round)), false);
            case WEAPON_SHOP -> {
                final WeaponType weapon = WeaponType.byId(weaponId);
                final String name = weapon == null ? fallbackName : weapon.getDisplayName();
                final long price = cost > 0L ? cost : WeaponShopRules.DEFAULT_WEAPON_PRICE;
                // 2026-12-20 screenshot 02_11.47.50: a family the nearest player
                // already owns reads "Unlocked" instead of a price.
                yield new Hologram(name, ownsWeapon ? "Unlocked" : gold(price), false);
            }
        };
    }

    /** {@code 1,500 Gold} — gold price with the original thousands separator. */
    public static String gold(final long amount) {
        return String.format(Locale.ROOT, "%,d Gold", Math.max(0L, amount));
    }

    /**
     * Original hologram name for an armor tier: the three whole-set tiers read
     * {@code Leather Armor} / {@code Gold Armor} / {@code Iron Armor}; the four
     * diamond pieces keep their {@code Diamond Boots}-style names. Kept local so
     * this pure text helper does not depend on the separate purchase-chat API.
     */
    static String armorHologramName(final ArmorTier tier) {
        if (tier == null) {
            return "Armor Shop";
        }
        final String name = tier.getDisplayName();
        return name.endsWith(" Set") ? name.substring(0, name.length() - 4) + " Armor" : name;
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
