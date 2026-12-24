package io.github.zombiesaa.components;
import io.github.zombiesaa.core.content.SkillType;

import io.github.zombiesaa.platform.ItemLore;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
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
 *
 * <p>The hotbar stack count is reserved for the skill cooldown display: a
 * freshly created item starts at {@code amount=1}, and {@code HudManager}
 * raises it to the remaining whole seconds while the skill cools down.</p>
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
        return create(type, TextLang.EN);
    }

    /**
     * task-49: per-player localised skill item (display name + lore follow
     * {@code lang}); material, PDC tag, stack count / unbreakable contract are
     * identical to {@link #create(SkillType)}.
     */
    public ItemStack create(final SkillType type, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final Material material = type == SkillType.HEAL ? Material.GOLDEN_APPLE : Material.BLAZE_ROD;
        final ItemStack item = new ItemStack(material); // fresh stack: amount starts at 1
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        final String skillName = TextNames.skill(type, lang);
        // 2026-12-22 user: both skill item display names are cyan (aqua).
        meta.displayName(Component.text(zh ? skillName + "技能" : skillName + " Skill",
                NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        meta.lore(ItemLore.plain(List.of(
                Component.text(zh
                        ? (type == SkillType.HEAL
                                ? "右键：治疗 8 颗心（附近队友 4 颗心）"
                                : "右键：电击棒（160 点基础伤害）")
                        : (type == SkillType.HEAL
                                ? "Right-click: heal 8 hearts (nearby 4)"
                                : "Right-click: Lightning Rod (160 base damage)"), NamedTextColor.GRAY),
                Component.text(zh
                        ? "冷却 " + (type.getCooldownMillis() / 1000L) + " 秒"
                        : "Cooldown " + (type.getCooldownMillis() / 1000L) + "s", NamedTextColor.DARK_GRAY))));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(skillKey, PersistentDataType.STRING, type.getId());
        item.setItemMeta(meta);
        return item;
    }

    /**
     * Hotbar stack count for a skill's remaining cooldown: whole seconds
     * rounded <b>up</b>, because the first visible tick of a 30 s cooldown must
     * read 30 (not 29). Clamped to {@code 1..64}; a ready/negative cooldown
     * maps back to 1. Pure arithmetic, no Bukkit calls.
     */
    public static int cooldownStackAmount(final long remainingMillis) {
        if (remainingMillis <= 0L) {
            return 1;
        }
        final long seconds = (remainingMillis + 999L) / 1000L;
        return (int) Math.max(1L, Math.min(64L, seconds));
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
