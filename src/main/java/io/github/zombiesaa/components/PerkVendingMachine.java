package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameFeedbackText;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.ItemLore;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.i18n.TextNames;
import io.github.zombiesaa.map.ComponentDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Perk Vending Machine (AA Bumper Cars, {@code perk_vending}): one machine
 * sells all five AA vending-machine perks through a 27-slot inventory menu
 * instead of one perk per machine. The five perk slots are Speed (500 G),
 * Frozen Bullets (1000 G), Quick Fire (1000 G), Fast Revive (500 G, id
 * {@code quick_revive}) and Extra Health (next tier of its ten-tier ladder,
 * 500 G up to 100000 G); prices are read from {@link PerkType}.
 *
 * <p>Purchases go through the same pure {@link GameSession#tryBuyPerk} path as
 * the single-perk {@link PerkMachine}, including the power gate (when the
 * component has {@code requires-power: true}) and the runtime side effects
 * ({@code syncPerkEffects}, messages, sounds, HUD refresh). The menu stays
 * open and re-renders after every click so owned/tier status updates; every
 * click and drag inside/over the menu is cancelled so no menu item can ever be
 * taken. Menus are cleared on inventory close, player quit and session end.</p>
 */
public final class PerkVendingMachine implements MachineHandler {
    static final int MENU_SIZE = 27;
    /** Slots 11..15 (second row, centred) hold the five perks. */
    static final int FIRST_PERK_SLOT = 11;
    static final int INFO_SLOT = 22;
    private static final PerkType[] MENU_PERKS = {
            PerkType.SPEED,
            PerkType.FROZEN_BULLETS,
            PerkType.QUICK_FIRE,
            PerkType.QUICK_REVIVE,
            PerkType.EXTRA_HEALTH
    };

    record VendingMenu(ComponentDefinition definition, Inventory inventory) {
    }

    private final M4Runtime host;
    private final Map<UUID, VendingMenu> openMenus = new HashMap<>();

    PerkVendingMachine(final M4Runtime host) {
        this.host = host;
    }

    @Override
    public void handle(final M4Runtime host, final Player player, final GamePlayer gp,
                       final GameSession session, final ComponentDefinition definition) {
        final String lang = LocalizedText.lang(player);
        final Inventory inventory = Bukkit.createInventory(null, MENU_SIZE,
                Component.text(TextLang.pick(lang, "Perk Vending Machine", "增益自动售货机"),
                        NamedTextColor.GOLD));
        final VendingMenu menu = new VendingMenu(definition, inventory);
        updateVendingMenu(menu, gp, lang);
        openMenus.put(player.getUniqueId(), menu);
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.6f, 1.0f);
    }

    // ------------------------------------------------------------------ menu

    private void updateVendingMenu(final VendingMenu menu, final GamePlayer gp, final String lang) {
        final Inventory inv = menu.inventory();
        for (int i = 0; i < MENU_PERKS.length; i++) {
            inv.setItem(FIRST_PERK_SLOT + i, perkItem(MENU_PERKS[i], gp, lang));
        }
        inv.setItem(INFO_SLOT, infoItem(menu.definition(), lang));
    }

    private static ItemStack perkItem(final PerkType perk, final GamePlayer gp, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final String perkName = TextNames.perk(perk, lang);
        final int extraHealthTier = gp == null ? 0 : gp.getExtraHealthTier();
        final boolean owned = perk != PerkType.EXTRA_HEALTH && gp != null && gp.hasPerk(perk);
        final boolean extraHealthMaxed = perk == PerkType.EXTRA_HEALTH
                && extraHealthTier >= PerkType.MAX_EXTRA_HEALTH_TIER;
        final long price = perk == PerkType.EXTRA_HEALTH
                ? perk.costForNextTier(extraHealthTier)
                : perk.getBaseCost();

        final Material material = switch (perk) {
            case SPEED -> Material.SUGAR;
            // 2026-12-22 user: original perk-item mapping.
            case FROZEN_BULLETS -> Material.GHAST_TEAR;
            case QUICK_FIRE -> Material.REDSTONE;
            case QUICK_REVIVE -> Material.COOKIE;
            case EXTRA_HEALTH -> Material.GOLD_NUGGET;
        };
        final String title;
        if (owned) {
            title = zh ? perkName + " — 已拥有" : perk.getDisplayName() + " — Owned";
        } else if (extraHealthMaxed) {
            title = zh ? perkName + " — 已满级" : perk.getDisplayName() + " — MAX";
        } else if (perk == PerkType.EXTRA_HEALTH) {
            title = zh
                    ? perkName + " — 第 " + (extraHealthTier + 1) + "/"
                            + PerkType.MAX_EXTRA_HEALTH_TIER + " 阶 — " + price + " 金币"
                    : perk.getDisplayName() + " — Tier " + (extraHealthTier + 1) + "/"
                            + PerkType.MAX_EXTRA_HEALTH_TIER + " — " + price + " G";
        } else {
            title = zh
                    ? perkName + " — " + price + " 金币"
                    : perk.getDisplayName() + " — " + price + " G";
        }

        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text(TextNames.perkDescription(perk, lang), NamedTextColor.GRAY));
        if (perk == PerkType.EXTRA_HEALTH) {
            lore.add(Component.text(zh
                    ? "已拥有第 " + extraHealthTier + "/" + PerkType.MAX_EXTRA_HEALTH_TIER + " 阶"
                    : "Tier " + extraHealthTier + "/" + PerkType.MAX_EXTRA_HEALTH_TIER + " owned",
                    NamedTextColor.GRAY));
            if (extraHealthMaxed) {
                lore.add(Component.text(TextLang.pick(lang, "Maximum tier reached.",
                        "已达到最高阶。"), NamedTextColor.YELLOW));
            } else {
                lore.add(Component.text(zh
                        ? "点击购买第 " + (extraHealthTier + 1) + " 阶（" + price + " 金币）。"
                        : "Click to buy tier " + (extraHealthTier + 1) + " for " + price + " G.",
                        NamedTextColor.YELLOW));
            }
        } else if (owned) {
            lore.add(Component.text(TextLang.pick(lang, "Status: OWNED", "状态：已拥有"),
                    NamedTextColor.GREEN));
        } else {
            lore.add(Component.text(zh
                    ? "点击购买（" + price + " 金币）。"
                    : "Click to buy for " + price + " G.", NamedTextColor.YELLOW));
        }
        return menuItem(material, title, lore);
    }

    private static ItemStack infoItem(final ComponentDefinition definition, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final String powerLine = definition.requiresPower()
                ? TextLang.pick(lang, "Requires the Power Switch.", "需要电源开关。")
                : TextLang.pick(lang, "No power required.", "无需电源。");
        return menuItem(Material.BOOK, TextLang.pick(lang, "Perk Vending Machine", "增益自动售货机"), List.of(
                Component.text(TextLang.pick(lang,
                        "All five AA Bumper Cars perks in one machine.",
                        "一台机器提供 AA 碰碰车的全部五种增益。"), NamedTextColor.GRAY),
                Component.text((zh ? "速度 " : "Speed ") + PerkType.SPEED.getBaseCost()
                        + (zh ? " · 冰冻子弹 " : " · Frozen Bullets ") + PerkType.FROZEN_BULLETS.getBaseCost()
                        + (zh ? " · 快速射击 " : " · Quick Fire ") + PerkType.QUICK_FIRE.getBaseCost(),
                        NamedTextColor.GRAY),
                Component.text((zh ? "快速复活 500 · 额外生命各阶 500–100000"
                        : PerkType.QUICK_REVIVE.getDisplayName()
                                + " 500 · Extra Health tiers 500–100000"), NamedTextColor.GRAY),
                Component.text(powerLine, NamedTextColor.GRAY)));
    }

    private static ItemStack menuItem(final Material material, final String name,
                                      final List<Component> lore) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.GOLD));
            meta.lore(ItemLore.plain(lore));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    // ------------------------------------------------------------- events

    void onInventoryClick(final InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final VendingMenu menu = openMenus.get(player.getUniqueId());
        if (menu == null) {
            return;
        }
        if (!menu.inventory().equals(event.getView().getTopInventory())) {
            openMenus.remove(player.getUniqueId());
            return;
        }
        // Cancel every click while the menu is open, including bottom-inventory
        // clicks, shift-clicks, number keys, drops and double-clicks.
        event.setCancelled(true);
        if (event.getClickedInventory() == null
                || !menu.inventory().equals(event.getClickedInventory())) {
            return;
        }
        final int slot = event.getRawSlot();
        final int index = slot - FIRST_PERK_SLOT;
        if (index < 0 || index >= MENU_PERKS.length) {
            return;
        }
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "The game is not running.", "游戏未在进行中。"), NamedTextColor.RED));
            return;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null || gp.isDowned()) {
            return;
        }
        final ComponentDefinition definition = menu.definition();
        if (definition.requiresPower() && !session.isPowerOn()) {
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "Power is off — activate the Power Switch first.",
                    "电源未开启——请先激活电源开关。"), NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        buy(player, gp, session, MENU_PERKS[index]);
        // Keep the menu open and refresh owned/tier status after every click.
        updateVendingMenu(menu, gp, LocalizedText.lang(player));
    }

    private void buy(final Player player, final GamePlayer gp, final GameSession session,
                     final PerkType perk) {
        final GameSession.PerkPurchaseResult result = session.tryBuyPerk(gp.getUuid(), perk);
        switch (result.outcome()) {
            case PURCHASED -> {
                host.game.syncPerkEffects(player, gp);
                // 2026-12-20 in-game chat screen: "You activated <Perk> Perk!"
                // (same helper as the single-perk machine).
                PerkMachine.sendActivated(player, perk, result.tier());
                // [remake] §3C: the vending machine's success sound is the
                // firework crackle (blast + delayed twinkle), not a ding. Only
                // the PURCHASED branch plays it; failed purchases stay silent
                // or use ENTITY_VILLAGER_NO below.
                host.playVendingPurchaseSound(player);
                host.game.refreshHud();
            }
            case ALREADY_OWNED -> M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                    "{0} is already owned.", "你已拥有{0}。", TextNames.perk(perk, lang)),
                    NamedTextColor.YELLOW));
            case MAX_TIER -> M4Runtime.message(player, lang -> Component.text(TextLang.isChinese(lang)
                    ? "额外生命已达到第 " + PerkType.MAX_EXTRA_HEALTH_TIER + " 阶。"
                    : "Extra Health is already at tier " + PerkType.MAX_EXTRA_HEALTH_TIER + ".",
                    NamedTextColor.YELLOW));
            case INSUFFICIENT_GOLD -> {
                // 2026-12-20 screenshot ④: generic insufficient-gold line.
                M4Runtime.message(player, lang -> Component.text(GameFeedbackText.notEnoughGold(lang),
                        NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "You cannot buy that perk now.",
                    "你现在无法购买该增益。"), NamedTextColor.RED));
        }
    }

    void onInventoryDrag(final InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final VendingMenu menu = openMenus.get(player.getUniqueId());
        if (menu != null && menu.inventory().equals(event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    void onInventoryClose(final InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        final VendingMenu menu = openMenus.get(player.getUniqueId());
        if (menu != null && menu.inventory().equals(event.getInventory())) {
            openMenus.remove(player.getUniqueId());
        }
    }

    void onPlayerQuit(final UUID playerId) {
        openMenus.remove(playerId);
    }

    void onSessionEnd() {
        for (final Map.Entry<UUID, VendingMenu> entry : new ArrayList<>(openMenus.entrySet())) {
            final Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && player.isOnline()
                    && entry.getValue().inventory().equals(player.getOpenInventory().getTopInventory())) {
                player.closeInventory();
            }
        }
        openMenus.clear();
    }
}
