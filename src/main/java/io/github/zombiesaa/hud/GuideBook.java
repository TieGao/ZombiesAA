package io.github.zombiesaa.hud;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.util.List;

/**
 * The two-page "僵尸末日" guide captured from the original waiting hall
 * ({@code E:\下载\book.txt}). The text, colours, blank spacing, hover tooltips
 * and page links mirror the captured written-book component; only the two
 * clickable page-navigation links are live in the book UI.
 */
public final class GuideBook {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private GuideBook() {
    }

    public static ItemStack create() {
        final ItemStack item = new ItemStack(Material.WRITTEN_BOOK);
        if (item.getItemMeta() instanceof BookMeta book) {
            book.title(legacy("§c§l僵尸末日"));
            book.author(Component.text("Hypixel"));
            // addPages(Component...) exists on every supported API; the
            // pages(List<Component>) setter only arrived in Paper 26.2
            // (26.1.2 still has just the legacy String / addPages methods).
            book.addPages(pages().toArray(new Component[0]));
            book.setEnchantmentGlintOverride(true);
            book.setMaxStackSize(16);
            item.setItemMeta(book);
        }
        return item;
    }

    /** The exact two-page captured text, including legacy colours and links. */
    public static List<Component> pages() {
        return List.of(pageOne(), pageTwo());
    }

    private static Component pageOne() {
        return Component.empty()
                .append(legacy("§4§n§lHypixel僵尸末日"))
                .append(legacy("\n \n"))
                .append(legacy("射击僵尸获取§6金钱§0。使用金钱打开§2大门§0来探索整张地图，获取武器升级和§9增益效果§0！"))
                .append(legacy("\n \n \n"))
                .append(link("§4§l隐藏", ClickEvent.runCommand("/hidetutorials"),
                        "点击防止这本书自动出现。"))
                .append(legacy("\n"))
                .append(link("§2§l控制", ClickEvent.changePage(2), "点击查看控制列表。"))
                .append(legacy("\n \n \n \n \n \n \n \n"));
    }

    private static Component pageTwo() {
        return Component.empty()
                .append(legacy("§n§l控制"))
                .append(legacy("\n \n"))
                .append(legacy("§6右键点击§0以射击。"))
                .append(legacy("\n§6左键点击§0以装填。"))
                .append(legacy("\n§6按住SHIFT§0来修复窗户和救援队友。"))
                .append(legacy("\n§6右键点击§0使用机器和武器商店。"))
                .append(legacy("\n \n"))
                .append(link("§4§l隐藏", ClickEvent.runCommand("/hidetutorials"),
                        "点击防止这本书自动出现。"))
                .append(legacy("\n"))
                .append(link("§2§l返回", ClickEvent.changePage(1), "点击返回。"))
                .append(legacy("\n \n \n \n \n \n \n"));
    }

    private static Component legacy(final String text) {
        return LEGACY.deserialize(text);
    }

    private static Component link(final String legacyLabel, final ClickEvent<?> click,
                                  final String hoverText) {
        return legacy(legacyLabel)
                .decorate(TextDecoration.UNDERLINED)
                .clickEvent(click)
                .hoverEvent(HoverEvent.showText(Component.text(hoverText, NamedTextColor.YELLOW)
                        .decoration(TextDecoration.ITALIC, false)));
    }
}
