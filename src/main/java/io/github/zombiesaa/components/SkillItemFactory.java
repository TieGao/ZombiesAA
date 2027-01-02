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
    /** Separate marker for the temporary Ruinous Blade melee item granted by Magic Armor. */
    private final NamespacedKey magicArmorBladeKey;

    public SkillItemFactory(final Plugin plugin) {
        this.skillKey = new NamespacedKey(plugin, "skill");
        this.magicArmorBladeKey = new NamespacedKey(plugin, "magic_armor_blade");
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
                        ? "右键：12 秒不灭魔躯（下界合金甲 + 保护 IV）"
                        : "Right-click: 12s Undying Demonic Form (Netherite armor + Protection IV)",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "受伤 -30%、造成伤害 +30%；免疫击退与减速"
                        : "Take 30% less and deal 30% more damage; knockback/slow immune",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "期间近战武器替换为破灭刃击：无需叠被动，1.5 秒冷却"
                        : "Melee becomes Ruinous Blade: no stacks needed, 1.5s cooldown",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "持续时间结束后还原原近战武器"
                        : "Original melee weapon is restored when the form ends",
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
                        ? "右键：跃至空中（视角锁定、头朝下 15°、可空中移动），向指针所选 150° 扇形（半径 20 格）连射 12 箭"
                        : "Right-click: leap (locked view, pitch 15° down, air movement) and fire 12 arrows across the aimed 150° / 20-block sector",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "直线箭矢自动索敌单格内敌人最多的格；每箭范围 3 格、15 伤害（无衰减）"
                        : "Straight arrows auto-lock the densest block cell; 3-block AOE, 15 damage per arrow (no falloff)",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "范围内无敌人时随机分散落点；落地烟花；期间移速 +20%"
                        : "Random spread points when no enemy is in range; firework bursts; +20% speed",
                        NamedTextColor.GRAY));
            }
            case MYRIAD_BEAM -> {
                lore.add(Component.text(zh
                        ? "右键：前方 150° 扇形、半径 6 格大范围 AOE"
                        : "Right-click: 150° sector AOE with a 6-block radius",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "命中敌人以天蓝激光连线贯穿；移除自身减速惩罚"
                        : "Enemies are chained with sky-blue laser links; no self-slow penalty",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "伤害 160（英雄级 200）"
                        : "160 damage (200 against hero-class enemies)",
                        NamedTextColor.GRAY));
            }
            case TWIN_HUNT -> {
                lore.add(Component.text(zh
                        ? "右键：朝准星突进 8 格（约 0.15 秒，路径宽 2 格）"
                        : "Right-click: dash 8 blocks along your aim (~0.15s, 2-block-wide path)",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "路径 50 伤害；终点 2.5 格 90 伤害 + 击退 1.0"
                        : "Path 50 damage; endpoint 2.5-block AOE 90 damage + 1.0 knockback",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "突进起 0.2 秒内免伤、免击退"
                        : "0.2s damage and knockback immunity from the dash start",
                        NamedTextColor.GRAY));
            }
            case LINGERING_ECHO -> {
                lore.add(Component.text(zh
                        ? "右键：3 秒 +25% 移速，沿准星每 0.25 秒发 1 道音浪，共 8 道"
                        : "Right-click: 3s +25% speed and 8 sound waves along your aim every 0.25s",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "每道 10 格长、2.5 格宽：伤敌 8，撞墙反弹 1 次（×0.75）"
                        : "Each 10 blocks long, 2.5 wide: 8 damage, one wall bounce (×0.75)",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "命中敌人回自身 1.5 HP；穿过 6 格内队友回 2 HP"
                        : "Hitting an enemy heals you 1.5 HP; a wave crossing a nearby ally heals them 2 HP",
                        NamedTextColor.GRAY));
            }
            case PRIMORDIAL_SWORD_SURGE -> {
                lore.add(Component.text(zh
                        ? "右键：蓄力 2 秒（不可移动、无敌、免击退）"
                        : "Right-click: 2s wind-up (rooted, invulnerable, knockback-immune)",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "向准星 100° 扇形（长 10 格）挥砍：200 伤害 + 击退 1.5；Boss ×1.5"
                        : "Slash a 100° / 10-block sector: 200 damage + 1.5 knockback; Boss ×1.5",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "挥砍后 3 秒内自身受到的伤害 -20%"
                        : "Take 20% less damage for 3s after the slash",
                        NamedTextColor.GRAY));
            }
            case RUINOUS_BLADE -> {
                lore.add(Component.text(zh
                        ? "右键：需攒满 3 层「极刃涌动」（击杀 +1，Boss +2；命中每 6 次 +1）"
                        : "Right-click: requires 3 Ruinous Edge stacks (kill +1, Boss +2, every 6 hits +1)",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "锁定 12 格内最近敌人并突进 10 格：路径 70 伤害 + 终点 3 格 120 伤害"
                        : "Locks the nearest enemy within 12 blocks and dashes 10 blocks: path 70 + 3-block endpoint 120",
                        NamedTextColor.GRAY));
                lore.add(Component.text(zh
                        ? "全程 0.4 秒免伤免控；终点击退 1.0；Boss ×1.5"
                        : "0.4s of the dash is invulnerable and knockback-immune; endpoint knockback 1.0; Boss ×1.5",
                        NamedTextColor.GRAY));
            }
        }
        lore.add(Component.text(zh
                ? (type == SkillType.MAGIC_ARMOR
                        ? "冷却：100 → 40 秒（按护甲档；保护 IV 档 30 秒）"
                        : type == SkillType.RUINOUS_BLADE
                        ? "无冷却；需 3 层极刃涌动"
                        : "冷却 " + (type.getCooldownMillis() / 1000L) + " 秒")
                : (type == SkillType.MAGIC_ARMOR
                        ? "Cooldown: 100s → 40s by armor tier (Protection IV tier 30s)"
                        : type == SkillType.RUINOUS_BLADE
                        ? "No cooldown; requires 3 Ruinous Edge stacks"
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
            case TWIN_HUNT -> Material.SHEARS;
            case LINGERING_ECHO -> Material.GOAT_HORN;
            case PRIMORDIAL_SWORD_SURGE -> Material.GOLDEN_SWORD;
            case RUINOUS_BLADE -> Material.NETHERITE_SWORD;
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

    /**
     * Temporary melee item shown in slot 1 while Magic Armor is active. It is
     * deliberately tagged separately from skill items so right-clicking it in
     * the melee slot dispatches the stack-free Ruinous Blade instead of trying
     * to cast the skill slot's own skill.
     */
    public ItemStack createMagicArmorBlade(final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.displayName(Component.text(zh ? "破灭刃击" : "Ruinous Blade", NamedTextColor.DARK_RED)
                .decoration(TextDecoration.BOLD, true)
                .decoration(TextDecoration.ITALIC, false));
        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text(zh ? "魔铠形态专属近战武器" : "Magic Armor form melee weapon",
                NamedTextColor.GRAY));
        lore.add(Component.text(zh
                        ? "右键：破灭刃击（无需极刃涌动，1.5 秒冷却）"
                        : "Right-click: Ruinous Blade (no Ruinous Edge stacks, 1.5s cooldown)",
                NamedTextColor.GRAY));
        lore.add(Component.text(zh
                        ? "锁定 12 格内最近敌人并突进 10 格：路径 70 + 终点 3 格 120 伤害"
                        : "Locks the nearest enemy within 12 blocks and dashes 10 blocks: path 70 + 3-block endpoint 120",
                NamedTextColor.GRAY));
        lore.add(Component.text(zh
                        ? "全程 0.4 秒免伤免控；Boss ×1.5；魔铠结束后还原近战武器"
                        : "0.4s invulnerable and knockback-immune; Boss ×1.5; original melee restored when Magic Armor ends",
                NamedTextColor.GRAY));
        lore.add(Component.text(zh ? "左键：普通近战攻击" : "Left-click: normal melee attack",
                NamedTextColor.YELLOW));
        meta.lore(ItemLore.plain(lore));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(magicArmorBladeKey, PersistentDataType.STRING, "1");
        item.setItemMeta(meta);
        return item;
    }

    /** True for the temporary Ruinous Blade melee item created by Magic Armor. */
    public boolean isMagicArmorBlade(final ItemStack item) {
        if (item == null || item.getType().isAir() || item.getItemMeta() == null) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer()
                .has(magicArmorBladeKey, PersistentDataType.STRING);
    }
}
