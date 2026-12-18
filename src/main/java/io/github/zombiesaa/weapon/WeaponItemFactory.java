package io.github.zombiesaa.weapon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * Creates the tagged weapon item stacks used by the runtime. The three base
 * guns deliberately use the same vanilla items as the original AA weapons:
 * Pistol = wooden hoe, Rifle = stone hoe, Shotgun = iron hoe. No resource
 * pack or custom model is required.
 */
public final class WeaponItemFactory {
    private final NamespacedKey weaponKey;

    public WeaponItemFactory(final Plugin plugin) {
        this.weaponKey = new NamespacedKey(plugin, "weapon");
    }

    public NamespacedKey weaponKey() {
        return weaponKey;
    }

    public ItemStack create(final WeaponType type) {
        final Material material = switch (type) {
            case KNIFE -> Material.IRON_SWORD;
            case PISTOL -> Material.WOODEN_HOE;
            case RIFLE -> Material.STONE_HOE;
            case SHOTGUN -> Material.IRON_HOE;
        };
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.displayName(Component.text(type.getDisplayName(), NamedTextColor.GOLD));
        meta.lore(List.of(Component.text("Alien Arcadium", NamedTextColor.GRAY)));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, type.getId());
        item.setItemMeta(meta);
        return item;
    }

    /** Returns the tagged weapon type of an item, or {@code null} for non-weapons. */
    public WeaponType weaponOf(final ItemStack item) {
        if (item == null || item.getType().isAir() || item.getItemMeta() == null) {
            return null;
        }
        final ItemMeta meta = item.getItemMeta();
        final String id = meta.getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
        return WeaponType.byId(id);
    }
}
