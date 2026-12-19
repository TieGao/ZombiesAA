package io.github.zombiesaa.components;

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
 * Tagged hotbar items for the two AA Lucky-Chest skills (slot 5 / inventory
 * index 4). Heal uses a golden apple and Lightning Rod a blaze rod, matching
 * the original vanilla-item icons recorded in the M4 source notes.
 */
public final class SkillItemFactory {
    private final NamespacedKey skillKey;

    public SkillItemFactory(final Plugin plugin) {
        this.skillKey = new NamespacedKey(plugin, "skill");
    }

    public NamespacedKey skillKey() {
        return skillKey;
    }

    public ItemStack create(final SkillType type) {
        final Material material = type == SkillType.HEAL ? Material.GOLDEN_APPLE : Material.BLAZE_ROD;
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.displayName(Component.text(type.getDisplayName() + " Skill", NamedTextColor.AQUA));
        meta.lore(List.of(
                Component.text(type == SkillType.HEAL
                        ? "Right-click: heal 8 hearts (nearby 4)"
                        : "Right-click: Lightning Rod (80 damage)", NamedTextColor.GRAY),
                Component.text("Cooldown " + (type.getCooldownMillis() / 1000L) + "s", NamedTextColor.DARK_GRAY)));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(skillKey, PersistentDataType.STRING, type.getId());
        item.setItemMeta(meta);
        return item;
    }

    /** Returns the tagged skill of an item, or {@code null} for non-skill items. */
    public SkillType skillOf(final ItemStack item) {
        if (item == null || item.getType().isAir() || item.getItemMeta() == null) {
            return null;
        }
        final String id = item.getItemMeta().getPersistentDataContainer()
                .get(skillKey, PersistentDataType.STRING);
        return SkillType.byId(id);
    }
}
