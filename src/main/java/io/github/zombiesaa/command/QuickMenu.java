package io.github.zombiesaa.command;

import io.github.zombiesaa.components.LuckyChestMachine;
import io.github.zombiesaa.components.PowerUpService;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.LuckyReward;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.UltimatePerkRules;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.core.map.PowerUpPattern;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.SkillAccessRules;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.core.session.WeaponSlotRules;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.platform.ItemLore;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.weapon.WeaponItemFactory;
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
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Admin quick-give / debug container menu opened for a player in an active
 * RUNNING game. It replaces repetitive {@code /zombies debug ...} commands
 * and testing flows:
 *
 * <ul>
 *   <li>The top row is a category tab bar: Weapons, Perks, Power-ups, Armor,
 *       Skills and Utility. Clicking a tab jumps to that category's first
 *       page.</li>
 *   <li>A page holds up to 27 content slots (3 rows × 9 columns). Previous
 *       and next arrows sit at the bottom-left (slot 36) and bottom-right
 *       (slot 44); they turn one flattened page at a time and continue into
 *       the next category after a category's last page.</li>
 *   <li>Weapons: left-click gives that exact form into its matching weapon
 *       slot (melee slot 1, firearms slots 2–4, filtered by the active
 *       map rules and Extra Weapon). The catalog includes all families,
 *       including the map-only Sniper forms.</li>
 *   <li>Perks: left-click grants it (Extra Health / Ultimate gain one tier);
 *       right-click removes the whole perk. The 3-perk cap still opens the
 *       existing replacement picker, and the callback returns to the same
 *       debug-panel page.</li>
 *   <li>Power-ups: left-click applies the selected power-up through the
 *       normal runtime path, with its team-wide effect and feedback.</li>
 *   <li>Armor: left-click sets that exact ladder tier (a debug shortcut, not
 *       a sequential purchase); right-click clears all armor.</li>
 *   <li>Skills: left-click equips into slot 5 and resets cooldown.</li>
 *   <li>Utility collects the common non-item effects: refill firearms, clear
 *       perks, clear armor, unequip skill, reset skill cooldown and add Gold.
 *       Refill / clear-perks / close remain available in the bottom row on
 *       every page.</li>
 * </ul>
 *
 * <p>Every click and drag in the menu is cancelled, so the container is a
 * pure control panel and never becomes an item source. The menu stays open
 * and re-renders its status after each action. The panel always opens for the
 * command executor (who must hold {@code zombies.admin}); the optional player
 * argument is the <em>target</em> whose game state the actions modify, and the
 * target's own permissions are irrelevant. All actions validate that the
 * viewer still holds {@code zombies.admin} and that the target is still an
 * online participant in the current RUNNING session.</p>
 */
public final class QuickMenu implements Listener, CommandExecutor, TabCompleter {
    private static final int MENU_SIZE = 45;
    private static final int CATEGORY_TAB_START = 1;
    private static final int CATEGORY_TAB_COUNT = QuickMenuPages.Category.values().length;
    private static final int PAGE_INFO_SLOT = 8;
    private static final int CONTENT_START = 9;
    private static final int CONTENT_ROWS = 3;
    private static final int PAGE_SIZE = QuickMenuPages.PAGE_SIZE;
    private static final int PREVIOUS_PAGE_SLOT = 36;
    private static final int REFILL_SLOT = 37;
    private static final int OVERCLOCK_SLOT = 38;
    private static final int CLEAR_PERKS_SLOT = 39;
    private static final int CLOSE_SLOT = 40;
    private static final int NEXT_PAGE_SLOT = 44;
    private static final String ADMIN_PERMISSION = "zombies.admin";
    private static final long UTILITY_GOLD_AMOUNT = 1_000L;
    private static final List<WeaponType> WEAPON_ORDER = weaponDisplayOrder();
    private record OverclockPreset(WeaponType type, int level) {
    }

    /** All 3 Overclock tiers (I/II/III) for the 3 core Ultimate firearms appended after Weapons page 2. */
    private static final List<OverclockPreset> OVERCLOCK_WEAPON_PRESETS = List.of(
            new OverclockPreset(WeaponType.ZAPPER_ULTIMATE, 1),
            new OverclockPreset(WeaponType.ZAPPER_ULTIMATE, 2),
            new OverclockPreset(WeaponType.ZAPPER_ULTIMATE, 3),
            new OverclockPreset(WeaponType.GOLD_DIGGER_V, 1),
            new OverclockPreset(WeaponType.GOLD_DIGGER_V, 2),
            new OverclockPreset(WeaponType.GOLD_DIGGER_V, 3),
            new OverclockPreset(WeaponType.RAINBOW_RIFLE_III, 1),
            new OverclockPreset(WeaponType.RAINBOW_RIFLE_III, 2),
            new OverclockPreset(WeaponType.RAINBOW_RIFLE_III, 3));
    private static final QuickMenuPages PAGES = new QuickMenuPages(
            WEAPON_ORDER.size() + OVERCLOCK_WEAPON_PRESETS.size(),
            PerkType.values().length,
            PowerUpType.values().length,
            ArmorTier.values().length,
            SkillType.values().length,
            UtilityAction.values().length,
            QuickMenuPages.PAGE_SIZE);

    private final GameManager game;
    private final WeaponItemFactory weaponItems;
    private final SkillItemFactory skillItems;
    /** Player UUID -> the exact top inventory and current flattened page. */
    private final Map<UUID, MenuState> openMenus = new HashMap<>();

    public QuickMenu(final Plugin plugin, final GameManager game) {
        this.game = game;
        this.weaponItems = new WeaponItemFactory(plugin);
        this.skillItems = new SkillItemFactory(plugin);
        if (CATEGORY_TAB_START + CATEGORY_TAB_COUNT > PAGE_INFO_SLOT
                || PAGE_SIZE != CONTENT_ROWS * 9
                || CONTENT_START + PAGE_SIZE > PREVIOUS_PAGE_SLOT
                || NEXT_PAGE_SLOT != MENU_SIZE - 1
                || PAGES.totalPages() < 1) {
            throw new IllegalStateException("QuickMenu layout overflow: tabs=" + CATEGORY_TAB_COUNT
                    + " pages=" + PAGES.totalPages());
        }
    }

    private static List<WeaponType> weaponDisplayOrder() {
        // Include every current family. AA keeps its 27 forms in the first
        // 27 slots (page 1); the map-only Sniper forms continue on page 2.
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
     * Opens the debug panel for the command executor (never for the target).
     * {@code targetName} selects the online RUNNING participant whose game
     * state the panel modifies and defaults to the executor when omitted. The
     * executor must hold {@code zombies.admin}; the target's own permissions
     * are never checked. A fresh command open starts on the Weapon tab's first
     * page.
     */
    public void open(final CommandSender sender, final String targetName) {
        openAt(sender, targetName, 0);
    }

    private void openAt(final CommandSender sender, final String targetName, final int requestedPage) {
        if (!(sender instanceof Player viewer)) {
            send(sender, NamedTextColor.YELLOW,
                    "The debug panel is opened for the command executor; console should use /zombies debug ... instead.",
                    "调试面板由执行指令的玩家自己打开；控制台请改用 /zombies debug ... 指令。");
            return;
        }
        if (!viewer.hasPermission(ADMIN_PERMISSION)) {
            sendf(viewer, NamedTextColor.RED,
                    "Requires the {0} permission.", "需要 {0} 权限。", ADMIN_PERMISSION);
            return;
        }
        final Player target;
        if (targetName == null || targetName.isBlank()) {
            target = viewer;
        } else {
            target = Bukkit.getPlayerExact(targetName.trim());
            if (target == null) {
                sendf(viewer, NamedTextColor.RED,
                        "Player not online: {0}", "玩家不在线: {0}", targetName);
                return;
            }
        }
        final GameSession session = game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(viewer, NamedTextColor.RED,
                    "There is no running game. Start one first with /zombies start aa <player>.",
                    "当前没有进行中的对局。先用 /zombies start aa <玩家> 开局。");
            return;
        }
        final GamePlayer gp = session.getPlayer(target.getUniqueId());
        if (gp == null) {
            sendf(viewer, NamedTextColor.RED,
                    "{0} is not in the current game.", "{0} 不在当前对局中。", target.getName());
            return;
        }
        final String lang = LocalizedText.lang(viewer);
        final Inventory menu = Bukkit.createInventory(null, MENU_SIZE,
                Component.text(TextLang.pick(lang, "ZombiesAA Debug Panel", "ZombiesAA 调试面板")
                                + " · " + target.getName(),
                        NamedTextColor.DARK_PURPLE));
        final MenuState state = new MenuState(menu, target.getUniqueId(), target.getName(),
                PAGES.clamp(requestedPage));
        render(state, gp, lang);
        openMenus.put(viewer.getUniqueId(), state);
        viewer.openInventory(menu);
        if (!target.equals(viewer)) {
            sendf(viewer, NamedTextColor.GREEN,
                    "Debug panel opened. Target: {0}.",
                    "调试面板已打开，操作目标：{0}。", target.getName());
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
        final MenuState state = openMenus.get(player.getUniqueId());
        if (state == null || !state.inventory.equals(event.getView().getTopInventory())) {
            return;
        }
        final Inventory menu = state.inventory;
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
                    "The game has ended; the debug panel has been closed.",
                    "对局已结束，调试面板已关闭。");
            return;
        }
        final Player target = Bukkit.getPlayer(state.targetId);
        final GamePlayer gp = session.getPlayer(state.targetId);
        if (target == null || !target.isOnline() || gp == null) {
            player.closeInventory();
            send(player, NamedTextColor.RED,
                    "The debug target is no longer in the current game; the debug panel has been closed.",
                    "调试目标已离线或不在当前对局中，调试面板已关闭。");
            return;
        }
        handleSlotAction(player, target, gp, state, slot, left, right, event.isShiftClick());
        // Re-render only if the menu was not replaced/closed by the action.
        if (openMenus.get(player.getUniqueId()) == state) {
            render(state, gp, LocalizedText.lang(player));
        }
        game.refreshHud();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(final InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final MenuState state = openMenus.get(player.getUniqueId());
        if (state != null && state.inventory.equals(event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(final InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            final MenuState state = openMenus.get(player.getUniqueId());
            if (state != null && state.inventory.equals(event.getInventory())) {
                openMenus.remove(player.getUniqueId(), state);
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(final PlayerQuitEvent event) {
        final UUID quitter = event.getPlayer().getUniqueId();
        openMenus.remove(quitter);
        for (final Map.Entry<UUID, MenuState> entry : new ArrayList<>(openMenus.entrySet())) {
            if (!entry.getValue().targetId.equals(quitter)) {
                continue;
            }
            openMenus.remove(entry.getKey());
            final Player viewer = Bukkit.getPlayer(entry.getKey());
            if (viewer != null && viewer.isOnline()) {
                if (entry.getValue().inventory.equals(viewer.getOpenInventory().getTopInventory())) {
                    viewer.closeInventory();
                }
                send(viewer, NamedTextColor.RED,
                        "The debug target left the game; the debug panel has been closed.",
                        "调试目标已离开对局，调试面板已关闭。");
            }
        }
    }

    private void handleSlotAction(final Player viewer, final Player target, final GamePlayer gp,
                                  final MenuState state,
                                  final int slot, final boolean left, final boolean right,
                                  final boolean shift) {
        if (slot == PREVIOUS_PAGE_SLOT) {
            if (left) {
                stepPage(viewer, state, -1);
            }
            return;
        }
        if (slot == NEXT_PAGE_SLOT) {
            if (left) {
                stepPage(viewer, state, 1);
            }
            return;
        }
        if (slot >= CATEGORY_TAB_START && slot < CATEGORY_TAB_START + CATEGORY_TAB_COUNT) {
            if (left) {
                selectCategory(viewer, state,
                        QuickMenuPages.Category.values()[slot - CATEGORY_TAB_START]);
            }
            return;
        }
        if (slot == REFILL_SLOT && left) {
            refillFirearms(viewer, gp);
            return;
        }
        if (slot == OVERCLOCK_SLOT) {
            if (left) {
                overclockHeldWeapon(viewer, target, gp, false);
            } else if (right) {
                overclockHeldWeapon(viewer, target, gp, true);
            }
            return;
        }
        if (slot == CLEAR_PERKS_SLOT && left) {
            clearPerks(viewer, target, gp);
            return;
        }
        if (slot < CONTENT_START || slot >= CONTENT_START + PAGE_SIZE) {
            return;
        }
        final QuickMenuPages.Category category = PAGES.categoryAt(state.page);
        final int index = PAGES.itemOffset(state.page) + (slot - CONTENT_START);
        if (index >= PAGES.itemCount(category)) {
            return;
        }
        switch (category) {
            case WEAPONS -> {
                if (left) {
                    if (index < WEAPON_ORDER.size()) {
                        giveWeapon(viewer, target, gp, WEAPON_ORDER.get(index), 0);
                    } else {
                        final int ocIdx = index - WEAPON_ORDER.size();
                        if (ocIdx >= 0 && ocIdx < OVERCLOCK_WEAPON_PRESETS.size()) {
                            final OverclockPreset preset = OVERCLOCK_WEAPON_PRESETS.get(ocIdx);
                            giveWeapon(viewer, target, gp, preset.type(), preset.level());
                        }
                    }
                }
            }
            case PERKS -> {
                final PerkType perk = PerkType.values()[index];
                if (left) {
                    grantPerk(viewer, target, gp, perk, state.page);
                } else if (right) {
                    removePerk(viewer, target, gp, perk);
                }
            }
            case POWER_UPS -> {
                if (left) {
                    applyPowerUp(viewer, target, PowerUpType.values()[index]);
                }
            }
            case ARMOR -> {
                final ArmorTier tier = ArmorTier.values()[index];
                if (left) {
                    setArmor(viewer, target, gp, tier);
                } else if (right) {
                    clearArmor(viewer, target, gp);
                }
            }
            case SKILLS -> {
                if (left) {
                    equipSkill(viewer, target, gp, SkillType.values()[index]);
                }
            }
            case UTILITY -> {
                if (left) {
                    handleUtility(viewer, target, gp, UtilityAction.values()[index]);
                }
            }
            case RNG -> handleRngSlot(viewer, gp, index, left, right, shift);
            default -> {
            }
        }
    }

    private void stepPage(final Player player, final MenuState state, final int delta) {
        final int target = delta < 0 ? PAGES.previous(state.page) : PAGES.next(state.page);
        if (target == state.page) {
            return;
        }
        state.page = target;
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, delta < 0 ? 0.95f : 1.2f);
    }

    private void selectCategory(final Player player, final MenuState state,
                                final QuickMenuPages.Category category) {
        final int target = PAGES.firstPage(category);
        if (target == state.page) {
            return;
        }
        state.page = target;
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.2f);
    }

    private void handleUtility(final Player viewer, final Player target, final GamePlayer gp,
                               final UtilityAction action) {
        switch (action) {
            case REFILL -> refillFirearms(viewer, gp);
            case CLEAR_PERKS -> clearPerks(viewer, target, gp);
            case CLEAR_ARMOR -> clearArmor(viewer, target, gp);
            case CLEAR_SKILL -> clearSkill(viewer, target, gp);
            case RESET_SKILL_COOLDOWN -> resetSkillCooldown(viewer, target, gp);
            case ADD_GOLD -> addGold(viewer, gp);
            case INFINITE_AMMO -> toggleInfiniteAmmo(viewer, gp);
            case FIREARM_NO_COOLDOWN -> toggleFirearmNoCooldown(viewer, gp);
            case SKILL_NO_COOLDOWN -> toggleSkillNoCooldown(viewer, gp);
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------
    // Actions (same state paths as the debug commands)
    // ------------------------------------------------------------------

    private void giveWeapon(final Player player, final Player target, final GamePlayer gp,
                            final WeaponType type, final int overclockLevel) {
        final int slot = findWeaponSlot(target, gp, type);
        final String lang = LocalizedText.lang(player);
        final WeaponState ws = gp.getWeaponForSlot(slot, type);
        final int clampedOc = Math.max(0, Math.min(WeaponState.MAX_OVERCLOCK_LEVEL, overclockLevel));
        if (ws != null) {
            ws.setOverclockLevel(clampedOc);
        }
        target.getInventory().setItem(slot, weaponItems.create(type, LocalizedText.lang(target), clampedOc));
        gp.rememberWeaponForm(type);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.45f);
        final String ocTag = clampedOc > 0 ? " [OC " + clampedOc + "]" : "";
        toast(player, NamedTextColor.GREEN,
                "Gave " + TextNames.weapon(type, TextLang.EN) + ocTag + " to " + target.getName()
                        + " (hotbar slot " + (slot + 1) + ").",
                "已给予 " + target.getName() + " " + TextNames.weapon(type, lang) + ocTag
                        + "（快捷栏第 " + (slot + 1) + " 格）");
    }

    private int findWeaponSlot(final Player target, final GamePlayer gp, final WeaponType type) {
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
            final WeaponType existing = weaponItems.weaponOf(target.getInventory().getItem(slot));
            gunSlots.add(existing != null && existing.isFirearm() ? existing : null);
        }
        final int chosen = WeaponSlotRules.chooseGunSlot(gunSlots,
                target.getInventory().getHeldItemSlot(), mapRules, hasExtraWeapon);
        return chosen >= 0 ? chosen : HotbarLayout.FIRST_GUN_SLOT;
    }

    private void grantPerk(final Player player, final Player target, final GamePlayer gp,
                           final PerkType perk, final int returnPage) {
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
                game.syncPerkEffects(target, gp);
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
            if (!gp.hasHiddenPerk() && !perk.isTiered() && gp.grantHiddenPerk(perk)) {
                game.syncPerkEffects(target, gp);
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.65f, 1.5f);
                toast(player, NamedTextColor.LIGHT_PURPLE,
                        "Granted " + TextNames.perk(perk, TextLang.EN) + " into 4th Hidden Perk slot.",
                        "已将" + TextNames.perk(perk, lang) + "赋予第 4 隐藏 Perk 槽。");
                return;
            }
            // The debug panel is free, but it still enforces the same 3-perk
            // cap once the 4th hidden slot is already filled: choose one of the
            // currently owned visible perks to replace.
            game.m4Runtime().openFreePerkReplacementMenu(player, gp, perk,
                    () -> openAt(player, target.getName(), returnPage));
            return;
        }
        if (!gp.grantPerk(perk)) {
            toast(player, NamedTextColor.YELLOW,
                    "Could not obtain perk: " + TextNames.perk(perk, TextLang.EN),
                    "无法获得增益：" + TextNames.perk(perk, lang));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            return;
        }
        game.syncPerkEffects(target, gp);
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

    private void removePerk(final Player player, final Player target, final GamePlayer gp,
                            final PerkType perk) {
        final String lang = LocalizedText.lang(player);
        final int oldTier = gp.getPerkTier(perk);
        if (!gp.removePerk(perk)) {
            toast(player, NamedTextColor.YELLOW,
                    "Does not own perk: " + TextNames.perk(perk, TextLang.EN),
                    "尚未拥有增益：" + TextNames.perk(perk, lang));
            return;
        }
        game.syncPerkEffects(target, gp);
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

    private void clearPerks(final Player player, final Player target, final GamePlayer gp) {
        if (!gp.clearPerks()) {
            toast(player, NamedTextColor.YELLOW,
                    "There are no perks to remove.", "当前没有可移除的增益。");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            return;
        }
        game.syncPerkEffects(target, gp);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f, 0.55f);
        toast(player, NamedTextColor.YELLOW,
                "Cleared all perks (tiered perks reset to 0).",
                "已清除全部增益（分阶增益已清零）。");
    }

    private void equipSkill(final Player player, final Player target, final GamePlayer gp,
                            final SkillType skill) {
        final String lang = LocalizedText.lang(player);
        gp.setSkill(skill);
        target.getInventory().setItem(HotbarLayout.SKILL_SLOT,
                skillItems.create(skill, LocalizedText.lang(target)));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.45f);
        toast(player, NamedTextColor.AQUA,
                "Gave skill " + TextNames.skill(skill, TextLang.EN) + " to " + target.getName()
                        + " (hotbar slot 5).",
                "已为 " + target.getName() + " 装备技能：" + TextNames.skill(skill, lang)
                        + "（快捷栏第 5 格）");
    }

    private void clearSkill(final Player player, final Player target, final GamePlayer gp) {
        final String lang = LocalizedText.lang(player);
        if (gp.getSkill() == null) {
            toast(player, NamedTextColor.YELLOW,
                    "No skill is currently equipped.", "当前没有已装备的技能。");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            return;
        }
        gp.setSkill(null);
        target.getInventory().setItem(HotbarLayout.SKILL_SLOT,
                HotbarPlaceholders.skillSlot(LocalizedText.lang(target)));
        game.refreshHud();
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f, 0.6f);
        toast(player, NamedTextColor.YELLOW,
                "Unequipped " + target.getName() + "'s current skill.",
                "已卸下 " + target.getName() + " 的当前技能。");
    }

    private void resetSkillCooldown(final Player player, final Player target,
                                    final GamePlayer gp) {
        final String lang = LocalizedText.lang(player);
        final SkillType skill = gp.getSkill();
        if (skill == null) {
            toast(player, NamedTextColor.YELLOW,
                    "No skill is currently equipped.", "当前没有已装备的技能。");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            return;
        }
        gp.setSkill(skill);
        target.getInventory().setItem(HotbarLayout.SKILL_SLOT,
                skillItems.create(skill, LocalizedText.lang(target)));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.6f);
        toast(player, NamedTextColor.AQUA,
                "Skill cooldown reset: " + TextNames.skill(skill, TextLang.EN),
                "已重置技能冷却：" + TextNames.skill(skill, lang));
    }

    private void refillFirearms(final Player player, final GamePlayer gp) {
        final int refilled = refillOwnedFirearms(gp);
        player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_END, 0.75f, 1.3f);
        toast(player, NamedTextColor.GREEN,
                "Refilled ammo for all owned firearms (" + refilled + ").",
                "已补满已拥有的枪械弹药（" + refilled + " 把）。");
    }

    private ItemStack overclockButton(final Player target, final GamePlayer gp, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final WeaponType held = target == null ? null
                : weaponItems.weaponOf(target.getInventory().getItemInMainHand());
        final int heldSlot = target == null ? -1 : target.getInventory().getHeldItemSlot();
        final WeaponState state = (gp != null && held != null) ? gp.getWeaponForSlot(heldSlot, held) : null;
        final int ocLevel = state == null ? 0 : state.getOverclockLevel();
        final boolean isMaxUlt = held != null && held.nextUpgrade() == null && held.getUpgradeLevel() > 0;
        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text(
                zh ? "调试菜单：随时可用（实机为 AA RIP R106+ 解锁）"
                        : "Debug menu: always available (in-game: AA RIP R106+)",
                NamedTextColor.GREEN));
        lore.add(Component.text(
                zh ? "每阶效果：伤害 +15%，弹匣与备弹上限 +20%（最高 III 阶）"
                        : "Per tier: +15% DMG, +20% Mag & Reserve (max III)",
                NamedTextColor.LIGHT_PURPLE));
        lore.add(Component.text(
                zh ? "终极机器费用：10,000 / 20,000 / 35,000 G"
                        : "Ultimate Machine cost: 10,000 / 20,000 / 35,000 G",
                NamedTextColor.GOLD));
        if (held != null) {
            lore.add(Component.text(
                    (zh ? "主手武器：" : "Held weapon: ") + TextNames.weapon(held, lang)
                            + (isMaxUlt ? " [OC " + ocLevel + "/3]"
                                    : (zh ? "（需先升至满阶终极）" : " (upgrade to max Ultimate first)")),
                    isMaxUlt ? NamedTextColor.AQUA : NamedTextColor.YELLOW));
        } else {
            lore.add(Component.text(zh ? "主手武器：无" : "Held weapon: None", NamedTextColor.GRAY));
        }
        lore.add(Component.empty());
        lore.add(Component.text(
                zh ? "左键：为主手满阶武器 +1 超限"
                        : "Left-click: +1 Overclock to held max weapon",
                NamedTextColor.GREEN));
        lore.add(Component.text(
                zh ? "右键：重置主手武器超限等级为 0"
                        : "Right-click: reset held weapon Overclock to 0",
                NamedTextColor.YELLOW));
        final ItemStack icon = menuItem(Material.AMETHYST_CLUSTER,
                Component.text(zh ? "超限强化 (Overclock)" : "Overclock Upgrade", NamedTextColor.LIGHT_PURPLE),
                lore);
        final ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private void overclockHeldWeapon(final Player viewer, final Player target, final GamePlayer gp,
                                     final boolean resetToZero) {
        final GameSession session = game.currentSession();
        if (session == null || target == null || gp == null) {
            return;
        }
        final WeaponType held = weaponItems.weaponOf(target.getInventory().getItemInMainHand());
        if (held == null) {
            toast(viewer, NamedTextColor.RED,
                    "Target must hold a max-tier Ultimate weapon.",
                    "目标玩家需手持满阶终极武器。");
            return;
        }
        final int heldSlot = target.getInventory().getHeldItemSlot();
        if (resetToZero) {
            final WeaponState ws = gp.getWeaponForSlot(heldSlot, held);
            if (ws != null) {
                ws.setOverclockLevel(0);
                target.getInventory().setItem(heldSlot,
                        weaponItems.create(held, LocalizedText.lang(target), 0));
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 0.7f);
                toast(viewer, NamedTextColor.YELLOW,
                        "Reset Overclock on " + TextNames.weapon(held, LocalizedText.lang(viewer)) + " to 0.",
                        "已将 " + TextNames.weapon(held, LocalizedText.lang(viewer)) + " 的超限等级重置为 0。");
                game.refreshHud();
            }
            return;
        }
        final GameSession.OverclockResult res = session.tryOverclockWeapon(gp.getUuid(), heldSlot, held, true);
        switch (res.outcome()) {
            case OVERCLOCKED -> {
                final String targetLang = LocalizedText.lang(target);
                target.getInventory().setItem(target.getInventory().getHeldItemSlot(),
                        weaponItems.create(held, targetLang, res.newLevel()));
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.85f, 1.25f);
                toast(viewer, NamedTextColor.LIGHT_PURPLE,
                        "Overclocked " + TextNames.weapon(held, LocalizedText.lang(viewer))
                                + " to Tier " + res.newLevel() + "/3!",
                        "已将 " + TextNames.weapon(held, LocalizedText.lang(viewer))
                                + " 超限强化至 " + res.newLevel() + "/3 阶！");
                game.refreshHud();
            }
            case NOT_MAX_ULTIMATE -> toast(viewer, NamedTextColor.YELLOW,
                    "Weapon must be upgraded to max Ultimate tier first.",
                    "该武器需先升至满阶终极形态才能超限强化。");
            case MAX_OVERCLOCK -> toast(viewer, NamedTextColor.YELLOW,
                    "Weapon is already at max Overclock (III/III).",
                    "该武器已达到最高超限强化（III/III）。");
            default -> toast(viewer, NamedTextColor.RED,
                    "Unable to overclock this weapon.",
                    "无法对该武器进行超限强化。");
        }
    }

    private static int refillOwnedFirearms(final GamePlayer gp) {
        int refilled = 0;
        for (final WeaponState state : gp.getOwnedWeaponStates()) {
            if (!state.getType().isMelee()) {
                state.refill();
                refilled++;
            }
        }
        return refilled;
    }

    private void toggleInfiniteAmmo(final Player player, final GamePlayer gp) {
        final boolean enabled = !gp.isInfiniteAmmoMode();
        gp.setInfiniteAmmoMode(enabled);
        if (enabled) {
            refillOwnedFirearms(gp);
            game.refreshHud();
        }
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f,
                enabled ? 1.5f : 0.55f);
        toast(player, enabled ? NamedTextColor.GREEN : NamedTextColor.YELLOW,
                "Infinite ammo mode: " + (enabled ? "ON" : "OFF"),
                "无限弹药模式：" + (enabled ? "开启" : "关闭"));
    }

    private void toggleFirearmNoCooldown(final Player player, final GamePlayer gp) {
        final boolean enabled = !gp.isFirearmNoCooldownMode();
        gp.setFirearmNoCooldownMode(enabled);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f,
                enabled ? 1.5f : 0.55f);
        toast(player, enabled ? NamedTextColor.GREEN : NamedTextColor.YELLOW,
                "Firearm no-cooldown mode: " + (enabled ? "ON" : "OFF"),
                "枪械无CD模式：" + (enabled ? "开启" : "关闭"));
    }

    private void toggleSkillNoCooldown(final Player player, final GamePlayer gp) {
        final boolean enabled = !gp.isSkillNoCooldownMode();
        gp.setSkillNoCooldownMode(enabled);
        game.refreshHud();
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f,
                enabled ? 1.5f : 0.55f);
        toast(player, enabled ? NamedTextColor.AQUA : NamedTextColor.YELLOW,
                "Skill no-cooldown mode: " + (enabled ? "ON (1s guard)" : "OFF"),
                "技能无CD模式：" + (enabled ? "开启（1 秒间隔保护）" : "关闭"));
    }

    private void setArmor(final Player player, final Player target, final GamePlayer gp,
                          final ArmorTier tier) {
        final String lang = LocalizedText.lang(player);
        gp.setArmorTier(tier);
        game.m4Runtime().applyArmor(target, gp);
        game.refreshHud();
        player.playSound(player.getLocation(), armorEquipSound(tier), 0.75f, 1.0f);
        toast(player, NamedTextColor.GREEN,
                "Armor of " + target.getName() + " set to " + TextNames.armor(tier, TextLang.EN) + " (tier "
                        + tier.getOrder() + "/" + ArmorTier.values().length + ").",
                "已将 " + target.getName() + " 的护甲设为" + TextNames.armor(tier, lang) + "（第 "
                        + tier.getOrder() + "/" + ArmorTier.values().length + " 阶）。");
    }

    private void clearArmor(final Player player, final Player target, final GamePlayer gp) {
        gp.setArmorTier(null);
        target.getInventory().setHelmet(null);
        target.getInventory().setChestplate(null);
        target.getInventory().setLeggings(null);
        target.getInventory().setBoots(null);
        game.refreshHud();
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f, 0.6f);
        toast(player, NamedTextColor.YELLOW,
                "Cleared all armor and reset the armor tier.",
                "已清除全部护甲并清空护甲阶位。");
    }

    private void addGold(final Player player, final GamePlayer gp) {
        final String lang = LocalizedText.lang(player);
        gp.addGold(UTILITY_GOLD_AMOUNT);
        game.refreshHud();
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.65f, 1.3f);
        toast(player, NamedTextColor.GOLD,
                "Added " + UTILITY_GOLD_AMOUNT + " Gold (now " + gp.getGold() + ").",
                "已增加 " + UTILITY_GOLD_AMOUNT + " 金币（当前 " + gp.getGold() + "）。");
    }

    private void applyPowerUp(final Player player, final Player target, final PowerUpType type) {
        final String lang = LocalizedText.lang(player);
        final boolean applied = game.m4Runtime().applyPowerUp(target, type, "debug panel");
        if (applied) {
            toast(player, NamedTextColor.GREEN,
                    "Applied power-up: " + TextNames.powerUp(type, TextLang.EN),
                    "已施加道具：" + TextNames.powerUp(type, lang));
        } else {
            toast(player, NamedTextColor.YELLOW,
                    "Could not apply power-up: " + TextNames.powerUp(type, TextLang.EN),
                    "无法施加道具：" + TextNames.powerUp(type, lang));
        }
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

    private void render(final MenuState state, final GamePlayer gp, final String lang) {
        final Inventory menu = state.inventory;
        state.page = PAGES.clamp(state.page);
        final int page = state.page;
        final ItemStack fillerPane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        io.github.zombiesaa.runtime.GameSettingsMenu.hideTooltip(fillerPane);
        for (int slot = 0; slot < MENU_SIZE; slot++) {
            menu.setItem(slot, fillerPane.clone());
        }
        final QuickMenuPages.Category current = PAGES.categoryAt(page);
        for (final QuickMenuPages.Category category : QuickMenuPages.Category.values()) {
            menu.setItem(CATEGORY_TAB_START + category.ordinal(),
                    categoryTabItem(category, category == current, lang));
        }
        menu.setItem(PAGE_INFO_SLOT, pageInfoItem(page, gp, lang, state.targetName));
        final int start = PAGES.itemOffset(page);
        final int end = Math.min(PAGES.itemCount(current), start + PAGE_SIZE);
        for (int index = start; index < end; index++) {
            final ItemStack item = contentItem(current, index, gp, lang);
            if (item != null) {
                menu.setItem(CONTENT_START + (index - start), item);
            }
        }
        menu.setItem(PREVIOUS_PAGE_SLOT, pageArrowItem(false, PAGES.hasPrevious(page), lang));
        menu.setItem(REFILL_SLOT, refillButton(lang));
        menu.setItem(OVERCLOCK_SLOT, overclockButton(Bukkit.getPlayer(state.targetId), gp, lang));
        menu.setItem(CLEAR_PERKS_SLOT, clearPerksButton(lang));
        menu.setItem(CLOSE_SLOT, closeButton(lang));
        menu.setItem(NEXT_PAGE_SLOT, pageArrowItem(true, PAGES.hasNext(page), lang));
    }

    private ItemStack contentItem(final QuickMenuPages.Category category, final int index,
                                  final GamePlayer gp, final String lang) {
        return switch (category) {
            case WEAPONS -> {
                if (index < WEAPON_ORDER.size()) {
                    yield weaponItem(WEAPON_ORDER.get(index), lang, 0);
                }
                final OverclockPreset preset = OVERCLOCK_WEAPON_PRESETS.get(index - WEAPON_ORDER.size());
                yield weaponItem(preset.type(), lang, preset.level());
            }
            case PERKS -> {
                final GameSession current = game.currentSession();
                yield perkItem(gp, PerkType.values()[index],
                        current == null ? 1 : current.getEffectivePlayerCount(), lang);
            }
            case POWER_UPS -> powerUpItem(PowerUpType.values()[index], lang);
            case ARMOR -> armorItem(gp, ArmorTier.values()[index], lang);
            case SKILLS -> skillItem(gp, SkillType.values()[index], lang);
            case UTILITY -> utilityItem(UtilityAction.values()[index], gp, lang);
            case RNG -> rngItem(index, gp, lang);
        };
    }

    private static ItemStack categoryTabItem(final QuickMenuPages.Category category,
                                             final boolean active, final String lang) {
        final String name = categoryName(category, lang);
        final ItemStack item = menuItem(categoryIcon(category),
                Component.text(active ? "> " + name : name,
                        active ? NamedTextColor.YELLOW : NamedTextColor.GRAY),
                List.of(
                        Component.text(TextLang.pick(lang, active ? "Current category" : "Click to switch category",
                                active ? "当前分类" : "点击切换到此分类"),
                                active ? NamedTextColor.AQUA : NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang,
                                "Tabs jump to page 1 of that category.",
                                "点击后会跳到该分类的第 1 页。"), NamedTextColor.DARK_GRAY)));
        if (active) {
            final ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.setEnchantmentGlintOverride(Boolean.TRUE);
                item.setItemMeta(meta);
            }
        }
        return item;
    }

    private static ItemStack pageInfoItem(final int page, final GamePlayer gp, final String lang,
                                          final String targetName) {
        final QuickMenuPages.Category category = PAGES.categoryAt(page);
        final int localPage = PAGES.pageWithinCategory(page) + 1;
        final int categoryPages = PAGES.pagesInCategory(category);
        final String title = TextLang.isChinese(lang)
                ? "第 " + (page + 1) + "/" + PAGES.totalPages() + " 页 · "
                        + categoryName(category, lang) + " " + localPage + "/" + categoryPages
                : "Page " + (page + 1) + "/" + PAGES.totalPages() + " · "
                        + categoryName(category, lang) + " " + localPage + "/" + categoryPages;
        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text(TextLang.pick(lang,
                "Bottom-left arrow: previous page", "左下角箭头：上一页"),
                PAGES.hasPrevious(page) ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        lore.add(Component.text(TextLang.pick(lang,
                "Bottom-right arrow: next page", "右下角箭头：下一页"),
                PAGES.hasNext(page) ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        lore.add(Component.text(TextLang.pick(lang,
                "Click a top tab to jump directly to that category.",
                "点击顶部分类标签可直接切换到该分类。"), NamedTextColor.GRAY));
        lore.add(Component.text(TextLang.pick(lang, "Target: ", "操作目标：") + targetName,
                NamedTextColor.LIGHT_PURPLE));
        lore.add(Component.text(TextLang.pick(lang, "Current Gold: ", "当前金币：")
                + gp.getGold(), NamedTextColor.GOLD));
        return menuItem(Material.BOOK, Component.text(title, NamedTextColor.YELLOW), lore);
    }

    private static ItemStack pageArrowItem(final boolean next, final boolean enabled, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final String base = next ? (zh ? "下一页" : "Next page") : (zh ? "上一页" : "Previous page");
        final String suffix = enabled ? "" : (next ? (zh ? "（已到最后一页）" : " (last page)")
                : (zh ? "（已到第一页）" : " (first page)"));
        final NamedTextColor color = enabled ? NamedTextColor.YELLOW : NamedTextColor.DARK_GRAY;
        final List<Component> lore = new ArrayList<>();
        if (enabled) {
            lore.add(Component.text(next
                            ? (zh ? "左键：翻到下一页（翻完当前分类会继续进入下一个分类）。"
                                    : "Left-click: next page (continues into the next category if needed).")
                            : (zh ? "左键：翻到上一页（可返回上一个分类的末页）。"
                                    : "Left-click: previous page (can cross into the previous category)."),
                    NamedTextColor.GREEN));
        } else {
            lore.add(Component.text(next
                            ? (zh ? "已到最后一页。" : "Already at the last page.")
                            : (zh ? "已到第一页。" : "Already at the first page."),
                    NamedTextColor.GRAY));
        }
        return menuItem(Material.ARROW, Component.text(base + suffix, color), lore);
    }

    private static ItemStack refillButton(final String lang) {
        return menuItem(Material.CROSSBOW,
                Component.text(TextLang.pick(lang, "Refill all firearms", "补满全部枪械"),
                        NamedTextColor.YELLOW),
                List.of(
                        Component.text(TextLang.pick(lang,
                                "Left-click: refill magazine and reserve of every owned firearm.",
                                "左键：补满已拥有枪械的弹匣与备弹。"), NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang, "No Gold cost.", "不消耗金币。"),
                                NamedTextColor.DARK_GRAY)));
    }

    private static ItemStack clearPerksButton(final String lang) {
        return menuItem(Material.MILK_BUCKET,
                Component.text(TextLang.pick(lang, "Clear all perks", "清除全部增益"),
                        NamedTextColor.RED),
                List.of(
                        Component.text(TextLang.pick(lang,
                                "Left-click: remove all perks and reset Extra Health.",
                                "左键：移除全部增益，并把额外生命清零。"), NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang, "Cannot be undone.", "不可撤销。"),
                                NamedTextColor.DARK_GRAY)));
    }

    private static ItemStack closeButton(final String lang) {
        return menuItem(Material.BARRIER,
                Component.text(TextLang.pick(lang, "Close", "关闭"), NamedTextColor.RED),
                List.of(Component.text(TextLang.pick(lang,
                        "Left-click: close the debug panel.",
                        "左键：关闭调试面板。"), NamedTextColor.GRAY)));
    }

    private static String categoryName(final QuickMenuPages.Category category, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        return switch (category) {
            case WEAPONS -> zh ? "武器" : "Weapons";
            case PERKS -> zh ? "增益" : "Perks";
            case POWER_UPS -> zh ? "道具" : "Power-ups";
            case ARMOR -> zh ? "盔甲" : "Armor";
            case SKILLS -> zh ? "技能" : "Skills";
            case UTILITY -> zh ? "其他效果" : "Utility";
            case RNG -> zh ? "RNG 与幸运" : "RNG & Luck";
        };
    }

    private static Material categoryIcon(final QuickMenuPages.Category category) {
        return switch (category) {
            case WEAPONS -> Material.IRON_SWORD;
            case PERKS -> Material.NETHER_STAR;
            case POWER_UPS -> Material.BEACON;
            case ARMOR -> Material.DIAMOND_CHESTPLATE;
            case SKILLS -> Material.BLAZE_ROD;
            case UTILITY -> Material.COMPARATOR;
            case RNG -> Material.RABBIT_FOOT;
        };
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
        if (!perk.isAlienArcadium()) {
            lore.add(Component.text(TextLang.pick(lang, "Map-only perk", "地图专属增益"),
                    NamedTextColor.DARK_GRAY));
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
            case FLAME_BULLETS -> Material.BLAZE_POWDER;
            case EXTRA_WEAPON -> Material.ARROW;
            case CONVERGENT_ARMS -> Material.AMETHYST_CLUSTER;
        };
    }

    private ItemStack powerUpItem(final PowerUpType type, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final GameSession session = game.currentSession();
        final long now = System.currentTimeMillis();
        final List<Component> lore = new ArrayList<>();
        if (type.isTimed()) {
            final long remaining = session == null ? 0L : session.getPowerUpRemainingMillis(type, now);
            final String seconds = String.format(Locale.ROOT, "%.1f", remaining / 1000.0);
            lore.add(Component.text(remaining > 0L
                            ? (zh ? "生效中：剩余 " + seconds + " 秒" : "Active: " + seconds + "s left")
                            : TextLang.pick(lang, "Not active", "未生效"),
                    remaining > 0L ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        } else if (type == PowerUpType.BONUS_GOLD) {
            final boolean used = session != null && session.hasUsedBonusGold();
            lore.add(Component.text(used
                            ? TextLang.pick(lang, "Already used this game", "本局已使用")
                            : TextLang.pick(lang, "Available this game", "本局可用"),
                    used ? NamedTextColor.RED : NamedTextColor.GREEN));
        } else {
            lore.add(Component.text(TextLang.pick(lang, "Instant team effect", "全队立即生效"),
                    NamedTextColor.AQUA));
        }
        lore.add(Component.text(powerUpDescription(type, zh), NamedTextColor.GRAY));
        lore.add(Component.empty());
        lore.add(Component.text(TextLang.pick(lang,
                "Left-click: apply this power-up to the whole team",
                "左键：对全队施加此道具效果"), NamedTextColor.GREEN));
        lore.add(Component.text("ID: " + type.getId(), NamedTextColor.DARK_GRAY));
        return menuItem(powerUpIcon(type),
                Component.text(TextNames.powerUp(type, lang), powerUpColor(type)), lore);
    }

    private static Material powerUpIcon(final PowerUpType type) {
        return switch (type.dropModel()) {
            case SUNFLOWER -> Material.SUNFLOWER;
            case ARROW -> Material.ARROW;
            case GOLD_BLOCK -> Material.GOLD_BLOCK;
            case ENDER_CHEST -> Material.ENDER_CHEST;
            case PLAYER_HEAD -> Material.PLAYER_HEAD;
        };
    }

    private static NamedTextColor powerUpColor(final PowerUpType type) {
        return switch (type.themedColorCode()) {
            case 'c' -> NamedTextColor.RED;
            case '9' -> NamedTextColor.BLUE;
            case '6' -> NamedTextColor.GOLD;
            case '5' -> NamedTextColor.DARK_PURPLE;
            default -> NamedTextColor.WHITE;
        };
    }

    private static String powerUpDescription(final PowerUpType type, final boolean zh) {
        return switch (type) {
            case INSTA_KILL -> zh
                    ? "全队 10 秒内获得瞬间击杀效果。"
                    : "Team-wide Insta Kill for 10 seconds.";
            case MAX_AMMO -> zh
                    ? "全队已拥有枪械的弹匣与备弹立即补满。"
                    : "Immediately refills magazines and reserve ammo for every owned firearm on the team.";
            case DOUBLE_GOLD -> zh
                    ? "全队 30 秒内所有金币收入翻倍。"
                    : "Team-wide double Gold income for 30 seconds.";
            case SHOPPING_SPREE -> zh
                    ? "全队 20 秒内幸运箱费用降至最多 100 金币。"
                    : "Team-wide Lucky Chest cost drops to at most 100 Gold for 20 seconds.";
            case CARPENTER -> zh
                    ? "修复全部木窗，并给全队每人 200 金币（受双倍金钱影响）。"
                    : "Repairs all windows and gives every team member 200 Gold (affected by Double Gold).";
            case BONUS_GOLD -> zh
                    ? "给全队每人 500 金币（受双倍金钱影响）；每局只能触发一次。"
                    : "Gives every team member 500 Gold (affected by Double Gold); once per game.";
        };
    }

    private static ItemStack armorItem(final GamePlayer gp, final ArmorTier tier, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final ArmorTier current = gp.getArmorTier();
        final boolean selected = current == tier;
        final String currentText = current == null
                ? (zh ? "无" : "None")
                : TextNames.armor(current, lang);
        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text(zh ? "当前护甲：" : "Current armor: ", NamedTextColor.GRAY)
                .append(Component.text(currentText, current == null ? NamedTextColor.GRAY : NamedTextColor.GREEN)));
        lore.add(Component.text(zh
                        ? "阶梯位置：" + tier.getOrder() + "/" + ArmorTier.values().length
                        : "Ladder tier: " + tier.getOrder() + "/" + ArmorTier.values().length,
                NamedTextColor.GRAY));
        lore.add(Component.text(armorDescription(tier, zh), NamedTextColor.GRAY));
        lore.add(Component.empty());
        if (selected) {
            lore.add(Component.text(TextLang.pick(lang,
                    "Left-click: already current (re-equip)",
                    "左键：已是当前护甲（重新装备）"), NamedTextColor.GRAY));
        } else {
            lore.add(Component.text(TextLang.pick(lang,
                    "Left-click: set this exact armor tier (debug shortcut)",
                    "左键：直接设为该阶护甲（调试快捷方式）"), NamedTextColor.GREEN));
        }
        lore.add(Component.text(TextLang.pick(lang,
                "Right-click: clear all armor", "右键：清除全部护甲"), NamedTextColor.RED));
        lore.add(Component.text("ID: " + tier.getId(), NamedTextColor.DARK_GRAY));
        return menuItem(armorIcon(tier),
                Component.text(TextNames.armor(tier, lang),
                        selected ? NamedTextColor.GREEN : NamedTextColor.GOLD), lore);
    }

    private static Material armorIcon(final ArmorTier tier) {
        return switch (tier) {
            case LEATHER_SET -> Material.LEATHER_CHESTPLATE;
            case GOLD_SET -> Material.GOLDEN_CHESTPLATE;
            case IRON_SET -> Material.IRON_CHESTPLATE;
            case DIAMOND_BOOTS -> Material.DIAMOND_BOOTS;
            case DIAMOND_HELMET -> Material.DIAMOND_HELMET;
            case DIAMOND_LEGGINGS -> Material.DIAMOND_LEGGINGS;
            case DIAMOND_CHESTPLATE -> Material.DIAMOND_CHESTPLATE;
        };
    }

    private static Sound armorEquipSound(final ArmorTier tier) {
        final int order = tier.getOrder();
        if (order == 1) {
            return Sound.ITEM_ARMOR_EQUIP_LEATHER;
        }
        if (order == 2) {
            return Sound.ITEM_ARMOR_EQUIP_GOLD;
        }
        if (order <= 6) {
            return Sound.ITEM_ARMOR_EQUIP_IRON;
        }
        return Sound.ITEM_ARMOR_EQUIP_DIAMOND;
    }

    private static String armorDescription(final ArmorTier tier, final boolean zh) {
        return switch (tier) {
            case LEATHER_SET -> zh ? "整套皮革护甲。" : "Full leather armor set.";
            case GOLD_SET -> zh ? "整套黄金护甲。" : "Full gold armor set.";
            case IRON_SET -> zh ? "整套铁护甲。" : "Full iron armor set.";
            case DIAMOND_BOOTS -> zh
                    ? "钻石靴子 + 铁头盔 / 铁胸甲 / 铁护腿。"
                    : "Diamond boots + iron helmet, chestplate and leggings.";
            case DIAMOND_HELMET -> zh
                    ? "钻石头盔与靴子 + 铁胸甲 / 铁护腿。"
                    : "Diamond helmet and boots + iron chestplate and leggings.";
            case DIAMOND_LEGGINGS -> zh
                    ? "钻石头盔 / 护腿 / 靴子 + 铁胸甲。"
                    : "Diamond helmet, leggings and boots + iron chestplate.";
            case DIAMOND_CHESTPLATE -> zh
                    ? "完整 4/4 钻石护甲，并解锁终极增益。"
                    : "Complete 4/4 diamond armor; also unlocks the Ultimate Perk.";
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

    private ItemStack weaponItem(final WeaponType type, final String lang, final int overclockLevel) {
        return appendLore(weaponItems.create(type, lang, overclockLevel), List.of(
                Component.empty(),
                Component.text(TextLang.pick(lang,
                        "Left-click: take directly (auto-placed into the matching weapon slot)",
                        "左键：直接拿（自动放入对应武器槽）"), NamedTextColor.GREEN),
                Component.text("ID: " + type.getId() + (overclockLevel > 0 ? " (oc=" + overclockLevel + ")" : ""),
                        NamedTextColor.DARK_GRAY)));
    }

    private static ItemStack utilityItem(final UtilityAction action, final GamePlayer gp, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final List<Component> lore = new ArrayList<>();
        switch (action) {
            case REFILL -> {
                lore.add(Component.text(zh
                        ? "当前已拥有枪械：" + ownedFirearmCount(gp) + " 把"
                        : "Owned firearms: " + ownedFirearmCount(gp), NamedTextColor.GRAY));
                lore.add(Component.text(TextLang.pick(lang,
                        "Left-click: refill magazine and reserve of every owned firearm.",
                        "左键：补满已拥有枪械的弹匣与备弹。"), NamedTextColor.GREEN));
                lore.add(Component.text(TextLang.pick(lang, "No Gold cost.", "不消耗金币。"),
                        NamedTextColor.DARK_GRAY));
            }
            case CLEAR_PERKS -> {
                lore.add(Component.text(zh
                        ? "当前拥有增益：" + gp.getPerks().size() + " 个"
                        : "Owned perks: " + gp.getPerks().size(), NamedTextColor.GRAY));
                lore.add(Component.text(TextLang.pick(lang,
                        "Left-click: remove all perks and reset Extra Health.",
                        "左键：移除全部增益，并把额外生命清零。"), NamedTextColor.GREEN));
                lore.add(Component.text(TextLang.pick(lang, "Cannot be undone.", "不可撤销。"),
                        NamedTextColor.DARK_GRAY));
            }
            case CLEAR_ARMOR -> {
                final ArmorTier current = gp.getArmorTier();
                lore.add(Component.text(TextLang.pick(lang, "Current armor: ", "当前护甲：")
                        + (current == null ? TextLang.pick(lang, "None", "无")
                                : TextNames.armor(current, lang)),
                        current == null ? NamedTextColor.GRAY : NamedTextColor.GREEN));
                lore.add(Component.text(TextLang.pick(lang,
                        "Left-click: clear all armor and reset the armor tier.",
                        "左键：清除全部护甲并清空护甲阶位。"), NamedTextColor.GREEN));
                lore.add(Component.text(TextLang.pick(lang, "Cannot be undone.", "不可撤销。"),
                        NamedTextColor.DARK_GRAY));
            }
            case CLEAR_SKILL -> {
                final SkillType current = gp.getSkill();
                lore.add(Component.text(TextLang.pick(lang, "Current skill: ", "当前技能：")
                        + (current == null ? TextLang.pick(lang, "None", "无")
                                : TextNames.skill(current, lang)),
                        current == null ? NamedTextColor.GRAY : NamedTextColor.AQUA));
                lore.add(Component.text(TextLang.pick(lang,
                        "Left-click: unequip the skill in hotbar slot 5.",
                        "左键：卸下快捷栏第 5 格技能并恢复技能占位。"), NamedTextColor.GREEN));
                lore.add(Component.text(TextLang.pick(lang, "Cannot be undone.", "不可撤销。"),
                        NamedTextColor.DARK_GRAY));
            }
            case RESET_SKILL_COOLDOWN -> {
                final SkillType current = gp.getSkill();
                lore.add(Component.text(TextLang.pick(lang, "Current skill: ", "当前技能：")
                        + (current == null ? TextLang.pick(lang, "None", "无")
                                : TextNames.skill(current, lang)),
                        current == null ? NamedTextColor.GRAY : NamedTextColor.AQUA));
                lore.add(Component.text(TextLang.pick(lang,
                        "Left-click: reset the current skill's cooldown.",
                        "左键：立即清空当前技能的冷却时间。"), NamedTextColor.GREEN));
            }
            case ADD_GOLD -> {
                lore.add(Component.text(TextLang.pick(lang, "Current Gold: ", "当前金币：")
                        + gp.getGold(), NamedTextColor.GOLD));
                lore.add(Component.text(TextLang.pick(lang,
                        "Left-click: add " + UTILITY_GOLD_AMOUNT + " Gold immediately (no multiplier).",
                        "左键：立即增加 " + UTILITY_GOLD_AMOUNT + " 金币（不触发双倍）。"),
                        NamedTextColor.GREEN));
            }
            case INFINITE_AMMO -> {
                final boolean enabled = gp.isInfiniteAmmoMode();
                lore.add(Component.text(TextLang.pick(lang, "Current: ", "当前：")
                        + (enabled ? "ON" : "OFF"),
                        enabled ? NamedTextColor.GREEN : NamedTextColor.GRAY));
                lore.add(Component.text(TextLang.pick(lang,
                        "Left-click: toggle infinite ammo. Enabling refills all owned firearms\n"
                                + "and shots no longer consume magazine rounds.",
                        "左键：切换无限弹药。开启时会补满所有已拥有枪械，\n"
                                + "之后开火不再消耗弹匣弹药。"), NamedTextColor.GREEN));
            }
            case FIREARM_NO_COOLDOWN -> {
                final boolean enabled = gp.isFirearmNoCooldownMode();
                lore.add(Component.text(TextLang.pick(lang, "Current: ", "当前：")
                        + (enabled ? "ON" : "OFF"),
                        enabled ? NamedTextColor.GREEN : NamedTextColor.GRAY));
                lore.add(Component.text(TextLang.pick(lang,
                        "Left-click: toggle firearm no-cooldown mode. Owned firearms can fire\n"
                                + "without their shot interval; melee, weapon specials, reload time\n"
                                + "and skill cooldowns are unchanged.",
                        "左键：切换枪械无CD模式。已拥有枪械开火不再等待射速间隔；\n"
                                + "近战、武器特殊冷却、换弹时间与技能冷却均不变。"),
                        NamedTextColor.GREEN));
            }
            case SKILL_NO_COOLDOWN -> {
                final boolean enabled = gp.isSkillNoCooldownMode();
                lore.add(Component.text(TextLang.pick(lang, "Current: ", "当前：")
                        + (enabled ? "ON (1s guard)" : "OFF"),
                        enabled ? NamedTextColor.AQUA : NamedTextColor.GRAY));
                lore.add(Component.text(TextLang.pick(lang,
                        "Left-click: toggle skill no-cooldown mode. Normal skill cooldowns\n"
                                + "are skipped, but every cast still has a 1-second interval guard;\n"
                                + "effect durations and firearm cooldowns are unchanged.",
                        "左键：切换技能无CD模式。普通技能冷却不再等待，\n"
                                + "但每次施放仍有 1 秒间隔保护；技能持续时间与枪械冷却不变。"),
                        NamedTextColor.GREEN));
            }
            default -> {
                lore.add(Component.text("Left-click: apply.", NamedTextColor.GRAY));
            }
        }
        return menuItem(action.icon, Component.text(utilityName(action, lang), action.color), lore);
    }

    private static int ownedFirearmCount(final GamePlayer gp) {
        int count = 0;
        for (final WeaponState state : gp.getOwnedWeaponStates()) {
            if (!state.getType().isMelee()) {
                count++;
            }
        }
        return count;
    }

    private static String utilityName(final UtilityAction action, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        return switch (action) {
            case REFILL -> zh ? "补满全部枪械" : "Refill all firearms";
            case CLEAR_PERKS -> zh ? "清除全部增益" : "Clear all perks";
            case CLEAR_ARMOR -> zh ? "清除全部护甲" : "Clear all armor";
            case CLEAR_SKILL -> zh ? "卸下当前技能" : "Unequip skill";
            case RESET_SKILL_COOLDOWN -> zh ? "重置技能冷却" : "Reset skill cooldown";
            case ADD_GOLD -> zh ? "金币 +" + UTILITY_GOLD_AMOUNT : "+" + UTILITY_GOLD_AMOUNT + " Gold";
            case INFINITE_AMMO -> zh ? "无限弹药模式" : "Infinite ammo mode";
            case FIREARM_NO_COOLDOWN -> zh ? "枪械无CD模式" : "Firearm no-cooldown mode";
            case SKILL_NO_COOLDOWN -> zh ? "技能无CD模式" : "Skill no-cooldown mode";
        };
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
        io.github.zombiesaa.runtime.GameSettingsMenu.disableTooltipLineWrap(item);
        return item;
    }

    private List<LuckyReward> currentLuckyPool(final GameSession session) {
        if (session == null) {
            return List.of();
        }
        final MapDefinition map = game.currentMap();
        final List<String> pool = SkillAccessRules.augmentLuckyPool(
                session.getGameplayOptions(), session.getMapId(),
                map == null ? List.of() : map.luckyChestPool());
        return LuckyChestMachine.parsePool(pool);
    }

    private void handleRngSlot(final Player viewer, final GamePlayer gp, final int index,
                               final boolean left, final boolean right, final boolean shift) {
        final GameSession session = game.currentSession();
        if (session == null) {
            return;
        }
        final PowerUpService powerUps = game.m4Runtime().powerUps();
        final PowerUpPattern pattern = powerUps.currentPattern(session);
        switch (index) {
            case 0 -> {
                if (left) {
                    game.sendDebugRngInfo(viewer);
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.2f);
                }
            }
            case 1 -> {
                final int step = shift ? 25 : 10;
                final int delta = left ? step : -step;
                session.addGlobalLuckyChestLuck(delta);
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f,
                        delta > 0 ? 1.4f : 0.7f);
                toast(viewer, session.getGlobalLuckyChestLuck() >= 0 ? NamedTextColor.GREEN : NamedTextColor.RED,
                        "Global Luck Bonus: " + signedInt(session.getGlobalLuckyChestLuck()),
                        "全局幸运箱 Luck 加成：" + signedInt(session.getGlobalLuckyChestLuck()));
            }
            case 2 -> {
                if (left) {
                    session.setGlobalLuckyChestLuck(0);
                    viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.0f);
                    toast(viewer, NamedTextColor.YELLOW,
                            "Global Luck Bonus reset to 0.", "全局幸运箱 Luck 加成已重置为 0。");
                }
            }
            case 3 -> {
                if (left || right) {
                    session.setForcedNextLuckyReward(null);
                    viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 0.8f);
                    toast(viewer, NamedTextColor.YELLOW,
                            "Cleared forced next Lucky Chest reward.", "已清除抽奖箱下一抽指定物品。");
                }
            }
            case 4 -> {
                if (pattern != null) {
                    final int nextInsta = pattern.instaKillPattern() == 1 ? 2 : 1;
                    powerUps.setPattern(session, new PowerUpPattern(
                            nextInsta, pattern.maxAmmoPattern(), pattern.shoppingPattern()));
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                    toast(viewer, NamedTextColor.RED,
                            "Insta Kill pattern set to Insta " + (nextInsta == 1 ? "2" : "3"),
                            "一击必杀 Pattern 已切换为 Insta " + (nextInsta == 1 ? "2" : "3"));
                }
            }
            case 5 -> {
                if (pattern != null) {
                    final int nextMax = pattern.maxAmmoPattern() == 1 ? 2 : 1;
                    powerUps.setPattern(session, new PowerUpPattern(
                            pattern.instaKillPattern(), nextMax, pattern.shoppingPattern()));
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                    toast(viewer, NamedTextColor.BLUE,
                            "Max Ammo pattern set to Max " + (nextMax == 1 ? "2 (X1/X6)" : "3 (X2/X7)"),
                            "弹药补满 Pattern 已切换为 Max " + (nextMax == 1 ? "2 (X1/X6)" : "3 (X2/X7)"));
                }
            }
            case 6 -> {
                if (pattern != null && pattern.hasShoppingSpree()) {
                    final int nextShop = (pattern.shoppingPattern() % 3) + 1;
                    powerUps.setPattern(session, new PowerUpPattern(
                            pattern.instaKillPattern(), pattern.maxAmmoPattern(), nextShop));
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                    final String tag = "X" + (nextShop + 4);
                    toast(viewer, NamedTextColor.DARK_PURPLE,
                            "Shopping Spree pattern set to " + tag,
                            "购物狂潮 Pattern 已切换为 " + tag);
                }
            }
            case 7 -> {
                if (session.isAlienArcadium()) {
                    if (shift) {
                        final boolean next = !powerUps.isBonusGoldDoubleGoldTriggered(session);
                        powerUps.setBonusGoldDoubleGoldTriggered(session, next);
                        viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, next ? 1.4f : 0.7f);
                        toast(viewer, next ? NamedTextColor.GOLD : NamedTextColor.GRAY,
                                "Bonus Gold + Double Gold pair trigger: " + (next ? "ON" : "OFF"),
                                "额外金钱伴随双倍金币触发：" + (next ? "开启" : "关闭"));
                    } else {
                        final int cur = Math.max(6, Math.min(15, powerUps.scheduledBonusGoldRound(session)));
                        final int next = left ? (cur >= 15 ? 6 : cur + 1) : (cur <= 6 ? 15 : cur - 1);
                        powerUps.setScheduledBonusGoldRound(session, next);
                        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                        toast(viewer, NamedTextColor.GOLD,
                                "Bonus Gold scheduled round set to R" + next,
                                "额外金钱预定回合已设为第 " + next + " 回合");
                    }
                }
            }
            default -> {
                if (index >= 9) {
                    final List<LuckyReward> pool = currentLuckyPool(session);
                    final int poolIdx = index - 9;
                    if (poolIdx >= 0 && poolIdx < pool.size()) {
                        final LuckyReward chosen = pool.get(poolIdx);
                        if (right || chosen.equals(session.getForcedNextLuckyReward())) {
                            session.setForcedNextLuckyReward(null);
                            viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 0.8f);
                            toast(viewer, NamedTextColor.YELLOW,
                                    "Cleared forced next Lucky Chest reward.",
                                    "已取消指定抽奖箱下一抽物品。");
                        } else {
                            session.setForcedNextLuckyReward(chosen);
                            viewer.playSound(viewer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.5f);
                            final String lang = LocalizedText.lang(viewer);
                            toast(viewer, NamedTextColor.LIGHT_PURPLE,
                                    "Next Lucky Chest (global) forced to: " + rewardLabel(chosen, TextLang.EN),
                                    "全服下一次抽奖箱已指定为：" + rewardLabel(chosen, lang));
                        }
                    }
                }
            }
        }
    }

    private ItemStack rngItem(final int index, final GamePlayer gp, final String lang) {
        final GameSession session = game.currentSession();
        if (session == null) {
            return null;
        }
        final boolean zh = TextLang.isChinese(lang);
        final PowerUpService powerUps = game.m4Runtime().powerUps();
        final PowerUpPattern pattern = powerUps.currentPattern(session);
        final MapDefinition map = game.currentMap();
        final List<String> rawPool = SkillAccessRules.augmentLuckyPool(
                session.getGameplayOptions(), session.getMapId(),
                map == null ? List.of() : map.luckyChestPool());
        final LuckyReward forced = session.getForcedNextLuckyReward();
        final LuckyReward nextReward = LuckyChestMachine.peekNextReward(session, rawPool);
        final int globalLuck = session.getGlobalLuckyChestLuck();
        final int playerLuck = gp.getLuckyChestLuck();

        switch (index) {
            case 0 -> {
                final List<Component> lore = new ArrayList<>();
                lore.add(Component.text((zh ? "抽奖箱下一抽：" : "Next Lucky Chest: ")
                        + rewardLabel(nextReward, lang)
                        + (forced != null ? (zh ? " [已指定]" : " [Forced]") : ""),
                        forced != null ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.AQUA));
                lore.add(Component.text((zh ? "全局 Luck：" : "Global Luck: ") + signedInt(globalLuck)
                        + (zh ? " | 目标个人 Luck：" : " | Target Luck: ") + signedInt(playerLuck),
                        NamedTextColor.YELLOW));
                lore.add(Component.text((zh ? "RNG 修正：" : "RNG Correction: ")
                        + (session.getGameplayOptions().luckyChestRngCorrection()
                                ? (zh ? "开启" : "ON") : (zh ? "关闭" : "OFF")),
                        NamedTextColor.GRAY));
                if (pattern != null) {
                    lore.add(Component.text("Insta " + (pattern.instaKillPattern() == 1 ? "2" : "3")
                            + " | Max " + (pattern.maxAmmoPattern() == 1 ? "2" : "3")
                            + (pattern.hasShoppingSpree() ? " | Shop X" + (pattern.shoppingPattern() + 4) : ""),
                            NamedTextColor.GREEN));
                }
                lore.add(Component.empty());
                lore.add(Component.text(zh ? "左键：在聊天栏输出完整 /zb debug RNG 信息"
                        : "Left-click: print full /zb debug RNG info to chat", NamedTextColor.YELLOW));
                return menuItem(Material.COMPASS,
                        Component.text(zh ? "RNG 信息总览" : "RNG Overview", NamedTextColor.GOLD), lore);
            }
            case 1 -> {
                final NamedTextColor color = globalLuck > 0 ? NamedTextColor.GREEN
                        : (globalLuck < 0 ? NamedTextColor.RED : NamedTextColor.YELLOW);
                return menuItem(Material.RABBIT_FOOT,
                        Component.text((zh ? "全局 Luck 加成：" : "Global Luck Bonus: ") + signedInt(globalLuck), color),
                        List.of(
                                Component.text(zh ? "正数 Luck 显著帮助凑齐四件套、避开重复与垃圾；"
                                        : "Positive Luck strongly favors missing 4-piece kit & avoids dupes/junk;",
                                        NamedTextColor.GRAY),
                                Component.text(zh ? "负数 Luck 会提高 Puncher/喷火器及重复物品概率。"
                                        : "Negative Luck raises Puncher/Flamethrower & duplicate odds.",
                                        NamedTextColor.GRAY),
                                Component.text(zh ? "个人 Luck 请在 /zcgui debug 中修改。"
                                        : "Modify per-player Luck in /zcgui debug.", NamedTextColor.DARK_GRAY),
                                Component.empty(),
                                Component.text(zh ? "左键 +10 / Shift+左键 +25" : "Left +10 / Shift+Left +25",
                                        NamedTextColor.GREEN),
                                Component.text(zh ? "右键 -10 / Shift+右键 -25" : "Right -10 / Shift+Right -25",
                                        NamedTextColor.RED)));
            }
            case 2 -> {
                return menuItem(Material.MILK_BUCKET,
                        Component.text(zh ? "重置全局 Luck 为 0" : "Reset Global Luck to 0", NamedTextColor.YELLOW),
                        List.of(
                                Component.text((zh ? "当前全局 Luck：" : "Current Global Luck: ")
                                        + signedInt(globalLuck), NamedTextColor.GRAY),
                                Component.text(zh ? "左键：清零全局 Luck" : "Left-click: reset to 0",
                                        NamedTextColor.GREEN)));
            }
            case 3 -> {
                return menuItem(Material.BARRIER,
                        Component.text(zh ? "清除下一抽指定物品" : "Clear Forced Next Roll", NamedTextColor.RED),
                        List.of(
                                Component.text((zh ? "当前指定：" : "Current override: ")
                                        + (forced == null ? (zh ? "无（随机）" : "None (Random)")
                                                : rewardLabel(forced, lang)),
                                        forced == null ? NamedTextColor.GRAY : NamedTextColor.LIGHT_PURPLE),
                                Component.text(zh ? "左键：恢复自然随机" : "Left-click: clear override",
                                        NamedTextColor.YELLOW)));
            }
            case 4 -> {
                final int p = pattern == null ? 1 : pattern.instaKillPattern();
                return menuItem(Material.SKELETON_SKULL,
                        Component.text((zh ? "一击必杀 Pattern：Insta " : "Insta Kill Pattern: Insta ")
                                + (p == 1 ? "2" : "3"), NamedTextColor.RED),
                        List.of(
                                Component.text(p == 1 ? "R2, 5, 8, 11, 14, 17, 20, 23"
                                        : "R3, 6, 9, 12, 15, 18, 21, 24", NamedTextColor.GRAY),
                                Component.text(zh ? "点击切换 Pattern 1 / 2" : "Click to toggle Pattern 1 / 2",
                                        NamedTextColor.YELLOW)));
            }
            case 5 -> {
                final int p = pattern == null ? 1 : pattern.maxAmmoPattern();
                return menuItem(Material.ARROW,
                        Component.text((zh ? "弹药补满 Pattern：Max " : "Max Ammo Pattern: Max ")
                                + (p == 1 ? "2 (X1/X6)" : "3 (X2/X7)"), NamedTextColor.BLUE),
                        List.of(
                                Component.text(p == 1 ? "R2, 5, 8, 12, 16, X1/X6"
                                        : "R3, 6, 9, 13, 17, X2/X7", NamedTextColor.GRAY),
                                Component.text(zh ? "点击切换 Pattern 1 / 2" : "Click to toggle Pattern 1 / 2",
                                        NamedTextColor.YELLOW)));
            }
            case 6 -> {
                final int p = pattern == null ? 1 : pattern.shoppingPattern();
                final String tag = p >= 1 && p <= 3 ? ("X" + (p + 4)) : (zh ? "无" : "None");
                return menuItem(Material.ENDER_CHEST,
                        Component.text((zh ? "购物狂潮 Pattern：" : "Shopping Spree Pattern: ") + tag,
                                NamedTextColor.DARK_PURPLE),
                        List.of(
                                Component.text(zh ? "决定购物狂潮在 X5 / X6 / X7 回合掉落"
                                        : "Controls whether Shopping Spree drops on X5 / X6 / X7 rounds",
                                        NamedTextColor.GRAY),
                                Component.text(zh ? "点击轮换 X5 → X6 → X7" : "Click to cycle X5 → X6 → X7",
                                        NamedTextColor.YELLOW)));
            }
            case 7 -> {
                final int r = powerUps.scheduledBonusGoldRound(session);
                final boolean pair = powerUps.isBonusGoldDoubleGoldTriggered(session);
                return menuItem(Material.GOLD_BLOCK,
                        Component.text((zh ? "额外金钱回合：" : "Bonus Gold Round: ")
                                + (r > 0 ? "R" + r : "N/A"), NamedTextColor.GOLD),
                        List.of(
                                Component.text((zh ? "伴随双倍金币触发：" : "Paired Double Gold: ")
                                        + (pair ? (zh ? "是" : "YES") : (zh ? "否" : "NO")),
                                        pair ? NamedTextColor.GREEN : NamedTextColor.GRAY),
                                Component.text(zh ? "左键 +1 回合 / 右键 -1 回合（R6–R15）"
                                        : "Left +1 round / Right -1 round (R6–R15)", NamedTextColor.YELLOW),
                                Component.text(zh ? "Shift+点击：切换伴随双倍金币触发"
                                        : "Shift-click: toggle paired Double Gold", NamedTextColor.AQUA)));
            }
            case 8 -> {
                return null;
            }
            default -> {
                final List<LuckyReward> pool = currentLuckyPool(session);
                final int poolIdx = index - 9;
                if (poolIdx < 0 || poolIdx >= pool.size()) {
                    return null;
                }
                final LuckyReward reward = pool.get(poolIdx);
                final boolean selected = reward.equals(forced);
                final ItemStack base;
                if (reward.kind() == LuckyReward.Kind.WEAPON) {
                    final WeaponType wt = WeaponType.byId(reward.id());
                    base = wt != null ? weaponItems.create(wt, lang) : new ItemStack(Material.IRON_HOE);
                } else {
                    final SkillType st = SkillType.byId(reward.id());
                    base = st != null ? skillItems.create(st, lang) : new ItemStack(Material.BLAZE_ROD);
                }
                final ItemStack item = appendLore(base, List.of(
                        Component.empty(),
                        Component.text(selected
                                ? (zh ? "▶ 已指定为全服下一抽物品" : "▶ FORCED as global next roll")
                                : (zh ? "左键：指定为全服下一次抽奖箱物品" : "Left-click: force as global next roll"),
                                selected ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.GREEN),
                        Component.text(zh ? "右键：取消指定" : "Right-click: clear override",
                                NamedTextColor.GRAY)));
                if (selected) {
                    final ItemMeta meta = item.getItemMeta();
                    if (meta != null) {
                        meta.setEnchantmentGlintOverride(Boolean.TRUE);
                        item.setItemMeta(meta);
                    }
                }
                return item;
            }
        }
    }

    private static String signedInt(final int v) {
        return v > 0 ? "+" + v : Integer.toString(v);
    }

    private static String rewardLabel(final LuckyReward reward, final String lang) {
        if (reward == null) {
            return TextLang.pick(lang, "None", "无");
        }
        if (reward.kind() == LuckyReward.Kind.WEAPON) {
            final WeaponType wt = WeaponType.byId(reward.id());
            return wt == null ? reward.id() : TextNames.weapon(wt, lang);
        }
        final SkillType st = SkillType.byId(reward.id());
        return st == null ? reward.id() : TextNames.skill(st, lang);
    }

    /** Per-player view state; the mutable page index is advanced by tabs / the corner arrows. */
    private static final class MenuState {
        private final Inventory inventory;
        private final UUID targetId;
        private final String targetName;
        private int page;

        private MenuState(final Inventory inventory, final UUID targetId, final String targetName,
                          final int page) {
            this.inventory = inventory;
            this.targetId = targetId;
            this.targetName = targetName;
            this.page = page;
        }
    }

    /** Non-item debug effects shown by the final "Utility" tab. */
    private enum UtilityAction {
        REFILL(Material.CROSSBOW, NamedTextColor.YELLOW),
        CLEAR_PERKS(Material.MILK_BUCKET, NamedTextColor.RED),
        CLEAR_ARMOR(Material.LEATHER_CHESTPLATE, NamedTextColor.RED),
        CLEAR_SKILL(Material.BLAZE_ROD, NamedTextColor.RED),
        RESET_SKILL_COOLDOWN(Material.GOLDEN_APPLE, NamedTextColor.AQUA),
        ADD_GOLD(Material.GOLD_INGOT, NamedTextColor.GOLD),
        INFINITE_AMMO(Material.ARROW, NamedTextColor.GREEN),
        FIREARM_NO_COOLDOWN(Material.CLOCK, NamedTextColor.YELLOW),
        SKILL_NO_COOLDOWN(Material.NETHER_STAR, NamedTextColor.AQUA);

        private final Material icon;
        private final NamedTextColor color;

        UtilityAction(final Material icon, final NamedTextColor color) {
            this.icon = icon;
            this.color = color;
        }
    }
}
