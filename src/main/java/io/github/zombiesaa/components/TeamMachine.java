package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.core.content.TeamService;

import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.platform.ItemLore;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.ComponentDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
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
 * Team Machine: a 27-slot menu with three team services — Ammo Supply
 * (1000 G, refills every gun), Full Revive (2000 G, revives all downed
 * teammates) and Dragon's Wrath (3000 G + 1000 G per use, destroys zombies
 * within 15 blocks of the machine). Requires power. Also handles the menu's
 * inventory click/close events and debug-triggered service use.
 */
public final class TeamMachine implements MachineHandler {
    static final int TEAM_MENU_SIZE = 27;
    static final int AMMO_SLOT = 11;
    static final int REVIVE_SLOT = 13;
    static final int WRATH_SLOT = 15;
    static final double DRAGONS_WRATH_RADIUS = 15.0;

    record TeamMenu(ComponentDefinition definition, Inventory inventory) {
    }

    private final M4Runtime host;
    private final Map<UUID, TeamMenu> openTeamMenus = new HashMap<>();

    TeamMachine(final M4Runtime host) {
        this.host = host;
    }

    @Override
    public void handle(final M4Runtime host, final Player player, final GamePlayer gp,
                       final GameSession session, final ComponentDefinition definition) {
        final String lang = LocalizedText.lang(player);
        final Inventory inventory = Bukkit.createInventory(null, TEAM_MENU_SIZE,
                Component.text(TextLang.pick(lang, "Team Machine", "团队机器"), NamedTextColor.GOLD));
        final TeamMenu menu = new TeamMenu(definition, inventory);
        updateTeamMenu(menu, session, lang);
        openTeamMenus.put(player.getUniqueId(), menu);
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.6f, 1.0f);
    }

    private void updateTeamMenu(final TeamMenu menu, final GameSession session, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final Inventory inv = menu.inventory();
        inv.setItem(AMMO_SLOT, menuItem(Material.ARROW, zh
                        ? "弹药补给 — 1000 金币"
                        : "Ammo Supply — 1000 G",
                zh ? List.of("为全队补满所有枪械弹药。", "点击购买。")
                        : List.of("Refill every gun for the whole team.", "Click to buy.")));
        inv.setItem(REVIVE_SLOT, menuItem(Material.TOTEM_OF_UNDYING, zh
                        ? "全体复活 — 2000 金币"
                        : "Full Revive — 2000 G",
                zh ? List.of("复活所有倒地的队友。", "点击购买。")
                        : List.of("Revive every downed teammate.", "Click to buy.")));
        inv.setItem(WRATH_SLOT, menuItem(Material.DRAGON_HEAD,
                zh ? "龙之怒 — " + session.getDragonsWrathCost() + " 金币"
                        : "Dragon's Wrath — " + session.getDragonsWrathCost() + " G",
                zh ? List.of("消灭这台机器 15 格范围内的所有僵尸。",
                        "每次使用后价格提高 1000 金币。", "点击购买。")
                        : List.of("Destroy all zombies within 15 blocks of this machine.",
                                "Price rises by 1000 G after every use.", "Click to buy.")));
        inv.setItem(22, menuItem(Material.BOOK, TextLang.pick(lang, "Team Machine", "团队机器"),
                zh ? List.of("价格为 AA 来源数值（B/C 级证据）。",
                        "龙之怒半径 15 格；初始价格 3000 金币。")
                        : List.of("Prices are AA source values (grade B/C).",
                                "Dragon's Wrath radius 15 blocks; starting price 3000 G.")));
    }

    private static ItemStack menuItem(final Material material, final String name, final List<String> lore) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.GOLD));
            final List<Component> lines = new ArrayList<>();
            for (final String line : lore) {
                lines.add(Component.text(line, NamedTextColor.GRAY));
            }
            meta.lore(ItemLore.plain(lines));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    void onInventoryClick(final InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final TeamMenu menu = openTeamMenus.get(player.getUniqueId());
        if (menu == null) {
            return;
        }
        if (!menu.inventory().equals(event.getView().getTopInventory())) {
            openTeamMenus.remove(player.getUniqueId());
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() == null
                || !menu.inventory().equals(event.getClickedInventory())) {
            return;
        }
        final int slot = event.getRawSlot();
        final TeamService service = switch (slot) {
            case AMMO_SLOT -> TeamService.AMMO_SUPPLY;
            case REVIVE_SLOT -> TeamService.FULL_REVIVE;
            case WRATH_SLOT -> TeamService.DRAGONS_WRATH;
            default -> null;
        };
        if (service == null) {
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
        handleTeamService(player, gp, session, menu, service);
    }

    void onInventoryClose(final InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        final TeamMenu menu = openTeamMenus.get(player.getUniqueId());
        if (menu != null && menu.inventory().equals(event.getInventory())) {
            openTeamMenus.remove(player.getUniqueId());
        }
    }

    /** Cancels drags over the open Team Machine menu so no item can be moved. */
    void onInventoryDrag(final InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final TeamMenu menu = openTeamMenus.get(player.getUniqueId());
        if (menu != null && menu.inventory().equals(event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    void handleTeamService(final Player player, final GamePlayer gp, final GameSession session,
                           final TeamMenu menu, final TeamService service) {
        final ComponentDefinition definition = menu.definition();
        if (definition.requiresPower() && !session.isPowerOn()) {
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "Power is off — activate the Power Switch first.",
                    "电源未开启——请先激活电源开关。"), NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        if (service == TeamService.DRAGONS_WRATH) {
            final Location center = host.triggerCenter(definition);
            if (center == null || host.game.countZombiesNear(center, DRAGONS_WRATH_RADIUS) == 0) {
                M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                        "No zombies within 15 blocks of the Team Machine.",
                        "团队机器 15 格范围内没有僵尸。"), NamedTextColor.YELLOW));
                return;
            }
        }
        final GameSession.TeamServiceResult result = session.tryUseTeamService(gp.getUuid(), service);
        switch (result.outcome()) {
            case SUCCESS -> {
                switch (service) {
                    case AMMO_SUPPLY -> {
                        M4Runtime.broadcast(session, lang -> Component.text(TextLang.fmt(lang,
                                "Ammo Supply: the whole team's guns are refilled ({0} paid {1} G).",
                                "弹药补给：全队枪械已补满（{0}支付了 {1} 金币）。",
                                player.getName(), result.cost()), NamedTextColor.GREEN));
                        M4Runtime.playPurchaseSound(player);
                    }
                    case FULL_REVIVE -> {
                        final Location spawn = host.game.activeSpawn();
                        for (final UUID revivedId : result.revivedPlayers()) {
                            final GamePlayer revivedGp = session.getPlayer(revivedId);
                            final Player revived = Bukkit.getPlayer(revivedId);
                            if (revivedGp != null) {
                                host.revives.reviveRuntime(revived, revivedGp, spawn);
                            }
                        }
                        M4Runtime.broadcast(session, lang -> Component.text(TextLang.fmt(lang,
                                "Full Revive: {0} teammate(s) revived ({1} paid {2} G).",
                                "全体复活：已复活 {0} 名队友（{1}支付了 {2} 金币）。",
                                result.revivedPlayers().size(), player.getName(), result.cost()),
                                NamedTextColor.GREEN));
                        M4Runtime.playPurchaseSound(player);
                    }
                    case DRAGONS_WRATH -> {
                        final int killed = host.game.killZombiesNear(host.triggerCenter(definition),
                                DRAGONS_WRATH_RADIUS, player);
                        M4Runtime.broadcast(session, lang -> Component.text(TextLang.fmt(lang,
                                "Dragon's Wrath! {0} zombie(s) destroyed around the Team Machine ({1} paid {2} G).",
                                "龙之怒！团队机器周围消灭了 {0} 只僵尸（{1}支付了 {2} 金币）。",
                                killed, player.getName(), result.cost()),
                                NamedTextColor.LIGHT_PURPLE));
                        M4Runtime.playPurchaseSound(player);
                        player.playSound(player.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 0.8f);
                    }
                }
                updateTeamMenu(menu, session, LocalizedText.lang(player));
                host.game.refreshHud();
            }
            case NOTHING_TO_DO -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "No downed teammates to revive.",
                    "没有需要复活的倒地队友。"), NamedTextColor.YELLOW));
            case INSUFFICIENT_GOLD -> {
                // 2026-12-20 screenshot ④: generic insufficient-gold line.
                M4Runtime.message(player, lang -> Component.text(GameFeedbackText.notEnoughGold(lang),
                        NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "That service is unavailable now.",
                    "该服务当前不可用。"), NamedTextColor.RED));
        }
    }

    /** Debug hook: runs a Team Machine service without opening the menu. */
    void debugUseService(final Player target, final GamePlayer gp, final GameSession session,
                         final ComponentDefinition definition, final TeamService service) {
        final Inventory scratch = Bukkit.createInventory(null, TEAM_MENU_SIZE,
                Component.text(TextLang.pick(LocalizedText.lang(target), "Team Machine", "团队机器"),
                        NamedTextColor.GOLD));
        handleTeamService(target, gp, session, new TeamMenu(definition, scratch), service);
    }

    void onPlayerQuit(final UUID playerId) {
        openTeamMenus.remove(playerId);
    }

    void onSessionEnd() {
        for (final Map.Entry<UUID, TeamMenu> entry : new ArrayList<>(openTeamMenus.entrySet())) {
            final Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && player.isOnline()
                    && entry.getValue().inventory().equals(player.getOpenInventory().getTopInventory())) {
                player.closeInventory();
            }
        }
        openTeamMenus.clear();
    }
}
