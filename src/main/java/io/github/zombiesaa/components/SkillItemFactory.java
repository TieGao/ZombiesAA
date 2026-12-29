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

import java.util.ArrayList;
import java.util.List;

/**
 * Tagged hotbar items for Lucky-Chest skills (slot 5 / inventory index 4).
 * The original Heal / Lightning Rod icons stay golden apple / blaze rod; the
 * Enhanced+ remake-only skills use blue ice, a netherite chestplate and a
 * stick, and the Yuanliu Z1 Crushing Leap uses a mace as its leap-smash icon.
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
        final Material material = materialFor(type);
        final ItemStack item = new ItemStack(material); // fresh stack: amount starts at 1
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        final String skillName = TextNames.skill(type, lang);
        // 2026-12-22 user: both skill item display names are cyan (aqua).
        meta.displayName(Component.text(zh ? skillName + "技能" : skillName + " Skill",
                NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        final List<Component> lore = new ArrayList<>();
        switch (type) {
            case HEAL -> lore.add(Component.text(zh
                    ? "右键：治疗 8 颗心（附近队友 4 颗心）"
                    : "Right-click: heal 8 hearts (nearby 4)", NamedTextColor.GRAY));
            case LIGHTNING_ROD -> lore.add(Component.text(zh
                    ? "右键：电击棒（80 点基础伤害）"
                    : "Right-click: Lightning Rod (80 base damage)", NamedTextColor.GRAY));
            case ICE_BIND -> {
                lore.add(Component.text(zh
                        ? "右键：全场冰冻 5 秒 → 50% 减速 5 秒"
                        : "Right-click: freeze all zombies 5s, then 50% slow 5s",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "火焰系瞬间受 75% 最大生命伤害"
                        : "Fire-type zombies instantly take 75% max health damage",
                        NamedTextColor.GRAY));
            }
            case MAGIC_ARMOR -> {
                lore.add(Component.text(zh
                        ? "右键：8 秒下界合金甲 + 保护 IV"
                        : "Right-click: 8s Netherite armor + Protection IV",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "近战右键掷出巨剑：100 点无视护甲范围伤害（2 秒 CD）"
                        : "Right-click melee: throw a giant sword for 100 armor-ignoring AOE damage (2s CD)",
                        NamedTextColor.GRAY));
            }
            case METEOR -> {
                lore.add(Component.text(zh
                        ? "右键：前方 5 格半径陨星雨，持续 10 秒"
                        : "Right-click: aimed 5-block Meteor storm for 10s",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "范围内：40 伤害/秒 + 50% 减速"
                        : "Inside: 40 damage/s + 50% slow",
                        NamedTextColor.GRAY));
            }
            case CRUSHING_LEAP -> {
                lore.add(Component.text(zh
                        ? "右键：朝准星方向跃击 6 格，落地范围 4.5 格"
                        : "Right-click: leap 6 blocks and smash a 4.5-block area",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "边缘 60 / 中心 90 伤害；中心上抛，边缘击退"
                        : "60 edge / 90 center damage; center lift and edge knockback",
                        NamedTextColor.GRAY));
            }
            case ARROW_BARRAGE -> {
                lore.add(Component.text(zh
                        ? "右键：锁定 12 格内区域，连下 7 轮箭雨"
                        : "Right-click: lock a 12-block area and rain 7 volleys",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "每轮 15 伤害、范围 4 格；期间移速 +20%"
                        : "15 damage per volley in a 4-block area; +20% speed while active",
                        NamedTextColor.GRAY));
            }
            case MYRIAD_BEAM -> {
                lore.add(Component.text(zh
                        ? "右键：4 秒引导 12 格光束（宽 2.2 格）"
                        : "Right-click: channel a 12-block beam for 4s (2.2 wide)",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "英雄级：吸附 + 能量弹；普通怪：光束 + 激光连线"
                        : "Heroes: pull + energy bolts; normal zombies: beam + laser links",
                        NamedTextColor.GRAY));
            }
        }
        lore.add(Component.text(zh
                ? (type == SkillType.MAGIC_ARMOR
                        ? "冷却：100 → 40 秒（按护甲档；保护 IV 档 30 秒）"
                        : "冷却 " + (type.getCooldownMillis() / 1000L) + " 秒")
                : (type == SkillType.MAGIC_ARMOR
                        ? "Cooldown: 100s → 40s by armor tier (Protection IV tier 30s)"
                        : "Cooldown " + (type.getCooldownMillis() / 1000L) + "s"),
                NamedTextColor.DARK_GRAY));
        meta.lore(ItemLore.plain(lore));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(skillKey, PersistentDataType.STRING, type.getId());
        item.setItemMeta(meta);
        return item;
    }

    /** Visual/skill-slot item material for each skill (also used by lucky-chest displays). */
    public static Material materialFor(final SkillType type) {
        if (type == null) {
            return Material.BLAZE_ROD;
        }
        return switch (type) {
            case HEAL -> Material.GOLDEN_APPLE;
            case LIGHTNING_ROD -> Material.BLAZE_ROD;
            case ICE_BIND -> Material.BLUE_ICE;
            case MAGIC_ARMOR -> Material.NETHERITE_CHESTPLATE;
            case METEOR -> Material.STICK;
            case CRUSHING_LEAP -> Material.MACE;
            case ARROW_BARRAGE -> Material.CROSSBOW;
            case MYRIAD_BEAM -> Material.AMETHYST_SHARD;
        };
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
