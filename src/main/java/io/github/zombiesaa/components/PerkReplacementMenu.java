package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.core.content.PerkType;

import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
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
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * "Replace a Perk" picker shown when a player who already owns the maximum
 * three perks tries to obtain a fourth.
 *
 * <p>2026-12-22 user: "perk上限最多只有三个 且超出的要让玩家替换". The two paid
 * callers (the Bumper Cars Perk Vending Machine and the single-perk Perk
 * Machine) open this in paid mode: choosing one of the three owned perks
 * charges the new perk's price through
 * {@link GameSession#tryBuyPerkReplacing(UUID, PerkType, PerkType)}, removes
 * that perk completely (Extra Health clears every tier) and grants the new
 * perk. The admin Quick Menu opens it in free mode for the same 3-slot rule
 * without charging gold.
 *
 * <p>Every click/drag is cancelled; the two inventory buttons are: one of the
 * owned perks at slots 11/13/15 (click to replace it) or the cancel button at
 * slot 22. Cancel/close returns to the machine/menu that opened the picker
 * without changing state or charging gold.
 */
public final class PerkReplacementMenu {
    static final int MENU_SIZE = 27;
    static final int NEW_PERK_SLOT = 4;
    static final int FIRST_REPLACE_SLOT = 11;
    static final int REPLACE_STRIDE = 2;
    static final int CANCEL_SLOT = 22;

    record ReplacementMenu(Inventory inventory, UUID targetId, PerkType newPerk, boolean free,
                           ComponentDefinition returnDefinition, MachineHandler returnHandler,
                           Runnable onReturn) {
    }

    private final M4Runtime host;
    private final Map<UUID, ReplacementMenu> openMenus = new HashMap<>();

    PerkReplacementMenu(final M4Runtime host) {
        this.host = host;
    }

    // ------------------------------------------------------------------ open

    void openPaid(final Player player, final GamePlayer gp, final GameSession session,
                  final PerkType newPerk, final ComponentDefinition returnDefinition,
                  final MachineHandler returnHandler) {
        if (player == null || gp == null || newPerk == null) {
            return;
        }
        final String lang = LocalizedText.lang(player);
        final Inventory inventory = Bukkit.createInventory(null, MENU_SIZE, title(lang));
        final ReplacementMenu menu = new ReplacementMenu(inventory, gp.getUuid(), newPerk, false,
                returnDefinition, returnHandler, null);
        render(menu, gp, session.getEffectivePlayerCount(), lang);
        openMenus.put(player.getUniqueId(), menu);
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 1.3f);
    }

    /**
     * Free (admin Quick Menu) replacement picker; {@code onReturn} reopens the
     * quick menu. The picker opens for {@code player} (the command executor)
     * but replaces the perks of {@code gp}, which may belong to another target
     * player selected through {@code /zgui <target>}.
     */
    public void openFree(final Player player, final GamePlayer gp, final PerkType newPerk,
                         final Runnable onReturn) {
        if (player == null || gp == null || newPerk == null) {
            return;
        }
        final String lang = LocalizedText.lang(player);
        final Inventory inventory = Bukkit.createInventory(null, MENU_SIZE, title(lang));
        final ReplacementMenu menu = new ReplacementMenu(inventory, gp.getUuid(), newPerk, true,
                null, null, onReturn);
        final GameSession current = host.game.currentSession();
        render(menu, gp, current == null ? 1 : current.getEffectivePlayerCount(), lang);
        openMenus.put(player.getUniqueId(), menu);
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 1.3f);
    }

    private static Component title(final String lang) {
        return Component.text(TextLang.pick(lang,
                "Replace a Perk — Choose One to Replace",
                "替换增益 — 选择要替换的增益"), NamedTextColor.GOLD);
    }

    // ----------------------------------------------------------------- render

    private static List<PerkType> ownedPerks(final GamePlayer gp) {
        final List<PerkType> owned = new ArrayList<>();
        if (gp != null) {
            for (final PerkType perk : PerkType.values()) {
                if (gp.hasPerk(perk)) {
                    owned.add(perk);
                }
            }
        }
        return owned;
    }

    private void render(final ReplacementMenu menu, final GamePlayer gp,
                        final int playerCount, final String lang) {
        final Inventory inv = menu.inventory();
        for (int slot = 0; slot < MENU_SIZE; slot++) {
            inv.setItem(slot, PerkVendingMachine.menuItem(Material.GRAY_STAINED_GLASS_PANE,
                    " ", List.of()));
        }
        inv.setItem(NEW_PERK_SLOT, newPerkItem(menu.newPerk(), gp, playerCount, lang));
        final List<PerkType> owned = ownedPerks(gp);
        for (int i = 0; i < owned.size() && i < GamePlayer.MAX_PERKS; i++) {
            inv.setItem(FIRST_REPLACE_SLOT + i * REPLACE_STRIDE,
                    replaceOptionItem(owned.get(i), menu.newPerk(), lang));
        }
        inv.setItem(CANCEL_SLOT, cancelItem(lang));
    }

    private static ItemStack newPerkItem(final PerkType newPerk, final GamePlayer gp,
                                         final int playerCount, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final int tier = gp == null ? 0 : gp.getPerkTier(newPerk);
        final long price = newPerk.costForNextTier(tier, playerCount);
        final String name = TextNames.perk(newPerk, lang);
        final String title = newPerk.isTiered()
                ? (zh ? name + " — 第 " + (tier + 1) + "/"
                        + newPerk.maxTier() + " 阶 — " + price + " 金币"
                        : name + " — Tier " + (tier + 1) + "/"
                                + newPerk.maxTier() + " — " + price + " G")
                : (zh ? name + " — " + price + " 金币" : name + " — " + price + " G");
        return PerkVendingMachine.menuItem(PerkVendingMachine.iconMaterial(newPerk), title, List.of(
                Component.text(TextNames.perkDescription(newPerk, lang), NamedTextColor.GRAY),
                Component.text(TextLang.pick(lang,
                        "You already hold 3 perks. Choose one below to replace with this perk.",
                        "你已拥有 3 个增益。请在下方选择要用该增益替换掉的一个。"),
                        NamedTextColor.YELLOW)));
    }

    private static ItemStack replaceOptionItem(final PerkType ownedPerk, final PerkType newPerk,
                                               final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final String ownedName = TextNames.perk(ownedPerk, lang);
        final String newName = TextNames.perk(newPerk, lang);
        final String title = zh ? ownedName + " — 替换掉" : ownedName + " — Replace";
        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text(TextNames.perkDescription(ownedPerk, lang), NamedTextColor.GRAY));
        lore.add(Component.text(TextLang.fmt(lang,
                "Click to replace with {0}.", "点击以替换为{0}。", newName),
                NamedTextColor.YELLOW));
        if (ownedPerk.isTiered()) {
            lore.add(Component.text(TextLang.pick(lang,
                    "Warning: all " + TextNames.perk(ownedPerk, TextLang.EN) + " tiers will be cleared.",
                    "警告：" + TextNames.perk(ownedPerk, lang) + "的全部阶数会被清空。"),
                    NamedTextColor.RED));
        }
        return PerkVendingMachine.menuItem(PerkVendingMachine.iconMaterial(ownedPerk), title, lore);
    }

    private static ItemStack cancelItem(final String lang) {
        return PerkVendingMachine.menuItem(Material.ARROW,
                TextLang.pick(lang, "Cancel", "取消"),
                List.of(Component.text(TextLang.pick(lang,
                        "Return without replacing any perk.",
                        "返回，不替换任何增益。"), NamedTextColor.GRAY)));
    }

    // ----------------------------------------------------------------- events

    void onInventoryClick(final InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final ReplacementMenu menu = openMenus.get(player.getUniqueId());
        if (menu == null) {
            return;
        }
        if (!menu.inventory().equals(event.getView().getTopInventory())) {
            // This can be the same event that just opened the picker from the
            // vending-machine handler (M4Runtime forwards one click to all menu
            // controllers). Do not evict the freshly opened picker here;
            // InventoryCloseEvent owns cleanup when its inventory really closes.
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() == null
                || !menu.inventory().equals(event.getClickedInventory())) {
            return;
        }
        final int slot = event.getRawSlot();
        if (slot == CANCEL_SLOT) {
            reopenSource(player, menu);
            return;
        }
        final int offset = slot - FIRST_REPLACE_SLOT;
        if (offset < 0 || offset % REPLACE_STRIDE != 0) {
            return;
        }
        final int option = offset / REPLACE_STRIDE;
        if (option < 0 || option >= GamePlayer.MAX_PERKS) {
            return;
        }
        final GameSession session = host.game.currentSession();
        final GamePlayer gp = session == null ? null : session.getPlayer(menu.targetId());
        if (session == null || session.getPhase() != GamePhase.RUNNING || gp == null
                || (!menu.free() && gp.isDowned())) {
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "The game is not running.", "游戏未在进行中。"), NamedTextColor.RED));
            closeOnly(player, menu);
            return;
        }
        final List<PerkType> owned = ownedPerks(gp);
        if (option >= owned.size()) {
            // The menu is stale (state changed under it); re-render if still
            // usable, otherwise leave. No gold was touched.
            render(menu, gp, session.getEffectivePlayerCount(), LocalizedText.lang(player));
            return;
        }
        final PerkType removedPerk = owned.get(option);
        if (menu.free()) {
            applyFree(player, gp, session, menu, removedPerk);
        } else {
            applyPaid(player, gp, session, menu, removedPerk);
        }
    }

    private void applyFree(final Player player, final GamePlayer gp, final GameSession session,
                           final ReplacementMenu menu, final PerkType removedPerk) {
        if (menu.newPerk() == PerkType.ULTIMATE
                && (session == null || !session.getGameplayOptions().ultimatePerk())) {
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "The Ultimate Perk is disabled in the current game settings.",
                    "当前游戏设置未启用终极增益。"), NamedTextColor.RED));
            reopenSource(player, menu);
            return;
        }
        if (!gp.replacePerk(removedPerk, menu.newPerk())) {
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "That perk can no longer be replaced — your perks changed.",
                    "该增益无法替换——你的增益状态已变化。"), NamedTextColor.RED));
            reopenSource(player, menu);
            return;
        }
        final Player holder = Bukkit.getPlayer(gp.getUuid());
        if (holder != null && holder.isOnline()) {
            host.game.syncPerkEffects(holder, gp);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.65f, 1.5f);
        M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                "Replaced {0} with {1}.", "已将{0}替换为{1}。",
                TextNames.perk(removedPerk, lang), TextNames.perk(menu.newPerk(), lang)),
                NamedTextColor.GREEN));
        host.game.refreshHud();
        reopenSource(player, menu);
    }

    private void applyPaid(final Player player, final GamePlayer gp, final GameSession session,
                           final ReplacementMenu menu, final PerkType removedPerk) {
        final GameSession.PerkPurchaseResult result = session.tryBuyPerkReplacing(
                gp.getUuid(), menu.newPerk(), removedPerk);
        switch (result.outcome()) {
            case PURCHASED -> {
                host.game.syncPerkEffects(player, gp);
                PerkMachine.sendActivated(player, menu.newPerk(), result.tier());
                M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                        "Replaced {0} with {1}.", "已将{0}替换为{1}。",
                        TextNames.perk(removedPerk, lang), TextNames.perk(menu.newPerk(), lang)),
                        NamedTextColor.YELLOW));
                host.playVendingPurchaseSound(player);
                host.game.refreshHud();
            }
            case INSUFFICIENT_GOLD -> {
                M4Runtime.message(player, lang -> Component.text(GameFeedbackText.notEnoughGold(lang),
                        NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            case ALREADY_OWNED -> M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                    "{0} is already owned.", "你已拥有{0}。",
                    TextNames.perk(menu.newPerk(), lang)), NamedTextColor.YELLOW));
            case MAX_TIER -> M4Runtime.message(player, lang -> Component.text(TextLang.isChinese(lang)
                    ? TextNames.perk(menu.newPerk(), lang) + "已达到第 "
                            + menu.newPerk().maxTier() + " 阶。"
                    : TextNames.perk(menu.newPerk(), lang) + " is already at tier "
                            + menu.newPerk().maxTier() + ".",
                    NamedTextColor.YELLOW));
            case LOCKED -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "ULTIMATE PERK is locked — complete the 4/4 diamond armour set first.",
                    "终极增益尚未解锁——请先集齐 4/4 钻石套。"), NamedTextColor.RED));
            case DISABLED -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "The Ultimate Perk is disabled in the current game settings.",
                    "当前游戏设置未启用终极增益。"), NamedTextColor.RED));
            default -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "You cannot replace that perk now.", "你现在无法替换该增益。"),
                    NamedTextColor.RED));
        }
        reopenSource(player, menu);
    }

    // ---------------------------------------------------------------- closing

    /** Removes the picker and reopens the vending machine / quick menu it came from. */
    private void reopenSource(final Player player, final ReplacementMenu menu) {
        openMenus.remove(player.getUniqueId());
        if (menu.inventory().equals(player.getOpenInventory().getTopInventory())) {
            player.closeInventory();
        }
        if (menu.free()) {
            if (menu.onReturn() != null) {
                menu.onReturn().run();
            }
            return;
        }
        final GameSession session = host.game.currentSession();
        final GamePlayer gp = session == null ? null : session.getPlayer(player.getUniqueId());
        if (session == null || session.getPhase() != GamePhase.RUNNING || gp == null || gp.isDowned()
                || menu.returnHandler() == null || menu.returnDefinition() == null) {
            return;
        }
        menu.returnHandler().handle(host, player, gp, session, menu.returnDefinition());
    }

    private void closeOnly(final Player player, final ReplacementMenu menu) {
        openMenus.remove(player.getUniqueId());
        if (menu.inventory().equals(player.getOpenInventory().getTopInventory())) {
            player.closeInventory();
        }
    }

    void onInventoryDrag(final InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final ReplacementMenu menu = openMenus.get(player.getUniqueId());
        if (menu != null && menu.inventory().equals(event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    void onInventoryClose(final InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            final ReplacementMenu menu = openMenus.get(player.getUniqueId());
            if (menu != null && menu.inventory().equals(event.getInventory())) {
                openMenus.remove(player.getUniqueId());
            }
        }
    }

    void onPlayerQuit(final UUID playerId) {
        openMenus.remove(playerId);
    }

    void onSessionEnd() {
        for (final Map.Entry<UUID, ReplacementMenu> entry : new ArrayList<>(openMenus.entrySet())) {
            final Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && player.isOnline()
                    && entry.getValue().inventory().equals(player.getOpenInventory().getTopInventory())) {
                player.closeInventory();
            }
        }
        openMenus.clear();
    }
}
