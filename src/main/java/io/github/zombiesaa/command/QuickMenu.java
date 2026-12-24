package io.github.zombiesaa.command;

import org.bukkit.plugin.Plugin;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.WeaponSlotRules;
import io.github.zombiesaa.platform.ItemLore;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.UltimatePerkRules;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Admin quick-give container menu: a 45-slot chest inventory opened for a
 * player in an active RUNNING game. It replaces repetitive
 * {@code /zombies debug ...} commands for testing:
 *
 * <ul>
 *   <li>Left-click a perk: grant it; Extra Health gains one tier (up to 10).
 *       A player may hold at most 3 distinct perks: choosing a 4th opens a
 *       picker to select which owned perk to replace.</li>
 *   <li>Right-click a perk: remove that perk completely; Extra Health loses
 *       all tiers.</li>
 *   <li>Left-click a weapon: place that exact form into its weapon-slot rule
 *       (melee slot 1, firearms slots 2-4), matching {@code debug weapon}.</li>
 *   <li>Left-click a skill: equip it in the slot-5 skill slot.</li>
 *   <li>Bottom-row buttons refill owned firearms, clear all perks, or close.</li>
 * </ul>
 *
 * <p>Every click and drag in the menu is cancelled, so the container is a
 * pure control panel and never becomes an item source. The menu stays open
 * and re-renders its status after each action. All actions validate that the
 * viewer is still an admin participant in the current RUNNING session.</p>
 */
public final class QuickMenu implements Listener, CommandExecutor, TabCompleter {
    private static final int MENU_SIZE = 45;
    private static final int PERKS_START = 1;
    /** The Quick Menu stays the AA control panel: only the six AA perks are shown. */
    private static final int PERKS_END = PERKS_START + PerkType.AA_PERK_COUNT;
    // Six perks now occupy slots 1..6 (Extra Health + the custom ULTIMATE
    // PERK); shift the skills/weapon blocks one slot to make room.
    private static final int SKILLS_LABEL_SLOT = 7;
    private static final int SKILLS_START = 8;
    private static final int WEAPONS_START = 10;
    private static final int WEAPONS_LABEL_SLOT = 37;
    private static final int REFILL_SLOT = 38;
    private static final int CLEAR_PERKS_SLOT = 40;
    private static final int CLOSE_SLOT = 44;
    private static final String ADMIN_PERMISSION = "zombies.admin";
    private static final List<WeaponType> WEAPON_ORDER = weaponDisplayOrder();

    private final GameManager game;
    private final WeaponItemFactory weaponItems;
    private final SkillItemFactory skillItems;
    /** Player UUID -> the exact top inventory opened by this menu. */
    private final Map<UUID, Inventory> openMenus = new HashMap<>();

    public QuickMenu(final Plugin plugin, final GameManager game) {
        this.game = game;
        this.weaponItems = new WeaponItemFactory(plugin);
        this.skillItems = new SkillItemFactory(plugin);
        if (PERKS_END > SKILLS_LABEL_SLOT || SKILLS_START + SkillType.values().length > WEAPONS_START
                || WEAPONS_START + WEAPON_ORDER.size() > WEAPONS_LABEL_SLOT
                || CLOSE_SLOT >= MENU_SIZE) {
            throw new IllegalStateException("QuickMenu layout overflow: perks=" + PerkType.aaValues().size()
                    + " skills=" + SkillType.values().length + " weapons=" + WEAPON_ORDER.size());
        }
    }

    private static List<WeaponType> weaponDisplayOrder() {
        // AA-only catalog (the ten AA families, 27 forms); map-only Standard30
        // weapons (Sniper) are not part of the AA Quick Menu layout.
        final List<WeaponType> ordered = new ArrayList<>();
        for (final WeaponFamily family : WeaponFamily.aaFamilies()) {
            ordered.addAll(family.getForms());
        }
        return List.copyOf(ordered);
    }

    // ------------------------------------------------------------------
    // Command entry (/zgui and /zombies gui)
    // ------------------------------------------------------------------

    @Override
    public boolean onCommand(final CommandSender sender, final Command command,
                             final String label, final String[] args) {
        if (args.length > 1) {
            send(sender, NamedTextColor.YELLOW,
                    "Usage: /" + label + " [player] (empty opens your own menu)",
                    "用法：/" + label + " [玩家]（留空打开自己的菜单）");
            return true;
        }
        open(sender, args.length == 1 ? args[0] : null);
        return true;
    }

    @Override
    public List<String> onTabComplete(final CommandSender sender, final Command command,
                                      final String alias, final String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        final String prefix = args[0].toLowerCase(Locale.ROOT);
        final List<String> matches = new ArrayList<>();
        for (final Player online : Bukkit.getOnlinePlayers()) {
            if (online.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                matches.add(online.getName());
            }
        }
        return matches;
    }

    /**
     * Opens the quick menu for {@code targetName}, or for the sender when
     * omitted. The target must be online, hold {@code zombies.admin}, and be a
     * participant in the current RUNNING game.
     */
    public void open(final CommandSender sender, final String targetName) {
        final Player target;
        if (targetName == null || targetName.isBlank()) {
            if (!(sender instanceof Player player)) {
                send(sender, NamedTextColor.YELLOW,
                        "Console must specify a player: /zgui <player> or /zombies gui <player>",
                        "控制台需要指定玩家: /zgui <玩家> 或 /zombies gui <玩家>");
                return;
            }
            target = player;
        } else {
            target = Bukkit.getPlayerExact(targetName.trim());
            if (target == null) {
                sendf(sender, NamedTextColor.RED,
                        "Player not online: {0}", "玩家不在线: {0}", targetName);
                return;
            }
        }
        if (!target.hasPermission(ADMIN_PERMISSION)) {
            sendf(sender, NamedTextColor.RED,
                    "{0} does not have the {1} permission.",
                    "{0} 没有 {1} 权限。", target.getName(), ADMIN_PERMISSION);
            return;
        }
        final GameSession session = game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, NamedTextColor.RED,
                    "There is no running game. Start one first with /zombies start aa <player>.",
                    "当前没有进行中的对局。先用 /zombies start aa <玩家> 开局。");
            return;
        }
        final GamePlayer gp = session.getPlayer(target.getUniqueId());
        if (gp == null) {
            sendf(sender, NamedTextColor.RED,
                    "{0} is not in the current game.", "{0} 不在当前对局中。", target.getName());
            return;
        }
        final String lang = LocalizedText.lang(target);
        final Inventory menu = Bukkit.createInventory(null, MENU_SIZE,
                Component.text(TextLang.pick(lang, "ZombiesAA Quick Give", "ZombiesAA 快速获取"),
                        NamedTextColor.DARK_PURPLE));
        render(menu, gp, lang);
        openMenus.put(target.getUniqueId(), menu);
        target.openInventory(menu);
        if (!target.equals(sender)) {
            sendf(sender, NamedTextColor.GREEN,
                    "Opened the quick menu for {0}.", "已为 {0} 打开快速获取菜单。", target.getName());
        }
    }

    // ------------------------------------------------------------------
    // Container protection and click routing
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(final InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final Inventory menu = openMenus.get(player.getUniqueId());
        if (menu == null || !menu.equals(event.getView().getTopInventory())) {
            return;
        }
        // Cancel every click in this container, including bottom-inventory,
        // shift-click, double-click, number-key and drop actions.
        event.setCancelled(true);
        if (event.getClickedInventory() == null || !menu.equals(event.getClickedInventory())) {
            return;
        }
        final int slot = event.getRawSlot();
        if (slot < 0 || slot >= MENU_SIZE) {
            return;
        }
        final boolean left = event.isLeftClick();
        final boolean right = event.isRightClick();
        if (!left && !right) {
            return;
        }
        if (!player.hasPermission(ADMIN_PERMISSION)) {
            player.closeInventory();
            sendf(player, NamedTextColor.RED,
                    "Requires the {0} permission.", "需要 {0} 权限。", ADMIN_PERMISSION);
            return;
        }
        if (slot == CLOSE_SLOT) {
            player.closeInventory();
            return;
        }
        final GameSession session = game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            player.closeInventory();
            send(player, NamedTextColor.RED,
                    "The game has ended; the quick menu has been closed.",
                    "对局已结束，快速获取菜单已关闭。");
            return;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null) {
            player.closeInventory();
            send(player, NamedTextColor.RED,
                    "You are not in the current game; the quick menu has been closed.",
                    "你不在当前对局中，快速获取菜单已关闭。");
            return;
        }
        handleSlotAction(player, gp, slot, left, right);
        // Re-render only if the menu was not replaced/closed by the action.
        if (menu.equals(openMenus.get(player.getUniqueId()))) {
            render(menu, gp, LocalizedText.lang(player));
        }
        game.refreshHud();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(final InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final Inventory menu = openMenus.get(player.getUniqueId());
        if (menu != null && menu.equals(event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(final InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            openMenus.remove(player.getUniqueId(), event.getInventory());
        }
    }

    @EventHandler
    public void onPlayerQuit(final PlayerQuitEvent event) {
        openMenus.remove(event.getPlayer().getUniqueId());
    }

    private void handleSlotAction(final Player player, final GamePlayer gp, final int slot,
                                  final boolean left, final boolean right) {
        if (slot >= WEAPONS_START && slot < WEAPONS_START + WEAPON_ORDER.size()) {
            if (left) {
                giveWeapon(player, gp, WEAPON_ORDER.get(slot - WEAPONS_START));
            }
            return;
        }
        if (slot >= PERKS_START && slot < PERKS_END) {
            final PerkType perk = PerkType.aaValues().get(slot - PERKS_START);
            if (left) {
                grantPerk(player, gp, perk);
            } else if (right) {
                removePerk(player, gp, perk);
            }
            return;
        }
        if (slot >= SKILLS_START && slot < SKILLS_START + SkillType.values().length) {
            if (left) {
                equipSkill(player, gp, SkillType.values()[slot - SKILLS_START]);
            }
            return;
        }
        if (slot == REFILL_SLOT && left) {
            refillFirearms(player, gp);
            return;
        }
        if (slot == CLEAR_PERKS_SLOT && left) {
            clearPerks(player, gp);
        }
    }

    // ------------------------------------------------------------------
    // Actions (same state paths as the debug commands)
    // ------------------------------------------------------------------

    private void giveWeapon(final Player player, final GamePlayer gp, final WeaponType type) {
        final int slot = findWeaponSlot(player, gp, type);
        final String lang = LocalizedText.lang(player);
        player.getInventory().setItem(slot, weaponItems.create(type, lang));
        gp.getWeapon(type);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.45f);
        toast(player, NamedTextColor.GREEN,
                "Obtained " + TextNames.weapon(type, TextLang.EN) + " (hotbar slot " + (slot + 1) + ").",
                "已获得 " + TextNames.weapon(type, lang) + "（快捷栏第 " + (slot + 1) + " 格）");
    }

    private int findWeaponSlot(final Player player, final GamePlayer gp, final WeaponType type) {
        if (type.isMelee()) {
            return HotbarLayout.MELEE_SLOT;
        }
        // R2-04: bound the candidate list by the active map's HotbarPolicy
        // (AA 3 slots unchanged; Standard30 2, or 3 once the Extra Weapon perk
        // is owned).
        final MapRules mapRules = game.currentMapRules();
        final boolean hasExtraWeapon = gp != null && gp.hasPerk(PerkType.EXTRA_WEAPON);
        final int gunSlotCount = HotbarLayout.gunSlotCount(mapRules, hasExtraWeapon);
        final java.util.List<WeaponType> gunSlots = new java.util.ArrayList<>(gunSlotCount);
        for (int slot = HotbarLayout.FIRST_GUN_SLOT;
             slot < HotbarLayout.FIRST_GUN_SLOT + gunSlotCount; slot++) {
            final WeaponType existing = weaponItems.weaponOf(player.getInventory().getItem(slot));
            gunSlots.add(existing != null && existing.isFirearm() ? existing : null);
        }
        final int chosen = WeaponSlotRules.chooseGunSlot(gunSlots,
                player.getInventory().getHeldItemSlot(), mapRules, hasExtraWeapon);
        return chosen >= 0 ? chosen : HotbarLayout.FIRST_GUN_SLOT;
    }

    private void grantPerk(final Player player, final GamePlayer gp, final PerkType perk) {
        final String lang = LocalizedText.lang(player);
        final GameSession session = game.currentSession();
        if (perk == PerkType.ULTIMATE
                && (session == null || !session.getGameplayOptions().ultimatePerk())) {
            toast(player, NamedTextColor.RED,
                    "The Ultimate Perk is disabled in the current game settings.",
                    "当前游戏设置未启用终极增益。");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            return;
        }
        // 2026-12-22 user: at most 3 perks; a 4th must replace an owned perk.
        // Tiered perks upgrade in their existing slot and never need a
        // replacement. ULTIMATE still requires the full 4/4 diamond set.
        if (perk == PerkType.ULTIMATE && !gp.hasPerk(perk) && !gp.hasFullDiamondArmor()) {
            toast(player, NamedTextColor.YELLOW,
                    "ULTIMATE PERK is locked — complete the 4/4 diamond armour set first.",
                    "终极增益尚未解锁——请先集齐 4/4 钻石套。");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            return;
        }
        if (gp.hasPerk(perk)) {
            if (perk.isTiered()) {
                if (gp.getPerkTier(perk) >= perk.maxTier()) {
                    toast(player, NamedTextColor.YELLOW,
                            TextNames.perk(perk, TextLang.EN) + " is already at the maximum tier ("
                                    + perk.maxTier() + "/" + perk.maxTier() + ").",
                            TextNames.perk(perk, lang) + "已是最高阶（"
                                    + perk.maxTier() + "/" + perk.maxTier() + "）。");
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
                    return;
                }
                gp.grantPerk(perk);
                game.syncPerkEffects(player, gp);
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.65f, 1.5f);
                toast(player, NamedTextColor.GREEN,
                        "Obtained " + TextNames.perk(perk, TextLang.EN) + " tier "
                                + gp.getPerkTier(perk) + "/" + perk.maxTier() + ".",
                        "已获得" + TextNames.perk(perk, lang) + "第 "
                                + gp.getPerkTier(perk) + "/" + perk.maxTier() + " 阶。");
                return;
            }
            toast(player, NamedTextColor.YELLOW,
                    "Already owns perk: " + TextNames.perk(perk, TextLang.EN),
                    "已经拥有增益：" + TextNames.perk(perk, lang));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            return;
        }
        if (!gp.hasPerkSlotFor(perk)) {
            // The Quick Menu is free/admin, but it still enforces the same
            // 3-perk cap: choose one of the currently owned perks to replace.
            game.m4Runtime().openFreePerkReplacementMenu(player, gp, perk,
                    () -> open(player, null));
            return;
        }
        if (!gp.grantPerk(perk)) {
            toast(player, NamedTextColor.YELLOW,
                    "Could not obtain perk: " + TextNames.perk(perk, TextLang.EN),
                    "无法获得增益：" + TextNames.perk(perk, lang));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            return;
        }
        game.syncPerkEffects(player, gp);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.65f, 1.5f);
        if (perk.isTiered()) {
            toast(player, NamedTextColor.GREEN,
                    "Obtained " + TextNames.perk(perk, TextLang.EN) + " tier 1/"
                            + perk.maxTier() + ".",
                    "已获得" + TextNames.perk(perk, lang) + "第 1/" + perk.maxTier() + " 阶。");
        } else {
            toast(player, NamedTextColor.GREEN,
                    "Obtained perk: " + TextNames.perk(perk, TextLang.EN),
                    "已获得增益：" + TextNames.perk(perk, lang));
        }
    }

    private void removePerk(final Player player, final GamePlayer gp, final PerkType perk) {
        final String lang = LocalizedText.lang(player);
        final int oldTier = gp.getPerkTier(perk);
        if (!gp.removePerk(perk)) {
            toast(player, NamedTextColor.YELLOW,
                    "Does not own perk: " + TextNames.perk(perk, TextLang.EN),
                    "尚未拥有增益：" + TextNames.perk(perk, lang));
            return;
        }
        game.syncPerkEffects(player, gp);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f, 0.65f);
        if (perk.isTiered()) {
            toast(player, NamedTextColor.YELLOW,
                    "Removed perk: " + TextNames.perk(perk, TextLang.EN)
                            + " (cleared " + oldTier + " tier(s)).",
                    "已移除增益：" + TextNames.perk(perk, lang) + "（清空 " + oldTier + " 阶）");
        } else {
            toast(player, NamedTextColor.YELLOW,
                    "Removed perk: " + TextNames.perk(perk, TextLang.EN),
                    "已移除增益：" + TextNames.perk(perk, lang));
        }
    }

    private void clearPerks(final Player player, final GamePlayer gp) {
        if (!gp.clearPerks()) {
            toast(player, NamedTextColor.YELLOW,
                    "There are no perks to remove.", "当前没有可移除的增益。");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            return;
        }
        game.syncPerkEffects(player, gp);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f, 0.55f);
        toast(player, NamedTextColor.YELLOW,
                "Cleared all perks (tiered perks reset to 0).",
                "已清除全部增益（分阶增益已清零）。");
    }

    private void equipSkill(final Player player, final GamePlayer gp, final SkillType skill) {
        final String lang = LocalizedText.lang(player);
        gp.setSkill(skill);
        player.getInventory().setItem(HotbarLayout.SKILL_SLOT, skillItems.create(skill, lang));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.45f);
        toast(player, NamedTextColor.AQUA,
                "Equipped skill: " + TextNames.skill(skill, TextLang.EN) + " (hotbar slot 5).",
                "已装备技能：" + TextNames.skill(skill, lang) + "（快捷栏第 5 格）");
    }

    private void refillFirearms(final Player player, final GamePlayer gp) {
        int refilled = 0;
        for (final WeaponState state : gp.getOwnedWeaponStates()) {
            if (!state.getType().isMelee()) {
                state.refill();
                refilled++;
            }
        }
        player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_END, 0.75f, 1.3f);
        toast(player, NamedTextColor.GREEN,
                "Refilled ammo for all owned firearms (" + refilled + ").",
                "已补满已拥有的枪械弹药（" + refilled + " 把）。");
    }

    /** task-49: localised actionbar + chat toast for the acting player. */
    private void toast(final Player player, final NamedTextColor color, final String en, final String zh) {
        final String text = TextLang.pick(LocalizedText.lang(player), en, zh);
        player.sendActionBar(Component.text(text, color));
        send(player, color, en, zh);
    }

    /** task-49: prefixed reply in the recipient's own language. */
    private static void send(final CommandSender recipient, final NamedTextColor color,
                             final String en, final String zh) {
        recipient.sendMessage(Component.text("[ZombiesAA] ", NamedTextColor.GOLD)
                .append(Component.text(TextLang.pick(LocalizedText.lang(recipient), en, zh), color)));
    }

    /** task-49: formatted prefixed reply; placeholders {@code {0}}, {@code {1}}, ... */
    private static void sendf(final CommandSender recipient, final NamedTextColor color,
                              final String en, final String zh, final Object... args) {
        recipient.sendMessage(Component.text("[ZombiesAA] ", NamedTextColor.GOLD)
                .append(Component.text(TextLang.fmt(LocalizedText.lang(recipient), en, zh, args), color)));
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    private void render(final Inventory menu, final GamePlayer gp, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        for (int slot = 0; slot < MENU_SIZE; slot++) {
            menu.setItem(slot, menuItem(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of()));
        }
        menu.setItem(0, menuItem(Material.NETHER_STAR,
                Component.text(TextLang.pick(lang,
                        "Perks · Left-click to obtain / Right-click to remove",
                        "增益 · 左键获取 / 右键移除"), NamedTextColor.LIGHT_PURPLE),
                List.of(
                        Component.text(TextLang.pick(lang,
                                "Left-click perk: obtain; Extra Health +1 tier each time.",
                                "左键增益：获取；额外生命每次 +1 阶。"), NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang,
                                "Right-click perk: remove the whole perk; Extra Health clears all tiers.",
                                "右键增益：移除整个增益；额外生命清空全部阶数。"), NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang,
                                "Free, instant, no Gold cost.",
                                "免费、立即生效，不消耗金币。"), NamedTextColor.DARK_GRAY))));
        for (int i = 0; i < PerkType.aaValues().size(); i++) {
            final GameSession current = game.currentSession();
            menu.setItem(PERKS_START + i, perkItem(gp, PerkType.aaValues().get(i),
                    current == null ? 1 : current.getEffectivePlayerCount(), lang));
        }
        menu.setItem(SKILLS_LABEL_SLOT, menuItem(Material.NETHER_STAR,
                Component.text(TextLang.pick(lang, "Skills · Left-click to equip", "技能 · 左键装备"),
                        NamedTextColor.AQUA),
                List.of(
                        Component.text(TextLang.pick(lang,
                                "Left-click skill: equip into the skill slot (hotbar slot 5).",
                                "左键技能：装备到技能槽（快捷栏第 5 格）。"), NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang,
                                "Resets that skill's current cooldown.",
                                "会清空该技能当前冷却。"), NamedTextColor.DARK_GRAY))));
        for (int i = 0; i < SkillType.values().length; i++) {
            menu.setItem(SKILLS_START + i, skillItem(gp, SkillType.values()[i], lang));
        }
        for (int i = 0; i < WEAPON_ORDER.size(); i++) {
            menu.setItem(WEAPONS_START + i, weaponItem(WEAPON_ORDER.get(i), lang));
        }
        menu.setItem(WEAPONS_LABEL_SLOT, menuItem(Material.NETHER_STAR,
                Component.text(TextLang.pick(lang, "Weapons · Left-click to take", "武器 · 左键直接拿"),
                        NamedTextColor.GOLD),
                List.of(
                        Component.text(TextLang.pick(lang,
                                "Left-click weapon: take directly into the matching weapon slot.",
                                "左键武器：直接放入对应武器槽。"), NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang,
                                "Melee → slot 1; firearms → slots 2–4.",
                                "近战 → 第 1 格；枪械 → 第 2–4 格。"), NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang,
                                "When gun slots are full, replaces the held gun; otherwise replaces slot 2.",
                                "枪槽已满时替换当前手持枪，否则替换第 2 格。"), NamedTextColor.DARK_GRAY))));
        menu.setItem(REFILL_SLOT, menuItem(Material.ARROW,
                Component.text(TextLang.pick(lang, "Refill all firearms", "补满全部枪械"),
                        NamedTextColor.YELLOW),
                List.of(
                        Component.text(TextLang.pick(lang,
                                "Left-click: refill magazine and reserve of every owned firearm.",
                                "左键：补满已拥有枪械的弹匣与备弹。"), NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang, "No Gold cost.", "不消耗金币。"),
                                NamedTextColor.DARK_GRAY))));
        menu.setItem(CLEAR_PERKS_SLOT, menuItem(Material.MILK_BUCKET,
                Component.text(TextLang.pick(lang, "Clear all perks", "清除全部增益"),
                        NamedTextColor.RED),
                List.of(
                        Component.text(TextLang.pick(lang,
                                "Left-click: remove all perks and reset Extra Health.",
                                "左键：移除全部增益，并把额外生命清零。"), NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang, "Cannot be undone.", "不可撤销。"),
                                NamedTextColor.DARK_GRAY))));
        menu.setItem(CLOSE_SLOT, menuItem(Material.BARRIER,
                Component.text(TextLang.pick(lang, "Close", "关闭"), NamedTextColor.RED),
                List.of(Component.text(TextLang.pick(lang,
                        "Left-click: close the quick menu.",
                        "左键：关闭快速获取菜单。"), NamedTextColor.GRAY))));
    }

    private static ItemStack perkItem(final GamePlayer gp, final PerkType perk,
                                      final int playerCount, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final int tier = gp.getPerkTier(perk);
        final boolean owned = gp.hasPerk(perk);
        final boolean maxed = perk.isTiered() && tier >= perk.maxTier();
        final String status = perk.isTiered()
                ? (zh
                        ? (owned ? "已拥有 · " + tier + "/" + perk.maxTier() + " 阶"
                                : "未拥有 · 0/" + perk.maxTier() + " 阶")
                        : (owned ? "Owned · " + tier + "/" + perk.maxTier() + " tiers"
                                : "Not owned · 0/" + perk.maxTier() + " tiers"))
                : (zh ? (owned ? "已拥有" : "未拥有") : (owned ? "Owned" : "Not owned"));
        final NamedTextColor statusColor = owned ? NamedTextColor.GREEN : NamedTextColor.GRAY;
        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text(TextLang.pick(lang, "Status: ", "状态："), NamedTextColor.GRAY)
                .append(Component.text(status, statusColor)));
        lore.add(Component.text(TextNames.perkDescription(perk, lang), NamedTextColor.GRAY));
        if (perk == PerkType.ULTIMATE) {
            lore.add(Component.text(TextLang.isChinese(lang)
                    ? "当前 " + UltimatePerkRules.playerCount(playerCount) + " 人：+"
                            + UltimatePerkRules.bonusPercent(playerCount, tier) + "% 全局伤害"
                    : UltimatePerkRules.playerCount(playerCount) + " player(s): +"
                            + UltimatePerkRules.bonusPercent(playerCount, tier) + "% global damage",
                    NamedTextColor.AQUA));
        }
        lore.add(Component.empty());
        if (perk.isTiered()) {
            lore.add(Component.text(TextLang.pick(lang, "Left-click: ", "左键："), NamedTextColor.GREEN)
                    .append(Component.text(zh
                                    ? (maxed ? "已满阶（" + perk.maxTier() + "/" + perk.maxTier() + "）"
                                            : "获取 / +1 阶 → " + (tier + 1) + "/" + perk.maxTier())
                                    : (maxed ? "Max tier (" + perk.maxTier() + "/" + perk.maxTier() + ")"
                                            : "Obtain / +1 tier → " + (tier + 1) + "/" + perk.maxTier()),
                            maxed ? NamedTextColor.YELLOW : NamedTextColor.GREEN)));
            lore.add(Component.text(TextLang.pick(lang, "Right-click: ", "右键："), NamedTextColor.RED)
                    .append(Component.text(TextLang.pick(lang,
                            "Remove the whole perk (clears all tiers)",
                            "移除整个增益（清空全部阶数）"), NamedTextColor.RED)));
        } else {
            lore.add(Component.text(TextLang.pick(lang, "Left-click: ", "左键："), NamedTextColor.GREEN)
                    .append(Component.text(zh
                                    ? (owned ? "已拥有（再次左键无效）" : "获取此增益")
                                    : (owned ? "Owned (left-click again has no effect)" : "Obtain this perk"),
                            owned ? NamedTextColor.GRAY : NamedTextColor.GREEN)));
            lore.add(Component.text(TextLang.pick(lang, "Right-click: ", "右键："), NamedTextColor.RED)
                    .append(Component.text(TextLang.pick(lang,
                            "Remove the whole perk", "移除整个增益"), NamedTextColor.RED)));
        }
        return menuItem(perkIcon(perk),
                Component.text(TextNames.perk(perk, lang), owned ? NamedTextColor.GREEN : NamedTextColor.GOLD),
                lore);
    }

    private static Material perkIcon(final PerkType perk) {
        return switch (perk) {
            case SPEED -> Material.SUGAR;
            // 2026-12-22 user: original perk-item mapping.
            case FROZEN_BULLETS -> Material.GHAST_TEAR;
            case QUICK_FIRE -> Material.REDSTONE;
            case QUICK_REVIVE -> Material.COOKIE;
            case EXTRA_HEALTH -> Material.GOLD_NUGGET;
            case ULTIMATE -> Material.NETHER_STAR;
            // Map-only Standard30 perks: not shown in the AA Quick Menu, but
            // the switch stays exhaustive.
            case FLAME_BULLETS -> Material.BLAZE_POWDER;
            case EXTRA_WEAPON -> Material.ARROW;
        };
    }

    private ItemStack skillItem(final GamePlayer gp, final SkillType skill, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final boolean equipped = gp.getSkill() == skill;
        final List<Component> extra = new ArrayList<>();
        extra.add(Component.empty());
        extra.add(Component.text(TextLang.pick(lang, "Status: ", "状态："), NamedTextColor.GRAY)
                .append(Component.text(zh ? (equipped ? "已装备" : "未装备")
                                : (equipped ? "Equipped" : "Not equipped"),
                        equipped ? NamedTextColor.GREEN : NamedTextColor.GRAY)));
        extra.add(Component.text(TextLang.pick(lang, "Left-click: ", "左键："), NamedTextColor.AQUA)
                .append(Component.text(zh
                                ? (equipped ? "重新装备（重置冷却）" : "装备到技能槽（快捷栏第 5 格）")
                                : (equipped ? "Re-equip (resets cooldown)"
                                        : "Equip into skill slot (hotbar slot 5)"),
                        NamedTextColor.AQUA)));
        return appendLore(skillItems.create(skill, lang), extra);
    }

    private ItemStack weaponItem(final WeaponType type, final String lang) {
        return appendLore(weaponItems.create(type, lang), List.of(
                Component.empty(),
                Component.text(TextLang.pick(lang,
                        "Left-click: take directly (auto-placed into the matching weapon slot)",
                        "左键：直接拿（自动放入对应武器槽）"), NamedTextColor.GREEN),
                Component.text("ID: " + type.getId(), NamedTextColor.DARK_GRAY)));
    }

    private static ItemStack appendLore(final ItemStack item, final List<Component> extra) {
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        final List<Component> lore = new ArrayList<>();
        final List<Component> existing = meta.lore();
        if (existing != null) {
            lore.addAll(existing);
        }
        lore.addAll(extra);
        // Existing lines come from the weapon/skill factories (already upright);
        // re-applying plain() is harmless and guarantees the appended extras
        // are upright as well.
        meta.lore(ItemLore.plain(lore));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack menuItem(final Material material, final Component name,
                                      final List<Component> lore) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(name);
            if (!lore.isEmpty()) {
                meta.lore(ItemLore.plain(lore));
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }
}
