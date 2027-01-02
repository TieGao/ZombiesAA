package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.core.content.UltimatePerkRules;
import io.github.zombiesaa.core.content.PerkType;

import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.platform.ItemLore;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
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
 * sells all five original AA vending-machine perks plus the custom ULTIMATE
 * PERK through a 27-slot inventory menu instead of one perk per machine.
 * The six perk slots are Speed (500 G),
 * Frozen Bullets (1000 G), Quick Fire (1000 G), Fast Revive (500 G, id
 * {@code quick_revive}), Extra Health (next tier of its ten-tier ladder,
 * 500 G up to 100000 G) and ULTIMATE (five tiers, priced and powered by the
 * live non-quit participant count); prices are read from {@link PerkType}.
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
    /** Slots 11..15 (second row, centred) hold the five standard perks; slot 4 (first row, col 5) holds Ultimate Perk. */
    static final int FIRST_PERK_SLOT = 11;
    static final int ULTIMATE_PERK_SLOT = 4;
    static final int INFO_SLOT = 22;
    private static final PerkType[] MENU_PERKS = {
            PerkType.SPEED,
            PerkType.FROZEN_BULLETS,
            PerkType.QUICK_FIRE,
            PerkType.QUICK_REVIVE,
            PerkType.EXTRA_HEALTH,
            PerkType.ULTIMATE
    };
    private static final int[] MENU_SLOTS = {
            11, 12, 13, 14, 15, ULTIMATE_PERK_SLOT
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
        updateVendingMenu(menu, gp, session, lang);
        openMenus.put(player.getUniqueId(), menu);
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.6f, 1.0f);
    }

    // ------------------------------------------------------------------ menu

    private void updateVendingMenu(final VendingMenu menu, final GamePlayer gp,
                                    final GameSession session, final String lang) {
        final Inventory inv = menu.inventory();
        for (int i = 0; i < MENU_PERKS.length; i++) {
            inv.setItem(MENU_SLOTS[i], perkItem(MENU_PERKS[i], gp, session, lang));
        }
        inv.setItem(INFO_SLOT, infoItem(menu.definition(), lang));
    }

    private static ItemStack perkItem(final PerkType perk, final GamePlayer gp,
                                      final GameSession session, final String lang) {
        if (perk == PerkType.ULTIMATE
                && !session.getGameplayOptions().ultimatePerk()) {
            return menuItem(Material.BARRIER,
                    TextLang.pick(lang, "Ultimate Perk — Disabled", "终极增益 — 未启用"),
                    List.of(
                            Component.text(TextLang.pick(lang,
                                    "The Ultimate Perk is disabled in the current game settings.",
                                    "当前游戏设置未启用终极增益。"), NamedTextColor.RED),
                            Component.text(TextLang.pick(lang,
                                    "Switch to the Enhanced preset during preparation to enable it.",
                                    "可在准备阶段切换为 Enhanced 预设启用。"),
                                    NamedTextColor.GRAY)));
        }
        final int playerCount = session.getEffectivePlayerCount();
        final boolean zh = TextLang.isChinese(lang);
        final String perkName = TextNames.perk(perk, lang);
        final int tier = gp == null ? 0 : gp.getPerkTier(perk);
        final boolean owned = gp != null && gp.hasPerk(perk);
        final boolean tiered = perk.isTiered();
        final boolean maxed = tiered && tier >= perk.maxTier();
        final boolean locked = perk == PerkType.ULTIMATE
                && (gp == null || !gp.hasFullDiamondArmor());
        final long price = perk.costForNextTier(tier, playerCount);

        final Material material = displayedMaterial(perk, session);
        final boolean atCap = gp != null && gp.getPerks().size() >= GamePlayer.MAX_PERKS;
        final String title;
        if (maxed) {
            title = zh ? perkName + " — 已满级" : perk.getDisplayName() + " — MAX";
        } else if (tiered) {
            title = zh
                    ? perkName + " — 第 " + (tier + 1) + "/" + perk.maxTier()
                            + " 阶 — " + price + " 金币"
                    : perk.getDisplayName() + " — Tier " + (tier + 1) + "/"
                            + perk.maxTier() + " — " + price + " G";
        } else if (owned) {
            title = zh ? perkName + " — 已拥有" : perk.getDisplayName() + " — Owned";
        } else {
            title = zh
                    ? perkName + " — " + price + " 金币"
                    : perk.getDisplayName() + " — " + price + " G";
        }

        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text(TextNames.perkDescription(perk, lang), NamedTextColor.GRAY));
        final boolean isHiddenOwned = gp != null && gp.getHiddenPerk() == perk;
        final boolean canBuyHidden = !owned && atCap && !tiered
                && session.isHiddenPerkUnlocked() && gp != null && !gp.hasHiddenPerk();
        if (isHiddenOwned) {
            lore.add(Component.text(zh
                    ? "✦ 第 4 隐藏 Perk 槽（生效中 · 不可替换 · 死亡丢失）"
                    : "✦ 4th Hidden Perk Slot (Active · Locked · Lost on death)",
                    NamedTextColor.LIGHT_PURPLE));
        } else if (canBuyHidden) {
            lore.add(Component.text(zh
                    ? "✦ 可直接购入第 4 隐藏 Perk 槽（选定不可更改，死亡丢失）"
                    : "✦ Click to claim 4th Hidden Perk Slot (Immutable, lost on death)",
                    NamedTextColor.LIGHT_PURPLE));
        }
        if (perk == PerkType.ULTIMATE) {
            final int currentBonus = UltimatePerkRules.bonusPercent(playerCount, tier);
            final int nextBonus = UltimatePerkRules.bonusPercent(playerCount, Math.min(tier + 1, perk.maxTier()));
            lore.add(Component.text(TextLang.isChinese(lang)
                    ? "人数缩放：" + UltimatePerkRules.playerCount(playerCount) + " 人"
                            + " · 当前 +" + currentBonus + "% 全局伤害"
                    : "Party scaling: " + UltimatePerkRules.playerCount(playerCount) + " player(s)"
                            + " · current +" + currentBonus + "% global damage",
                    NamedTextColor.AQUA));
            if (!maxed) {
                lore.add(Component.text(TextLang.isChinese(lang)
                        ? "下一阶：+" + nextBonus + "% 全局伤害"
                        : "Next tier: +" + nextBonus + "% global damage",
                        NamedTextColor.AQUA));
            }
        }
        if (tiered) {
            lore.add(Component.text(zh
                    ? "已拥有第 " + tier + "/" + perk.maxTier() + " 阶"
                    : "Tier " + tier + "/" + perk.maxTier() + " owned",
                    NamedTextColor.GRAY));
            if (maxed) {
                lore.add(Component.text(TextLang.pick(lang, "Maximum tier reached.",
                        "已达到最高阶。"), NamedTextColor.YELLOW));
            } else if (locked) {
                lore.add(Component.text(TextLang.pick(lang,
                        "Locked — complete the 4/4 diamond armour set first.",
                        "未解锁——需先集齐 4/4 钻石套。"), NamedTextColor.YELLOW));
            } else if (atCap && !gp.hasPerk(perk)) {
                lore.add(Component.text(TextLang.pick(lang,
                        "Perk slots full (3/3) — click to choose a perk to replace.",
                        "增益已满（3/3）——点击选择要替换的增益。"), NamedTextColor.YELLOW));
            } else {
                lore.add(Component.text(zh
                        ? "点击购买第 " + (tier + 1) + " 阶（" + price + " 金币）。"
                        : "Click to buy tier " + (tier + 1) + " for " + price + " G.",
                        NamedTextColor.YELLOW));
            }
        } else if (owned) {
            lore.add(Component.text(TextLang.pick(lang, "Status: OWNED", "状态：已拥有"),
                    NamedTextColor.GREEN));
        } else if (atCap) {
            lore.add(Component.text(TextLang.pick(lang,
                    "Perk slots full (3/3) — click to choose a perk to replace.",
                    "增益已满（3/3）——点击选择要替换的增益。"), NamedTextColor.YELLOW));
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
                        "All five AA Bumper Cars perks plus the five-tier ULTIMATE PERK in one machine.",
                        "一台机器提供 AA 碰碰车的五种增益与新增终极增益。"), NamedTextColor.GRAY),
                Component.text((zh ? "速度 " : "Speed ") + PerkType.SPEED.getBaseCost()
                        + (zh ? " · 冰冻子弹 " : " · Frozen Bullets ") + PerkType.FROZEN_BULLETS.getBaseCost()
                        + (zh ? " · 快速射击 " : " · Quick Fire ") + PerkType.QUICK_FIRE.getBaseCost(),
                        NamedTextColor.GRAY),
                Component.text((zh ? "快速复活 500 · 额外生命各阶 500–100000"
                        : PerkType.QUICK_REVIVE.getDisplayName()
                                + " 500 · Extra Health tiers 500–100000"), NamedTextColor.GRAY),
                Component.text(TextLang.pick(lang,
                        "Hold at most 3 perks — a 4th purchase lets you choose which to replace.",
                        "最多同时拥有 3 个增益——购买第 4 个时可选择要替换的增益。"),
                        NamedTextColor.GRAY),
                Component.text(powerLine, NamedTextColor.GRAY)));
    }

    static Material iconMaterial(final PerkType perk) {
        return switch (perk) {
            case SPEED -> Material.SUGAR;
            // 2026-12-22 user: original perk-item mapping.
            case FROZEN_BULLETS -> Material.GHAST_TEAR;
            case QUICK_FIRE -> Material.REDSTONE;
            case QUICK_REVIVE -> Material.COOKIE;
            case EXTRA_HEALTH -> Material.GOLD_NUGGET;
            case ULTIMATE -> Material.NETHER_STAR;
            // Map-only Standard30 perks (never listed by the AA vending menu).
            case FLAME_BULLETS -> Material.BLAZE_POWDER;
            case EXTRA_WEAPON -> Material.ARROW;
            case CONVERGENT_ARMS -> Material.AMETHYST_CLUSTER;
        };
    }

    /**
     * Vending display material under the session rules. The ULTIMATE slot is
     * still visible in Official mode, but deliberately renders as a barrier
     * (and purchase returns DISABLED).
     */
    static Material displayedMaterial(final PerkType perk, final GameSession session) {
        if (perk == PerkType.ULTIMATE && (session == null
                || !session.getGameplayOptions().ultimatePerk())) {
            return Material.BARRIER;
        }
        return iconMaterial(perk);
    }

    static ItemStack menuItem(final Material material, final String name,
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
        int index = -1;
        for (int i = 0; i < MENU_SLOTS.length; i++) {
            if (MENU_SLOTS[i] == slot) {
                index = i;
                break;
            }
        }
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
        final boolean replacementOpened = buy(player, gp, session, MENU_PERKS[index], menu.definition());
        // Keep the menu open and refresh owned/tier status after every click.
        if (!replacementOpened) {
            updateVendingMenu(menu, gp, session, LocalizedText.lang(player));
        }
    }

    private boolean buy(final Player player, final GamePlayer gp, final GameSession session,
                        final PerkType perk, final ComponentDefinition definition) {
        final GameSession.PerkPurchaseResult result = session.tryBuyPerk(gp.getUuid(), perk);
        switch (result.outcome()) {
            case PURCHASED -> {
                host.game.syncPerkEffects(player, gp);
                PerkMachine.sendActivated(player, perk, result.tier());
                if (gp.getHiddenPerk() == perk) {
                    M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                            "✦ {0} is now active in your 4th Hidden Perk slot (immutable, lost on death).",
                            "✦ {0} 已激活至第 4 隐藏 Perk 槽（不在快捷栏显示，不可更改，死亡后丢失）。",
                            TextNames.perk(perk, lang)), NamedTextColor.LIGHT_PURPLE));
                }
                host.playVendingPurchaseSound(player);
                host.game.refreshHud();
            }
            case ALREADY_OWNED -> M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                    "{0} is already owned.", "你已拥有{0}。", TextNames.perk(perk, lang)),
                    NamedTextColor.YELLOW));
            case MAX_TIER -> M4Runtime.message(player, lang -> Component.text(TextLang.isChinese(lang)
                    ? TextNames.perk(perk, lang) + "已达到第 " + perk.maxTier() + " 阶。"
                    : TextNames.perk(perk, lang) + " is already at tier " + perk.maxTier() + ".",
                    NamedTextColor.YELLOW));
            case LOCKED -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "ULTIMATE PERK is locked — complete the 4/4 diamond armour set first.",
                    "终极增益尚未解锁——请先集齐 4/4 钻石套。"), NamedTextColor.RED));
            case DISABLED -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "The Ultimate Perk is disabled in the current game settings.",
                    "当前游戏设置未启用终极增益。"), NamedTextColor.RED));
            case INSUFFICIENT_GOLD -> {
                // 2026-12-20 screenshot ④: generic insufficient-gold line.
                M4Runtime.message(player, lang -> Component.text(GameFeedbackText.notEnoughGold(lang),
                        NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            case SLOTS_FULL -> {
                // 2026-12-22 user: max 3 perks; buying a 4th opens a picker
                // where the player chooses one owned perk to replace.
                host.openPaidPerkReplacementMenu(player, gp, session, perk, definition, this);
                return true;
            }
            default -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "You cannot buy that perk now.",
                    "你现在无法购买该增益。"), NamedTextColor.RED));
        }
        return false;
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
