package io.github.zombiesaa.command;

import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.game.GameManager;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.game.ItemLore;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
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
 *   <li>Left-click a perk: grant it; Extra Health gains one tier (up to 10).</li>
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
    private static final int PERKS_END = PERKS_START + PerkType.values().length;
    private static final int SKILLS_LABEL_SLOT = 6;
    private static final int SKILLS_START = 7;
    private static final int WEAPONS_START = 9;
    private static final int WEAPONS_LABEL_SLOT = 36;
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

    public QuickMenu(final ZombiesAAPlugin plugin, final GameManager game) {
        this.game = game;
        this.weaponItems = new WeaponItemFactory(plugin);
        this.skillItems = new SkillItemFactory(plugin);
        if (PERKS_END > SKILLS_LABEL_SLOT || SKILLS_START + SkillType.values().length > WEAPONS_START
                || WEAPONS_START + WEAPON_ORDER.size() > WEAPONS_LABEL_SLOT
                || CLOSE_SLOT >= MENU_SIZE) {
            throw new IllegalStateException("QuickMenu layout overflow: perks=" + PerkType.values().length
                    + " skills=" + SkillType.values().length + " weapons=" + WEAPON_ORDER.size());
        }
    }

    private static List<WeaponType> weaponDisplayOrder() {
        final List<WeaponType> ordered = new ArrayList<>();
        for (final WeaponFamily family : WeaponFamily.values()) {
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
            send(sender, "用法: /" + label + " [玩家]（留空打开自己的菜单）", NamedTextColor.YELLOW);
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
                send(sender, "控制台需要指定玩家: /zgui <玩家> 或 /zombies gui <玩家>", NamedTextColor.YELLOW);
                return;
            }
            target = player;
        } else {
            target = Bukkit.getPlayerExact(targetName.trim());
            if (target == null) {
                send(sender, "玩家不在线: " + targetName, NamedTextColor.RED);
                return;
            }
        }
        if (!target.hasPermission(ADMIN_PERMISSION)) {
            send(sender, target.getName() + " 没有 " + ADMIN_PERMISSION + " 权限。", NamedTextColor.RED);
            return;
        }
        final GameSession session = game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, "当前没有进行中的对局。先用 /zombies start aa <玩家> 开局。", NamedTextColor.RED);
            return;
        }
        final GamePlayer gp = session.getPlayer(target.getUniqueId());
        if (gp == null) {
            send(sender, target.getName() + " 不在当前对局中。", NamedTextColor.RED);
            return;
        }
        final Inventory menu = Bukkit.createInventory(null, MENU_SIZE,
                Component.text("ZombiesAA 快速获取", NamedTextColor.DARK_PURPLE));
        render(menu, gp);
        openMenus.put(target.getUniqueId(), menu);
        target.openInventory(menu);
        if (!target.equals(sender)) {
            send(sender, "已为 " + target.getName() + " 打开快速获取菜单。", NamedTextColor.GREEN);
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
            send(player, "需要 " + ADMIN_PERMISSION + " 权限。", NamedTextColor.RED);
            return;
        }
        if (slot == CLOSE_SLOT) {
            player.closeInventory();
            return;
        }
        final GameSession session = game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            player.closeInventory();
            send(player, "对局已结束，快速获取菜单已关闭。", NamedTextColor.RED);
            return;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null) {
            player.closeInventory();
            send(player, "你不在当前对局中，快速获取菜单已关闭。", NamedTextColor.RED);
            return;
        }
        handleSlotAction(player, gp, slot, left, right);
        // Re-render only if the menu was not replaced/closed by the action.
        if (menu.equals(openMenus.get(player.getUniqueId()))) {
            render(menu, gp);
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
            final PerkType perk = PerkType.values()[slot - PERKS_START];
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
        final int slot = findWeaponSlot(player, type);
        player.getInventory().setItem(slot, weaponItems.create(type));
        gp.getWeapon(type);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.45f);
        toast(player, "已获得 " + type.getDisplayName() + "（快捷栏第 " + (slot + 1) + " 格）",
                NamedTextColor.GREEN);
    }

    private int findWeaponSlot(final Player player, final WeaponType type) {
        if (type.isMelee()) {
            return HotbarLayout.MELEE_SLOT;
        }
        for (int candidate = HotbarLayout.FIRST_GUN_SLOT;
             candidate <= HotbarLayout.LAST_GUN_SLOT; candidate++) {
            final WeaponType existing = weaponItems.weaponOf(player.getInventory().getItem(candidate));
            if (existing == null || !existing.isFirearm()) {
                return candidate;
            }
        }
        final int held = player.getInventory().getHeldItemSlot();
        final WeaponType heldType = weaponItems.weaponOf(player.getInventory().getItem(held));
        return HotbarLayout.isGunSlot(held) && heldType != null && heldType.isFirearm()
                ? held : HotbarLayout.FIRST_GUN_SLOT;
    }

    private void grantPerk(final Player player, final GamePlayer gp, final PerkType perk) {
        if (perk == PerkType.EXTRA_HEALTH) {
            if (gp.getExtraHealthTier() >= PerkType.MAX_EXTRA_HEALTH_TIER) {
                toast(player, "Extra Health 已是最高阶（" + PerkType.MAX_EXTRA_HEALTH_TIER + "/"
                        + PerkType.MAX_EXTRA_HEALTH_TIER + "）。", NamedTextColor.YELLOW);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
                return;
            }
            gp.grantPerk(perk);
            game.syncPerkEffects(player, gp);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.65f, 1.5f);
            toast(player, "已获得 Extra Health 第 " + gp.getExtraHealthTier() + " 阶（最大生命 "
                    + Math.round(gp.getMaxHealth()) + "）", NamedTextColor.GREEN);
            return;
        }
        if (!gp.grantPerk(perk)) {
            toast(player, "已经拥有 Perk: " + perk.getDisplayName(), NamedTextColor.YELLOW);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            return;
        }
        game.syncPerkEffects(player, gp);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.65f, 1.5f);
        toast(player, "已获得 Perk: " + perk.getDisplayName(), NamedTextColor.GREEN);
    }

    private void removePerk(final Player player, final GamePlayer gp, final PerkType perk) {
        final int oldTier = gp.getExtraHealthTier();
        if (!gp.removePerk(perk)) {
            toast(player, "尚未拥有 Perk: " + perk.getDisplayName(), NamedTextColor.YELLOW);
            return;
        }
        game.syncPerkEffects(player, gp);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f, 0.65f);
        if (perk == PerkType.EXTRA_HEALTH) {
            toast(player, "已移除 Perk: Extra Health（清空 " + oldTier + " 阶）", NamedTextColor.YELLOW);
        } else {
            toast(player, "已移除 Perk: " + perk.getDisplayName(), NamedTextColor.YELLOW);
        }
    }

    private void clearPerks(final Player player, final GamePlayer gp) {
        if (!gp.clearPerks()) {
            toast(player, "当前没有可移除的 Perk。", NamedTextColor.YELLOW);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            return;
        }
        game.syncPerkEffects(player, gp);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f, 0.55f);
        toast(player, "已清除全部 Perk（Extra Health 已清零）。", NamedTextColor.YELLOW);
    }

    private void equipSkill(final Player player, final GamePlayer gp, final SkillType skill) {
        gp.setSkill(skill);
        player.getInventory().setItem(HotbarLayout.SKILL_SLOT, skillItems.create(skill));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.45f);
        toast(player, "已装备技能: " + skill.getDisplayName() + "（快捷栏第 5 格）", NamedTextColor.AQUA);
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
        toast(player, "已补满已拥有的枪械弹药（" + refilled + " 把）。", NamedTextColor.GREEN);
    }

    private void toast(final Player player, final String text, final NamedTextColor color) {
        player.sendActionBar(Component.text(text, color));
        send(player, text, color);
    }

    private static void send(final CommandSender recipient, final String text, final NamedTextColor color) {
        recipient.sendMessage(Component.text("[ZombiesAA] ", NamedTextColor.GOLD)
                .append(Component.text(text, color)));
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    private void render(final Inventory menu, final GamePlayer gp) {
        for (int slot = 0; slot < MENU_SIZE; slot++) {
            menu.setItem(slot, menuItem(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of()));
        }
        menu.setItem(0, menuItem(Material.NETHER_STAR,
                Component.text("Perks · 左键获取 / 右键移除", NamedTextColor.LIGHT_PURPLE),
                List.of(
                        Component.text("左键 Perk：获取；Extra Health 每次 +1 阶。", NamedTextColor.GRAY),
                        Component.text("右键 Perk：移除整个 Perk；Extra Health 清空全部阶数。", NamedTextColor.GRAY),
                        Component.text("免费、立即生效，不消耗金币。", NamedTextColor.DARK_GRAY))));
        for (int i = 0; i < PerkType.values().length; i++) {
            menu.setItem(PERKS_START + i, perkItem(gp, PerkType.values()[i]));
        }
        menu.setItem(SKILLS_LABEL_SLOT, menuItem(Material.NETHER_STAR,
                Component.text("Skills · 左键装备", NamedTextColor.AQUA),
                List.of(
                        Component.text("左键技能：装备到技能槽（快捷栏第 5 格）。", NamedTextColor.GRAY),
                        Component.text("会清空该技能当前冷却。", NamedTextColor.DARK_GRAY))));
        for (int i = 0; i < SkillType.values().length; i++) {
            menu.setItem(SKILLS_START + i, skillItem(gp, SkillType.values()[i]));
        }
        for (int i = 0; i < WEAPON_ORDER.size(); i++) {
            menu.setItem(WEAPONS_START + i, weaponItem(WEAPON_ORDER.get(i)));
        }
        menu.setItem(WEAPONS_LABEL_SLOT, menuItem(Material.NETHER_STAR,
                Component.text("Weapons · 左键直接拿", NamedTextColor.GOLD),
                List.of(
                        Component.text("左键武器：直接放入对应武器槽。", NamedTextColor.GRAY),
                        Component.text("近战 → 第 1 格；枪械 → 第 2–4 格。", NamedTextColor.GRAY),
                        Component.text("枪槽已满时替换当前手持枪，否则替换第 2 格。", NamedTextColor.DARK_GRAY))));
        menu.setItem(REFILL_SLOT, menuItem(Material.ARROW,
                Component.text("补满全部枪械", NamedTextColor.YELLOW),
                List.of(
                        Component.text("左键：补满已拥有枪械的弹匣与备弹。", NamedTextColor.GRAY),
                        Component.text("不消耗金币。", NamedTextColor.DARK_GRAY))));
        menu.setItem(CLEAR_PERKS_SLOT, menuItem(Material.MILK_BUCKET,
                Component.text("清除全部 Perk", NamedTextColor.RED),
                List.of(
                        Component.text("左键：移除全部 Perk，并把 Extra Health 清零。", NamedTextColor.GRAY),
                        Component.text("不可撤销。", NamedTextColor.DARK_GRAY))));
        menu.setItem(CLOSE_SLOT, menuItem(Material.BARRIER,
                Component.text("关闭", NamedTextColor.RED),
                List.of(Component.text("左键：关闭快速获取菜单。", NamedTextColor.GRAY))));
    }

    private static ItemStack perkItem(final GamePlayer gp, final PerkType perk) {
        final int tier = perk == PerkType.EXTRA_HEALTH ? gp.getExtraHealthTier() : 0;
        final boolean owned = gp.hasPerk(perk);
        final boolean maxed = perk == PerkType.EXTRA_HEALTH && tier >= PerkType.MAX_EXTRA_HEALTH_TIER;
        final String status = perk == PerkType.EXTRA_HEALTH
                ? (owned ? "已拥有 · " + tier + "/" + PerkType.MAX_EXTRA_HEALTH_TIER + " 阶"
                        : "未拥有 · 0/" + PerkType.MAX_EXTRA_HEALTH_TIER + " 阶")
                : (owned ? "已拥有" : "未拥有");
        final NamedTextColor statusColor = owned ? NamedTextColor.GREEN : NamedTextColor.GRAY;
        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text("状态: ", NamedTextColor.GRAY)
                .append(Component.text(status, statusColor)));
        lore.add(Component.text(perkDescription(perk), NamedTextColor.GRAY));
        lore.add(Component.empty());
        if (perk == PerkType.EXTRA_HEALTH) {
            lore.add(Component.text("左键: ", NamedTextColor.GREEN)
                    .append(Component.text(maxed ? "已满阶（10/10）" : "获取 / +1 阶 → " + (tier + 1) + "/10",
                            maxed ? NamedTextColor.YELLOW : NamedTextColor.GREEN)));
            lore.add(Component.text("右键: ", NamedTextColor.RED)
                    .append(Component.text("移除整个 Perk（清空全部阶数）", NamedTextColor.RED)));
        } else {
            lore.add(Component.text("左键: ", NamedTextColor.GREEN)
                    .append(Component.text(owned ? "已拥有（再次左键无效）" : "获取此 Perk",
                            owned ? NamedTextColor.GRAY : NamedTextColor.GREEN)));
            lore.add(Component.text("右键: ", NamedTextColor.RED)
                    .append(Component.text("移除整个 Perk", NamedTextColor.RED)));
        }
        return menuItem(perkIcon(perk),
                Component.text(perk.getDisplayName(), owned ? NamedTextColor.GREEN : NamedTextColor.GOLD),
                lore);
    }

    private static Material perkIcon(final PerkType perk) {
        return switch (perk) {
            case SPEED -> Material.SUGAR;
            case FROZEN_BULLETS -> Material.SNOWBALL;
            case QUICK_FIRE -> Material.BLAZE_POWDER;
            case QUICK_REVIVE -> Material.TOTEM_OF_UNDYING;
            case EXTRA_HEALTH -> Material.GLISTERING_MELON_SLICE;
        };
    }

    private static String perkDescription(final PerkType perk) {
        return switch (perk) {
            case SPEED -> "效果：移动速度提升";
            case FROZEN_BULLETS -> "效果：命中使僵尸减速";
            case QUICK_FIRE -> "效果：枪械射速 +25%";
            case QUICK_REVIVE -> "效果：复活时间 1.5s → 0.3s";
            case EXTRA_HEALTH -> "效果：每阶 +4 最大生命（+2 心，最高 10 阶）";
        };
    }

    private ItemStack skillItem(final GamePlayer gp, final SkillType skill) {
        final boolean equipped = gp.getSkill() == skill;
        final List<Component> extra = new ArrayList<>();
        extra.add(Component.empty());
        extra.add(Component.text("状态: ", NamedTextColor.GRAY)
                .append(Component.text(equipped ? "已装备" : "未装备",
                        equipped ? NamedTextColor.GREEN : NamedTextColor.GRAY)));
        extra.add(Component.text("左键: ", NamedTextColor.AQUA)
                .append(Component.text(equipped ? "重新装备（重置冷却）" : "装备到技能槽（快捷栏第 5 格）",
                        NamedTextColor.AQUA)));
        return appendLore(skillItems.create(skill), extra);
    }

    private ItemStack weaponItem(final WeaponType type) {
        return appendLore(weaponItems.create(type), List.of(
                Component.empty(),
                Component.text("左键: 直接拿（自动放入对应武器槽）", NamedTextColor.GREEN),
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
