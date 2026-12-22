package io.github.zombiesaa.hud;

import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.game.ItemLore;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.i18n.TextNames;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

/**
 * Original AA hotbar placeholder items (MC 26.2 client capture,
 * {@code docs/游戏UI客户端抓取_2026-12-19.md} §1):
 * <ul>
 *   <li>first empty gun slot: {@code light_gray_dye} named {@code Gun #2},
 *       lore {@code "Purchase guns at Shops or at the Lucky Chest!"};</li>
 *   <li>perk display slots: {@code gray_dye} named {@code Perk #1..#3}, lore
 *       {@code "Buy Perks at the Vending Machine"} (Sell Machine capture,
 *       slots 69-71).</li>
 * </ul>
 * 2026-12-19 feedback ("玩家物品栏布局 至今未还原原版"): these placeholders are
 * now rendered in the empty gun/perk slots. A bought gun replaces the gun
 * placeholder, and a bought perk replaces its placeholder with the perk icon.
 */
public final class HotbarPlaceholders {
    /** Original gun-slot placeholder lore. */
    public static final String GUN_LORE = "Purchase guns at Shops or at the Lucky Chest!";
    /** Original perk-slot placeholder lore (original Sell Machine capture, slots 69-71). */
    public static final List<String> PERK_LORE = List.of("Buy Perks at the Vending Machine");
    /** Original skill-slot placeholder lore (AA: skills come from the Lucky Chest). */
    public static final List<String> SKILL_LORE = List.of(
            "Find Skills in the Lucky Chest!");

    private HotbarPlaceholders() {
    }

    /** Placeholder shown in the first empty gun slot; {@code gunNumber} is the 1-based gun number. */
    public static ItemStack gunSlot(final int gunNumber) {
        return gunSlot(gunNumber, TextLang.EN);
    }

    /** task-49: localised gun-slot placeholder for the receiving player's language. */
    public static ItemStack gunSlot(final int gunNumber, final String lang) {
        final int n = Math.max(2, gunNumber);
        if (TextLang.isChinese(lang)) {
            return named(Material.LIGHT_GRAY_DYE, "枪械 #" + n,
                    List.of("在商店或幸运箱中购买枪械！"), NamedTextColor.GRAY);
        }
        return named(Material.LIGHT_GRAY_DYE, "Gun #" + Math.max(2, gunNumber),
                List.of(GUN_LORE), NamedTextColor.GRAY);
    }

    /** Placeholder shown in perk display slot {@code perkNumber} (1-based). */
    public static ItemStack perkSlot(final int perkNumber) {
        return perkSlot(perkNumber, TextLang.EN);
    }

    /** task-49: localised perk-slot placeholder. */
    public static ItemStack perkSlot(final int perkNumber, final String lang) {
        if (TextLang.isChinese(lang)) {
            return named(Material.GRAY_DYE, "增益 #" + perkNumber,
                    List.of("在增益自动售货机购买增益"), NamedTextColor.GRAY);
        }
        return named(Material.GRAY_DYE, "Perk #" + perkNumber, PERK_LORE, NamedTextColor.GRAY);
    }

    /** Placeholder shown in the skill slot; the original uses the same gray dye as the perk slots. */
    public static ItemStack skillSlot() {
        return skillSlot(TextLang.EN);
    }

    /** task-49: localised skill-slot placeholder. */
    public static ItemStack skillSlot(final String lang) {
        if (TextLang.isChinese(lang)) {
            return named(Material.GRAY_DYE, "技能", List.of("在幸运箱中寻找技能！"), NamedTextColor.GRAY);
        }
        return named(Material.GRAY_DYE, "Skill", SKILL_LORE, NamedTextColor.GRAY);
    }

    /** Actual perk icon shown once the perk is owned. */
    public static ItemStack perkIcon(final PerkType perk) {
        return perkIcon(perk, TextLang.EN);
    }

    /** task-49: localised owned-perk display icon. */
    public static ItemStack perkIcon(final PerkType perk, final String lang) {
        if (perk == null) {
            return perkSlot(1, lang);
        }
        if (TextLang.isChinese(lang)) {
            return named(iconMaterial(perk), TextNames.perk(perk, lang), List.of("已激活增益"),
                    NamedTextColor.GREEN);
        }
        return named(iconMaterial(perk), perk.getDisplayName(), List.of("Active Perk"),
                NamedTextColor.GREEN);
    }

    private static Material iconMaterial(final PerkType perk) {
        return switch (perk) {
            case SPEED -> Material.SUGAR;
            // 2026-12-22 user: original perk-item mapping.
            case FROZEN_BULLETS -> Material.GHAST_TEAR;
            case QUICK_FIRE -> Material.REDSTONE;
            case QUICK_REVIVE -> Material.COOKIE;
            case EXTRA_HEALTH -> Material.GOLD_NUGGET;
        };
    }

    private static ItemStack named(final Material material, final String name,
                                   final List<String> lore, final NamedTextColor color) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, color));
            meta.lore(ItemLore.plain(lore.stream()
                    .<Component>map(line -> Component.text(line, NamedTextColor.GRAY)).toList()));
            item.setItemMeta(meta);
        }
        return item;
    }
}
