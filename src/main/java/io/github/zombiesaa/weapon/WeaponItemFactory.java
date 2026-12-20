package io.github.zombiesaa.weapon;

import io.github.zombiesaa.game.ItemLore;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.UseEffects;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.ArrayList;
import java.util.Objects;

/**
 * Creates the tagged weapon item stacks used by the runtime. Every form of a
 * family shares one vanilla stand-in material, so no resource pack or custom
 * model is required. The PDC key stays {@code weapon} and stores
 * {@link WeaponType#getId()} as a string.
 *
 * <h2>Material provenance</h2>
 * <p>The existing four stand-ins are preserved exactly: Knife = iron sword,
 * Pistol = wooden hoe, Rifle = stone hoe, Shotgun = iron hoe.
 * {@code 07_图片资料/原版默认UI/图片清单.md} (key UI evidence #3) records the
 * original default-UI stand-ins: Pistol = wooden hoe, Shotgun = iron hoe,
 * Rifle = stone hoe, Zapper = diamond pickaxe, Puncher = diamond axe. Those
 * two AA forms therefore use {@link Material#DIAMOND_PICKAXE} and
 * {@link Material#DIAMOND_AXE}.</p>
 *
 * <p>Four stand-ins follow the user's original-game memory recorded in
 * {@code 02_数值表/武器资料与机制全解.md} §3.5 (2026-12-18 correction):
 * Flamethrower = golden hoe, Rainbow Rifle = golden shovel, Double Barrel
 * Shotgun = flint and steel. Gold Digger = golden pickaxe, corrected by the
 * user on 2026-12-18 23:41 (it was previously a placeholder golden hoe).
 * They are item visuals only and do not change the weapon's mechanics.</p>
 *
 * <p>Weapon items are intentionally NOT {@code Unbreakable}: their vanilla
 * durability bar is reserved for the reload completion animation (damage is
 * driven by the runtime's reload-bar tick), and their item stack count
 * carries the current magazine ammo. Player item damage from normal melee
 * swings is cancelled by the runtime so only the reload bar writes damage.</p>
 *
 * <p><b>Hold-to-fire input (2026-12-18):</b> each firearm also carries a
 * silent, no-animation {@code consumable} data component with a 24-hour use
 * duration and neutral {@code use_effects} (speed multiplier 1.0, sprint
 * allowed). This does not change combat stats or the visuals; it lets the
 * vanilla client keep the right-mouse "using item" state while the button is
 * held, so the server can distinguish press/release reliably. The runtime
 * fires from {@link org.bukkit.entity.LivingEntity#isHandRaised()} on a
 * 1-tick task at the weapon's normal interval instead of relying on the
 * slower repeat rate of interaction packets. The item is never actually
 * consumed because its use duration far exceeds a game and the server-side
 * consumption is not reached; {@code PlayerItemConsumeEvent} additionally
 * cancels any tagged weapon consumption as a safety net.</p>
 */
public final class WeaponItemFactory {
    private final NamespacedKey weaponKey;

    public WeaponItemFactory(final Plugin plugin) {
        this.weaponKey = new NamespacedKey(plugin, "weapon");
    }

    public NamespacedKey weaponKey() {
        return weaponKey;
    }

    /**
     * Vanilla stand-in material for a weapon form; delegates to the form's
     * family.
     *
     * @throws NullPointerException if {@code type} is null
     */
    public static Material materialFor(final WeaponType type) {
        Objects.requireNonNull(type, "type");
        return materialFor(type.getFamily());
    }

    /**
     * Vanilla stand-in material for a weapon family. All upgrade tiers of a
     * family use the same material; see the class Javadoc for provenance.
     *
     * @throws NullPointerException if {@code family} is null
     */
    public static Material materialFor(final WeaponFamily family) {
        Objects.requireNonNull(family, "family");
        return switch (family) {
            case KNIFE -> Material.IRON_SWORD;
            case PISTOL -> Material.WOODEN_HOE;
            case RIFLE -> Material.STONE_HOE;
            case SHOTGUN -> Material.IRON_HOE;
            case FLAMETHROWER -> Material.GOLDEN_HOE;
            case GOLD_DIGGER -> Material.GOLDEN_PICKAXE;
            case PUNCHER -> Material.DIAMOND_AXE;
            case ZAPPER -> Material.DIAMOND_PICKAXE;
            case RAINBOW_RIFLE -> Material.GOLDEN_SHOVEL;
            case DOUBLE_BARREL_SHOTGUN -> Material.FLINT_AND_STEEL;
        };
    }

    /**
     * Creates a weapon item tagged with its {@link WeaponType#getId()} in the
     * {@code weapon} PDC key. The display name is the form's display name
     * (gold); lore has the "Alien Arcadium" line plus an upgrade-tier line,
     * e.g. {@code "Upgrade tier: III"} or {@code "Upgrade tier: V (MAX)"}.
     */
    public ItemStack create(final WeaponType type) {
        final ItemStack item = new ItemStack(materialFor(type));
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.displayName(Component.text(type.getDisplayName(), NamedTextColor.GOLD));
        meta.lore(lore(type));
        // Magazine ammo is rendered as the item stack count on the hotbar
        // (Flamethrower 50, Rainbow III 42, ...). Vanilla tools normally cap
        // at 1, so allow a 64 stack for our tagged weapon items.
        meta.setMaxStackSize(64);
        // Do NOT set Unbreakable: that hides the durability bar which M3 uses
        // for the reload fill animation. Actual item damage is cancelled in
        // GameManager#handlePlayerItemDamage.
        meta.setUnbreakable(false);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        // 2026-12-19 feedback ("终极进化的武器应当有附魔光效"): every upgraded
        // form produced by the Ultimate Machine glints, base forms stay plain.
        // Use the vanilla glint override instead of adding a real enchantment,
        // so the tooltip gains no fake enchant line and nothing else about the
        // item (durability bar, ammo count, hold-to-fire data) changes.
        if (type.getUpgradeLevel() > 0) {
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
        }
        meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, type.getId());
        item.setItemMeta(meta);
        if (type.isFirearm()) {
            // Silent "using item" state for hold-to-fire. Data is set after
            // setItemMeta so the ItemMeta round-trip cannot drop it.
            item.setData(DataComponentTypes.CONSUMABLE,
                    Consumable.consumable()
                            .consumeSeconds(HOLD_USE_SECONDS)
                            .animation(ItemUseAnimation.NONE)
                            .sound(Key.key("minecraft", "intentionally_empty"))
                            .hasConsumeParticles(false)
                            .build());
            item.setData(DataComponentTypes.USE_EFFECTS,
                    UseEffects.useEffects()
                            .speedMultiplier(1.0f)
                            .canSprint(true)
                            .interactVibrations(false)
                            .build());
        }
        return item;
    }

    /** Long enough that vanilla never reaches consumption during a session. */
    public static final float HOLD_USE_SECONDS = 86_400.0f;

    /** Returns the tagged weapon type of an item, or {@code null} for non-weapons. */
    public WeaponType weaponOf(final ItemStack item) {
        if (item == null || item.getType().isAir() || item.getItemMeta() == null) {
            return null;
        }
        final ItemMeta meta = item.getItemMeta();
        final String id = meta.getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
        return WeaponType.byId(id);
    }

    /**
     * Tooltip lore: the weapon's in-game flavor description (white), a blank
     * line, then the existing "Alien Arcadium" label and upgrade tier.
     * Upgraded forms get a {@code (MAX)} suffix when no further tier exists.
     */
    private static List<Component> lore(final WeaponType type) {
        final String tier = type.isMaxUpgrade()
                ? "Upgrade tier: " + type.getUpgradeTierLabel() + " (MAX)"
                : "Upgrade tier: " + type.getUpgradeTierLabel();
        final NamedTextColor tierColor = type.getUpgradeLevel() == 0
                ? NamedTextColor.GRAY : NamedTextColor.YELLOW;
        final List<Component> lines = new ArrayList<>(14);
        for (final String line : WeaponDescriptions.forType(type)) {
            lines.add(Component.text(line, NamedTextColor.WHITE));
        }
        lines.add(Component.empty());
        for (final String line : WeaponDescriptions.statLines(type)) {
            lines.add(Component.text(line, NamedTextColor.GRAY));
        }
        lines.add(Component.empty());
        for (final String line : WeaponDescriptions.controlLines(type)) {
            lines.add(Component.text(line, NamedTextColor.YELLOW));
        }
        lines.add(Component.empty());
        lines.add(Component.text("Alien Arcadium", NamedTextColor.GRAY));
        lines.add(Component.text(tier, tierColor));
        // 2026-12-20 feedback ("把lore的斜体属性都删了 换成正常的"): vanilla
        // renders lore italic by default, so every tooltip line is marked
        // non-italic explicitly.
        return ItemLore.plain(lines);
    }

}
