package io.github.zombiesaa.runtime;

import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameplayOption;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.core.session.GameplayPreset;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.MapDifficultyRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Categorized 6x9 (54-slot) preparation settings UI with tabs and automatic
 * pagination per category (press ESC to close).
 *
 * <ul>
 *   <li>Row 0: 3 Game Modes (Official / Enhanced / Enhanced+) | 3 Difficulties (EZ / Normal / RIP)
 *       | Countdown Control (Pause / +30s / Skip) | AI Companions submenu</li>
 *   <li>Row 1: 5 Category Tabs (Combat / Pacing / Economy / Skills &amp; Perks / HUD) + Live Summary</li>
 *   <li>Rows 2..4: Active category's options (21 inner slots per page; semantic icon when OFF,
 *       enchanted lime dye when ON)</li>
 *   <li>Row 5: Category banner &amp; automatic Prev/Next page controls</li>
 * </ul>
 */
public final class GameSettingsMenu implements Listener {
    private static final int MENU_SIZE = 54;

    // Row 0: Modes (0..2) | sep (3) | Difficulties (4..6) | Countdown (7) | Companions (8)
    private static final int MODE_OFFICIAL_SLOT = 0;
    private static final int MODE_ENHANCED_SLOT = 1;
    private static final int MODE_ENHANCED_PLUS_SLOT = 2;
    private static final int DIFFICULTY_EZ_SLOT = 4;
    private static final int DIFFICULTY_NORMAL_SLOT = 5;
    private static final int DIFFICULTY_RIP_SLOT = 6;
    private static final int COUNTDOWN_CONTROL_SLOT = 7;
    private static final int COMPANION_SLOT = 8;

    // Row 1: Divider + Live Summary centered at 13
    private static final int SUMMARY_SLOT = 13;

    // Rows 2..4: Full 27-slot item list (slots 18..44, matching zgui list layout)
    private static final int CONTENT_START_SLOT = 18;
    private static final int CONTENT_COUNT = 27;

    // Row 5: Bottom navigation bar — Prev (45) | sep (46) | 5 Category Tabs (47..51) | sep (52) | Next (53)
    private static final int PREV_PAGE_SLOT = 45;
    private static final int TAB_START_SLOT = 47;
    private static final int NEXT_PAGE_SLOT = 53;

    private static final int COUNTDOWN_EXTEND_SECONDS = 30;

    private enum SettingsTab {
        COMBAT(Material.IRON_SWORD,
                "Combat & Weapons", "武器与战斗",
                "Sword block, crits, Zapper & weapon mechanics.", "剑格挡、暴击、电击枪与武器机制。",
                List.of(
                        GameplayOption.ENHANCED_SWORD_BLOCK,
                        GameplayOption.ENHANCED_CRIT_DAMAGE,
                        GameplayOption.CRIT_ARMOR_BYPASS,
                        GameplayOption.ZAPPER_REPEAT_HITS,
                        GameplayOption.ZAPPER_AUTO_AIM,
                        GameplayOption.SHOTGUN_AUTO_AIM,
                        GameplayOption.SPACE_BLASTER_TIMER_JITTER,
                        GameplayOption.BLACK_HOLE_HIT_GOLD,
                        GameplayOption.BLACK_HOLE_STRAIGHT_TRAJECTORY
                )),
        PACING(Material.CLOCK,
                "Pacing & Waves", "节奏与波次",
                "Wave advance thresholds & RIP inter-round rest timing.", "波次提前推进与 RIP 切回合休整节奏。",
                List.of(
                        GameplayOption.EARLY_WAVE_ADVANCE,
                        GameplayOption.FAST_ROUND_GAP,
                        GameplayOption.FAST_ROUND_GAP_WAVE1_GIANT,
                        GameplayOption.RIP_EXTENDED_ROUNDS
                )),
        ECONOMY(Material.GOLD_INGOT,
                "Drops & Economy", "掉落与经济",
                "Power-up drop rules & Lucky Chest conveniences.", "道具掉落规则与幸运箱快捷操作。",
                List.of(
                        GameplayOption.REPEAT_ROUND_POWER_UPS,
                        GameplayOption.BONUS_GOLD_DOUBLE_GOLD_PAIR,
                        GameplayOption.LUCKY_CHEST_RNG_CORRECTION,
                        GameplayOption.LUCKY_CHEST_USES_HINT,
                        GameplayOption.LUCKY_CHEST_SNEAK_DISCARD
                )),
        SKILLS(Material.NETHER_STAR,
                "Skills & Perks", "技能与 Perk",
                "Ultimate Perk & Enhanced+ Lucky Chest skills.", "终极 Perk 与 Enhanced+ 专属技能池。",
                List.of(
                        GameplayOption.ULTIMATE_PERK,
                        GameplayOption.SKILL_ICE_BIND,
                        GameplayOption.SKILL_MAGIC_ARMOR,
                        GameplayOption.SKILL_METEOR,
                        GameplayOption.MAGIC_ARMOR_PROTECTION_IV_TIER
                )),
        HUD(Material.NAME_TAG,
                "HUD & Experience", "HUD 与体验",
                "Sidebar display & visual presentation toggles.", "计分板高亮与界面显示偏好。",
                List.of(
                        GameplayOption.SIDEBAR_COMPANION_TIER_HIGHLIGHT
                ));

        final Material icon;
        final String enName;
        final String zhName;
        final String enDesc;
        final String zhDesc;
        final List<GameplayOption> options;

        SettingsTab(final Material icon, final String enName, final String zhName,
                    final String enDesc, final String zhDesc, final List<GameplayOption> options) {
            this.icon = icon;
            this.enName = enName;
            this.zhName = zhName;
            this.enDesc = enDesc;
            this.zhDesc = zhDesc;
            this.options = options;
        }

        List<GameplayOption> applicableOptions(final String mapId) {
            final List<GameplayOption> list = new ArrayList<>();
            for (final GameplayOption opt : options) {
                if (opt.appliesTo(mapId)) {
                    list.add(opt);
                }
            }
            return list;
        }
    }

    private static final class MenuView {
        private final Inventory inventory;
        private final Map<Integer, GameplayOption> optionSlots = new HashMap<>();
        private final Map<Integer, SettingsTab> tabSlots = new HashMap<>();
        private SettingsTab activeTab = SettingsTab.COMBAT;
        private int page = 0;

        private MenuView(final Inventory inventory) {
            this.inventory = inventory;
        }
    }

    private final GameManager game;
    private final NamespacedKey settingsItemKey;
    private final Map<UUID, MenuView> openMenus = new HashMap<>();

    public GameSettingsMenu(final GameManager game, final Plugin plugin) {
        this.game = game;
        this.settingsItemKey = new NamespacedKey(plugin, "countdown_settings_item");
    }

    // ------------------------------------------------------------------
    // Countdown hotbar item
    // ------------------------------------------------------------------

    /** Gives the right-click entry item to one current COUNTDOWN participant. */
    public void giveHotbarItem(final Player player) {
        final GameSession session = game.currentSession();
        if (player == null || session == null || session.getPhase() != GamePhase.COUNTDOWN
                || session.getPlayer(player.getUniqueId()) == null
                || game.companionBridge().isCompanion(player.getUniqueId())) {
            return;
        }
        removeHotbarItem(player);
        final String lang = LocalizedText.lang(player);
        player.getInventory().setItem(HotbarLayout.CENTER_SLOT, settingsItem(lang));
    }

    /** Gives the entry item to every online COUNTDOWN participant. */
    public void giveHotbarItems() {
        final GameSession session = game.currentSession();
        if (session == null || session.getPhase() != GamePhase.COUNTDOWN) {
            return;
        }
        for (final GamePlayer gp : session.getPlayers()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online != null && online.isOnline()) {
                giveHotbarItem(online);
            }
        }
    }

    private ItemStack settingsItem(final String lang) {
        final ItemStack item = menuItem(Material.COMPARATOR,
                TextLang.pick(lang, "Game Settings", "游戏设置"),
                NamedTextColor.AQUA,
                List.of(
                        line(TextLang.pick(lang,
                                "Right-click during preparation to configure mode, difficulty, timer & rules.",
                                "准备阶段右键打开：一站式配置模式、难度、倒计时与玩法规则。"), NamedTextColor.GRAY),
                        line(TextLang.pick(lang,
                                "Shared by the team; locked when round 1 starts.",
                                "全队共享；第 1 回合开始后自动锁定。"), NamedTextColor.DARK_GRAY)));
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setMaxStackSize(1);
            meta.getPersistentDataContainer().set(settingsItemKey, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        disableTooltipLineWrap(item);
        return item;
    }

    boolean isSettingsItem(final ItemStack item) {
        return item != null && item.getItemMeta() != null
                && item.getItemMeta().getPersistentDataContainer()
                        .has(settingsItemKey, PersistentDataType.BYTE);
    }

    /** Called by GameManager before the normal weapon/machine interaction path. */
    public boolean handleInteract(final PlayerInteractEvent event) {
        if (event == null || event.getHand() != EquipmentSlot.HAND) {
            return false;
        }
        final Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return false;
        }
        if (!isSettingsItem(event.getItem())) {
            return false;
        }
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        final Player player = event.getPlayer();
        final GameSession session = game.currentSession();
        if (session == null || session.getPhase() != GamePhase.COUNTDOWN
                || session.getPlayer(player.getUniqueId()) == null) {
            removeHotbarItem(player);
            player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "Rules can only be edited during preparation.",
                    "只能在准备阶段修改规则。"), NamedTextColor.RED));
            return true;
        }
        open(player, session);
        return true;
    }

    // ------------------------------------------------------------------
    // Menu render / routing
    // ------------------------------------------------------------------

    public void open(final Player player, final GameSession session) {
        if (player == null || session == null) {
            return;
        }
        final Inventory inventory = Bukkit.createInventory(null, MENU_SIZE,
                Component.text(TextLang.pick(LocalizedText.lang(player),
                        "Zombies · Game Settings", "僵尸末日 · 游戏设置"), NamedTextColor.DARK_PURPLE));
        final MenuView view = new MenuView(inventory);
        openMenus.put(player.getUniqueId(), view);
        render(view, session, player, LocalizedText.lang(player));
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.55f, 1.25f);
    }

    private void render(final MenuView view, final GameSession session,
                        final Player viewer, final String lang) {
        final Inventory inventory = view.inventory;
        view.optionSlots.clear();
        view.tabSlots.clear();
        final GameplayOptions options = session.getGameplayOptions();
        final GameplayPreset currentPreset = options.matchingPreset();
        final String mapId = session.getMapId();

        final ItemStack bg = filler(Material.GRAY_STAINED_GLASS_PANE);
        final ItemStack sep = filler(Material.BLACK_STAINED_GLASS_PANE);
        for (int slot = 0; slot < MENU_SIZE; slot++) {
            final boolean isBar = (slot >= 9 && slot <= 17) || slot >= 45 || slot == 3;
            inventory.setItem(slot, isBar ? sep : bg);
        }

        // Row 0: 3 Game Modes
        inventory.setItem(MODE_OFFICIAL_SLOT, presetItem(GameplayPreset.OFFICIAL, currentPreset, lang, mapId));
        inventory.setItem(MODE_ENHANCED_SLOT, presetItem(GameplayPreset.ENHANCED, currentPreset, lang, mapId));
        inventory.setItem(MODE_ENHANCED_PLUS_SLOT, presetItem(GameplayPreset.ENHANCED_PLUS, currentPreset, lang, mapId));

        // Row 0: 3 Difficulties
        if (MapDifficultyRules.supportsDifficultySelection(mapId)) {
            inventory.setItem(DIFFICULTY_EZ_SLOT, difficultyItem(session, viewer, GameDifficulty.EZ, lang));
            inventory.setItem(DIFFICULTY_NORMAL_SLOT, difficultyItem(session, viewer, GameDifficulty.NORMAL, lang));
            inventory.setItem(DIFFICULTY_RIP_SLOT, difficultyItem(session, viewer, GameDifficulty.RIP, lang));
        }

        // Row 0: Countdown Control (Pause / +30s / Skip) & AI Companions
        inventory.setItem(COUNTDOWN_CONTROL_SLOT, countdownControlItem(lang));
        if (game.companionBridge().hasMenu()) {
            inventory.setItem(COMPANION_SLOT, companionItem(lang));
        }

        // Row 1: Live Summary centered on divider
        inventory.setItem(SUMMARY_SLOT, summaryItem(session, currentPreset, lang));

        // Rows 2..4: Full 27-slot item list for active category (zgui style)
        final List<GameplayOption> applicable = view.activeTab.applicableOptions(mapId);
        final int totalPages = Math.max(1, (applicable.size() + CONTENT_COUNT - 1) / CONTENT_COUNT);
        if (view.page < 0) {
            view.page = 0;
        } else if (view.page >= totalPages) {
            view.page = totalPages - 1;
        }
        final int startIndex = view.page * CONTENT_COUNT;
        final int endIndex = Math.min(applicable.size(), startIndex + CONTENT_COUNT);
        for (int i = startIndex; i < endIndex; i++) {
            final GameplayOption opt = applicable.get(i);
            final int slot = CONTENT_START_SLOT + (i - startIndex);
            view.optionSlots.put(slot, opt);
            inventory.setItem(slot, optionItem(opt, options.isEnabled(opt), lang));
        }

        // Row 5: Bottom bar — Prev (45) | 5 Category Tabs (47..51) | Next (53)
        if (totalPages > 1 && view.page > 0) {
            inventory.setItem(PREV_PAGE_SLOT, menuItem(Material.ARROW,
                    TextLang.pick(lang, "« Previous Page", "« 上一页"),
                    NamedTextColor.YELLOW,
                    List.of(line(TextLang.pick(lang, "Page " + view.page + "/" + totalPages,
                            "第 " + view.page + "/" + totalPages + " 页"), NamedTextColor.GRAY))));
        }
        final SettingsTab[] tabs = SettingsTab.values();
        for (int i = 0; i < tabs.length; i++) {
            final SettingsTab tab = tabs[i];
            final int slot = TAB_START_SLOT + i;
            view.tabSlots.put(slot, tab);
            inventory.setItem(slot, tabItem(tab, tab == view.activeTab, mapId, options, lang,
                    tab == view.activeTab ? view.page : 0, tab == view.activeTab ? totalPages : 1));
        }
        if (totalPages > 1 && view.page + 1 < totalPages) {
            inventory.setItem(NEXT_PAGE_SLOT, menuItem(Material.ARROW,
                    TextLang.pick(lang, "Next Page »", "下一页 »"),
                    NamedTextColor.YELLOW,
                    List.of(line(TextLang.pick(lang, "Page " + (view.page + 2) + "/" + totalPages,
                            "第 " + (view.page + 2) + "/" + totalPages + " 页"), NamedTextColor.GRAY))));
        }
    }

    private static ItemStack tabItem(final SettingsTab tab, final boolean active, final String mapId,
                                     final GameplayOptions options, final String lang,
                                     final int page, final int totalPages) {
        final List<GameplayOption> applicable = tab.applicableOptions(mapId);
        int enabledCount = 0;
        for (final GameplayOption opt : applicable) {
            if (options.isEnabled(opt)) {
                enabledCount++;
            }
        }
        final List<Component> lore = new ArrayList<>();
        lore.add(line(TextLang.pick(lang, tab.enDesc, tab.zhDesc), NamedTextColor.GRAY));
        lore.add(Component.text(TextLang.pick(lang, "Enabled: ", "已启用："), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)
                .append(Component.text(enabledCount + "/" + applicable.size(),
                        enabledCount > 0 ? NamedTextColor.GREEN : NamedTextColor.DARK_GRAY)));
        if (active && totalPages > 1) {
            lore.add(line(TextLang.pick(lang, "Page: ", "当前页：") + (page + 1) + "/" + totalPages,
                    NamedTextColor.GRAY));
        }
        lore.add(line(active
                        ? TextLang.pick(lang, "● Currently viewing", "● 当前分类")
                        : TextLang.pick(lang, "Click to switch category", "点击切换分类"),
                active ? NamedTextColor.AQUA : NamedTextColor.YELLOW));
        final String name = (active ? "▶ " : "") + TextLang.pick(lang, tab.enName, tab.zhName);
        final ItemStack stack = menuItem(tab.icon, name,
                active ? NamedTextColor.AQUA : NamedTextColor.WHITE, lore);
        if (active) {
            addGlint(stack);
        }
        return stack;
    }

    private ItemStack countdownControlItem(final String lang) {
        final boolean paused = game.isCountdownPaused();
        final int left = Math.max(0, game.countdownLeft());
        final String title = paused
                ? TextLang.pick(lang, "Timer: PAUSED (" + left + "s)", "倒计时：已暂停 (" + left + "秒)")
                : TextLang.pick(lang, "Timer: " + left + "s left", "倒计时：剩余 " + left + " 秒");
        final List<Component> lore = List.of(
                line(TextLang.pick(lang, "Left-click: ", "左键：")
                        + (paused ? TextLang.pick(lang, "Resume countdown", "继续倒计时")
                                : TextLang.pick(lang, "Pause countdown", "暂停倒计时")), NamedTextColor.YELLOW),
                line(TextLang.pick(lang, "Right-click: +30s preparation time", "右键：延长 +30 秒准备时间"),
                        NamedTextColor.AQUA),
                line(TextLang.pick(lang, "Shift + Left-click: Start immediately", "Shift + 左键：跳过倒计时立即开始"),
                        NamedTextColor.GREEN));
        final ItemStack stack = menuItem(Material.CLOCK, title,
                paused ? NamedTextColor.GOLD : NamedTextColor.YELLOW, lore);
        if (paused) {
            addGlint(stack);
        }
        return stack;
    }

    private static ItemStack companionItem(final String lang) {
        return menuItem(Material.PLAYER_HEAD,
                TextLang.pick(lang, "AI Companions", "AI 陪玩设置"),
                NamedTextColor.AQUA,
                List.of(
                        line(TextLang.pick(lang,
                                "Configure up to 3 AI companions, tiers & abilities.",
                                "配置最多 3 名 AI 陪玩、档位与单项能力。"), NamedTextColor.GRAY),
                        line(TextLang.pick(lang, "Click to open submenu", "点击打开陪玩子菜单"),
                                NamedTextColor.YELLOW)));
    }

    private ItemStack summaryItem(final GameSession session, final GameplayPreset preset, final String lang) {
        final List<GameplayOption> applicable = GameplayOption.forMap(session.getMapId());
        final long enabledCount = applicable.stream()
                .filter(o -> session.getGameplayOptions().isEnabled(o)).count();
        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text(TextLang.pick(lang, "Mode: ", "当前模式："), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)
                .append(Component.text(presetName(preset, lang), NamedTextColor.GREEN)));
        if (MapDifficultyRules.supportsDifficultySelection(session.getMapId())) {
            lore.add(Component.text(TextLang.pick(lang, "Difficulty: ", "当前难度："), NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false)
                    .append(Component.text(difficultyName(session.getDifficulty(), lang), NamedTextColor.GOLD)));
        }
        lore.add(Component.text(TextLang.pick(lang, "Active rules: ", "已启用规则："), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)
                .append(Component.text(enabledCount + "/" + applicable.size(), NamedTextColor.AQUA)));
        lore.add(line(TextLang.pick(lang,
                "Press ESC anytime to close. Locked when Round 1 starts.",
                "随时按 ESC 关闭菜单；第 1 回合开始后自动锁定。"), NamedTextColor.DARK_GRAY));
        return menuItem(Material.PAPER,
                TextLang.pick(lang, "Current Setup", "当前配置总览"), NamedTextColor.WHITE, lore);
    }

    private static ItemStack groupLabel(final Material icon, final String title, final String desc) {
        return menuItem(icon, title, NamedTextColor.GOLD, List.of(line(desc, NamedTextColor.GRAY)));
    }

    private static String presetName(final GameplayPreset preset, final String lang) {
        if (preset == null) {
            return TextLang.pick(lang, "Custom", "自定义");
        }
        return switch (preset) {
            case OFFICIAL -> TextLang.pick(lang, "Official", "官方模式");
            case ENHANCED -> TextLang.pick(lang, "Enhanced", "Enhanced 增强");
            case ENHANCED_PLUS -> TextLang.pick(lang, "Enhanced+", "Enhanced+ 拓展");
        };
    }

    private static ItemStack presetItem(final GameplayPreset preset, final GameplayPreset active,
                                        final String lang, final String mapId) {
        final boolean selected = preset == active;
        final String name = presetName(preset, lang);
        final List<Component> lore = new ArrayList<>();
        lore.add(line(selected
                ? TextLang.pick(lang, "▶ Currently active", "▶ 当前已选")
                : TextLang.pick(lang, "Click to switch mode", "点击切换至此模式"),
                selected ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        final GameplayOptions values = GameplayOptions.fromPreset(preset);
        final List<GameplayOption> applicable = GameplayOption.forMap(mapId);
        final long enabled = applicable.stream().filter(values::isEnabled).count();
        lore.add(line(TextLang.pick(lang, "Rules enabled: ", "默认开启规则：")
                + enabled + "/" + applicable.size(), NamedTextColor.AQUA));
        addLoreLines(lore, switch (preset) {
            case OFFICIAL -> TextLang.pick(lang,
                    "Pure official rules: 1.5x crits, no auto-aim,\nno remake-only perks or extra skills.",
                    "纯官方规则：暴击 1.5×、无自瞄，\n不启用终极 Perk 与新增技能。");
            case ENHANCED -> TextLang.pick(lang,
                    "Enhanced QoL: 2.0x crits, Ultimate Perk,\n100% sword block & enhanced gun mechanics.",
                    "增强模式：暴击 2.0×、终极 Perk、\n满额剑格挡与增强武器机制；新增技能关闭。");
            case ENHANCED_PLUS -> TextLang.pick(lang,
                    "All Enhanced rules + Ice Bind, Magic Armor\nand Meteor Strike skills in Lucky Chest.",
                    "包含全部 Enhanced 规则，并开启\n冰封、魔铠、陨星三项拓展技能。");
        }, NamedTextColor.GRAY);
        final Material mat = switch (preset) {
            case OFFICIAL -> Material.IRON_CHESTPLATE;
            case ENHANCED -> Material.DIAMOND_CHESTPLATE;
            case ENHANCED_PLUS -> Material.NETHERITE_CHESTPLATE;
        };
        final ItemStack stack = menuItem(mat, (selected ? "▶ " : "") + name,
                selected ? NamedTextColor.GREEN : NamedTextColor.AQUA, lore);
        if (selected) {
            addGlint(stack);
        }
        return stack;
    }

    private static String difficultyName(final GameDifficulty difficulty, final String lang) {
        return switch (difficulty) {
            case EZ -> TextLang.pick(lang, "EZ", "EZ 简单");
            case NORMAL -> TextLang.pick(lang, "Normal", "普通模式");
            case RIP -> TextLang.pick(lang, "RIP", "RIP 困难");
        };
    }

    private ItemStack difficultyItem(final GameSession session, final Player viewer,
                                     final GameDifficulty target, final String lang) {
        final boolean selected = session.getDifficulty() == target;
        final boolean canChoose = game.canChooseDifficulty(viewer, target);
        final boolean leader = game.difficultyLeaderId() == null
                || game.difficultyLeaderId().equals(viewer.getUniqueId());
        final Material material = !canChoose && !selected ? Material.BARRIER
                : switch (target) {
                    case EZ -> Material.LIME_CONCRETE;
                    case NORMAL -> Material.YELLOW_CONCRETE;
                    case RIP -> Material.RED_CONCRETE;
                };
        final List<Component> lore = new ArrayList<>();
        if (selected) {
            lore.add(line(TextLang.pick(lang, "✔ Currently selected", "✔ 当前已选择"), NamedTextColor.GREEN));
        } else if (canChoose) {
            lore.add(line(TextLang.pick(lang, "▶ Click to switch", "▶ 点击切换此难度"), NamedTextColor.YELLOW));
        } else {
            final String reason = !leader
                    ? TextLang.pick(lang, "Only the party leader can change difficulty.", "仅队长（host）可以更改难度。")
                    : TextLang.pick(lang, "Cannot switch difficulty right now.", "当前无法切换难度。");
            lore.add(line(reason, NamedTextColor.RED));
        }
        lore.add(Component.empty());
        switch (target) {
            case EZ -> {
                lore.add(line(TextLang.pick(lang, "• Permanent Resistance I (20% DR)", "• 常驻抗性提升 I（20% 减伤）"), NamedTextColor.GRAY));
                lore.add(line(TextLang.pick(lang, "• Regen III out of combat, II on hit", "• 脱战恢复 III，受击后降为 II"), NamedTextColor.GRAY));
                lore.add(line(TextLang.pick(lang, "• Streamlined 75 rounds on AA", "• AA 精简为 75 回合（R71 终局）"), NamedTextColor.GRAY));
            }
            case NORMAL -> {
                lore.add(line(TextLang.pick(lang, "• Full 105-round experience", "• 完整 105 回合标准流程"), NamedTextColor.GRAY));
                lore.add(line(TextLang.pick(lang, "• Regen III out of combat, I on hit", "• 脱战恢复 III，受击后降为 I"), NamedTextColor.GRAY));
                lore.add(line(TextLang.pick(lang, "• Balanced default difficulty", "• 标准平衡体验（默认）"), NamedTextColor.GRAY));
            }
            case RIP -> {
                lore.add(line(TextLang.pick(lang, "• 1.5x mob damage", "• 怪物造成 1.5 倍伤害"), NamedTextColor.RED));
                lore.add(line(TextLang.pick(lang, "• Enraged Pig Zombies & strafing Eye Hunters", "• 猪人半血激怒 / 眼球怪走射"), NamedTextColor.GRAY));
                lore.add(line(TextLang.pick(lang, "• Lethal Charged Creepers & Axe Old One", "• 高压苦力怕中心秒杀 / 钻斧长者"), NamedTextColor.GRAY));
                lore.add(line(TextLang.pick(lang, "• Enhanced & Enhanced+: multi-mob window assault & Speed I", "• 增强模式独占：多怪破窗、钻窗与窗内速度 I"), NamedTextColor.GOLD));
                lore.add(line(TextLang.pick(lang, "• AA RIP: Reworked R61–100 + Abyssal R106–135", "• AA RIP 专属：R61–100 重做 + R106–135 深渊加时"), NamedTextColor.LIGHT_PURPLE));
                lore.add(line(TextLang.pick(lang, "  (Abyssal Affixes, Overclock, 4th Perk & Herobrine)", "  （含深渊词条、超限强化、隐藏 Perk 与 Herobrine）"), NamedTextColor.LIGHT_PURPLE));
            }
        }
        final NamedTextColor titleColor = switch (target) {
            case EZ -> NamedTextColor.GREEN;
            case NORMAL -> NamedTextColor.YELLOW;
            case RIP -> NamedTextColor.RED;
        };
        final ItemStack stack = menuItem(material, (selected ? "▶ " : "") + difficultyName(target, lang),
                canChoose || selected ? titleColor : NamedTextColor.DARK_GRAY, lore);
        if (selected) {
            addGlint(stack);
        }
        return stack;
    }

    private static Material disabledIcon(final GameplayOption option) {
        return switch (option) {
            case ENHANCED_SWORD_BLOCK -> Material.SHIELD;
            case ENHANCED_CRIT_DAMAGE -> Material.IRON_SWORD;
            case CRIT_ARMOR_BYPASS -> Material.SPECTRAL_ARROW;
            case ZAPPER_REPEAT_HITS -> Material.LIGHTNING_ROD;
            case ZAPPER_AUTO_AIM -> Material.TARGET;
            case SHOTGUN_AUTO_AIM -> Material.CROSSBOW;
            case SPACE_BLASTER_TIMER_JITTER -> Material.BLAZE_POWDER;
            case BLACK_HOLE_HIT_GOLD -> Material.ENDER_PEARL;
            case BLACK_HOLE_STRAIGHT_TRAJECTORY -> Material.ENDER_EYE;
            case EARLY_WAVE_ADVANCE -> Material.SUGAR;
            case FAST_ROUND_GAP -> Material.CLOCK;
            case FAST_ROUND_GAP_WAVE1_GIANT -> Material.ZOMBIE_HEAD;
            case RIP_EXTENDED_ROUNDS -> Material.WITHER_SKELETON_SKULL;
            case REPEAT_ROUND_POWER_UPS -> Material.GOLD_INGOT;
            case BONUS_GOLD_DOUBLE_GOLD_PAIR -> Material.SUNFLOWER;
            case LUCKY_CHEST_RNG_CORRECTION -> Material.RABBIT_FOOT;
            case LUCKY_CHEST_USES_HINT -> Material.CHEST;
            case LUCKY_CHEST_SNEAK_DISCARD -> Material.LAVA_BUCKET;
            case ULTIMATE_PERK -> Material.NETHER_STAR;
            case SKILL_ICE_BIND -> Material.BLUE_ICE;
            case SKILL_MAGIC_ARMOR -> Material.NETHERITE_CHESTPLATE;
            case SKILL_METEOR -> Material.FIRE_CHARGE;
            case MAGIC_ARMOR_PROTECTION_IV_TIER -> Material.ENCHANTED_BOOK;
            case SIDEBAR_COMPANION_TIER_HIGHLIGHT -> Material.NAME_TAG;
        };
    }

    private static ItemStack optionItem(final GameplayOption option, final boolean enabled, final String lang) {
        final Material material = enabled ? Material.LIME_DYE : disabledIcon(option);
        final List<Component> lore = new ArrayList<>();
        final String value = option == GameplayOption.ENHANCED_CRIT_DAMAGE
                ? (enabled ? "2.0x" : "1.5x")
                : (enabled ? TextLang.pick(lang, "ON", "开启") : TextLang.pick(lang, "OFF", "关闭"));
        lore.add(Component.text(TextLang.pick(lang, "Status: ", "当前状态："), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)
                .append(Component.text(value, enabled ? NamedTextColor.GREEN : NamedTextColor.RED)));
        addLoreLines(lore, optionDescription(option, enabled, lang), NamedTextColor.GRAY);
        lore.add(line(TextLang.pick(lang, "Click to toggle", "点击切换"), NamedTextColor.YELLOW));
        final ItemStack stack = menuItem(material, optionName(option, lang),
                enabled ? NamedTextColor.GREEN : NamedTextColor.WHITE, lore);
        if (enabled) {
            addGlint(stack);
        }
        return stack;
    }

    private static String optionName(final GameplayOption option, final String lang) {
        return switch (option) {
            case ENHANCED_SWORD_BLOCK -> TextLang.pick(lang, "Knife Block 100%", "剑格挡 100%");
            case ZAPPER_REPEAT_HITS -> TextLang.pick(lang, "Zapper Repeat Hits", "电击枪弹射补足");
            case SHOTGUN_AUTO_AIM -> TextLang.pick(lang, "Shotgun Auto-Targeting", "霰弹枪自瞄");
            case REPEAT_ROUND_POWER_UPS -> TextLang.pick(lang, "Repeat Double Gold / Carpenter", "双倍金币/木匠可重复掉落");
            case BONUS_GOLD_DOUBLE_GOLD_PAIR -> TextLang.pick(lang, "Bonus Gold + Double Gold Pair", "额外金钱伴随双倍金币");
            case LUCKY_CHEST_RNG_CORRECTION -> TextLang.pick(lang, "Lucky Chest RNG Correction", "幸运箱 RNG 修正");
            case ZAPPER_AUTO_AIM -> TextLang.pick(lang, "Zapper Auto-Aim", "电击枪自瞄");
            case ULTIMATE_PERK -> TextLang.pick(lang, "Ultimate Perk", "终极 Perk");
            case ENHANCED_CRIT_DAMAGE -> TextLang.pick(lang, "Critical Damage 2.0x", "暴击伤害 2.0x");
            case CRIT_ARMOR_BYPASS -> TextLang.pick(lang, "Critical Armor Bypass", "暴击无视护甲");
            case LUCKY_CHEST_USES_HINT -> TextLang.pick(lang, "Show Lucky Chest Draws Left", "显示幸运箱剩余次数");
            case LUCKY_CHEST_SNEAK_DISCARD -> TextLang.pick(lang, "Lucky Chest Shift-Discard", "幸运箱潜行销毁");
            case SIDEBAR_COMPANION_TIER_HIGHLIGHT -> TextLang.pick(lang, "Sidebar Companion Tier Highlight", "计分板陪玩档位高亮");
            case EARLY_WAVE_ADVANCE -> TextLang.pick(lang, "Early Wave Advance", "波次击杀提前推进");
            case FAST_ROUND_GAP -> TextLang.pick(lang, "Fast RIP Round Rest (6s)", "RIP 快速切回合休整 (6s)");
            case FAST_ROUND_GAP_WAVE1_GIANT -> TextLang.pick(lang, "Fast RIP Rest on Wave-1 Giant", "首波巨人也启用 6s 休整");
            case RIP_EXTENDED_ROUNDS -> TextLang.pick(lang, "RIP Rework & Abyssal R106–135", "RIP 回合重做与 R106–135 深渊加时");
            case BLACK_HOLE_HIT_GOLD -> TextLang.pick(lang, "Black Hole Hit Gold", "黑洞枪命中金币");
            case BLACK_HOLE_STRAIGHT_TRAJECTORY -> TextLang.pick(lang, "Black Hole Straight Shot", "黑洞枪直线弹道");
            case SPACE_BLASTER_TIMER_JITTER -> TextLang.pick(lang, "Space Blaster Timer Jitter", "太空射手 Timer 浮动");
            case SKILL_ICE_BIND -> TextLang.pick(lang, "Ice Bind Skill", "冰封技能");
            case SKILL_MAGIC_ARMOR -> TextLang.pick(lang, "Magic Armor Skill", "魔铠技能");
            case SKILL_METEOR -> TextLang.pick(lang, "Meteor Strike Skill", "陨星技能");
            case MAGIC_ARMOR_PROTECTION_IV_TIER -> TextLang.pick(lang, "Magic Armor: Prot IV Tier", "魔铠：保护 IV 冷却档");
        };
    }

    private static String optionDescription(final GameplayOption option, final boolean enabled, final String lang) {
        return switch (option) {
            case ENHANCED_SWORD_BLOCK -> enabled
                    ? TextLang.pick(lang, "Block stacks with armor (up to full immunity).", "格挡与护甲叠加，高护甲时可完全免伤。")
                    : TextLang.pick(lang, "Official: block reduces 50%, then armor applies.", "官方：格挡先免伤 50%，剩余伤害再算护甲。");
            case ZAPPER_REPEAT_HITS -> enabled
                    ? TextLang.pick(lang, "One target can be hit 2x (base) / 3x (Ult) per shot.", "单次射击同一目标最多受击 2 次（基础）/ 3 次（终极）。")
                    : TextLang.pick(lang, "Official: each target hit once per trigger pull.", "官方：每次射击每个目标仅受击 1 次。");
            case SHOTGUN_AUTO_AIM -> enabled
                    ? TextLang.pick(lang, "Automatically selects targets in cone for pellets.", "自动选取前方扇形目标并分配弹丸。")
                    : TextLang.pick(lang, "Official: independent spread rays, real hits only.", "官方：每粒弹丸独立射线判定。");
            case REPEAT_ROUND_POWER_UPS -> enabled
                    ? TextLang.pick(lang, "Double Gold / Carpenter can drop multiple times/round.", "同回合可多次掉落双倍金币与木匠。")
                    : TextLang.pick(lang, "Official: max once per round each.", "官方：双倍金币与木匠每回合各最多掉落一次。");
            case BONUS_GOLD_DOUBLE_GOLD_PAIR -> enabled
                    ? TextLang.pick(lang, "50% chance on the Bonus Gold round to also guarantee a Double Gold drop.", "额外金钱回合有 50% 概率触发，必定同时伴随一个双倍金币掉落。")
                    : TextLang.pick(lang, "Official: Bonus Gold does not guarantee Double Gold.", "官方：额外金钱回合不额外绑定双倍金币。");
            case LUCKY_CHEST_RNG_CORRECTION -> enabled
                    ? TextLang.pick(lang, "Repeated junk/duplicates raise your personal Luck; good streaks lower it.", "反复开到垃圾或重复物品会显著提高个人 Luck；连续出好东西会降低 Luck。")
                    : TextLang.pick(lang, "Official: pure uniform Lucky Chest RNG with no Luck correction.", "官方：纯均匀随机抽奖箱，无 Luck 修正。");
            case ZAPPER_AUTO_AIM -> enabled
                    ? TextLang.pick(lang, "Locks nearest zombie in 25° cone on crosshair miss.", "准星未命中时自动锁定前方 25° 内最近目标。")
                    : TextLang.pick(lang, "Official: direct crosshair hits only.", "官方：仅准星直接命中触发。");
            case ULTIMATE_PERK -> enabled
                    ? TextLang.pick(lang, "Available in Vending Machine after 4/4 diamond.", "集齐 4/4 钻石套后可在售货机购买。")
                    : TextLang.pick(lang, "Disabled in Vending Machine.", "在自动售货机中禁用。");
            case ENHANCED_CRIT_DAMAGE -> enabled
                    ? TextLang.pick(lang, "Critical hits deal 2.0x base damage.", "暴击造成 2.0 倍基础伤害。")
                    : TextLang.pick(lang, "Official: critical hits deal 1.5x base damage.", "官方：暴击造成 1.5 倍基础伤害。");
            case CRIT_ARMOR_BYPASS -> enabled
                    ? TextLang.pick(lang, "Crits completely ignore enemy armor.", "暴击伤害完全无视敌方护甲与防御。")
                    : TextLang.pick(lang, "Crits take normal armor reduction.", "暴击仍按正常护甲规则减伤。");
            case LUCKY_CHEST_USES_HINT -> enabled
                    ? TextLang.pick(lang, "Show remaining draws for finite Lucky Chests.", "提示有限次数幸运箱的剩余可抽取次数。")
                    : TextLang.pick(lang, "Official: no remaining-draw hint.", "官方：不提示剩余抽取次数。");
            case LUCKY_CHEST_SNEAK_DISCARD -> enabled
                    ? TextLang.pick(lang, "Shift + Right-click Lucky Chest/reward to discard immediately.", "潜行右键幸运箱或开出的奖励即可立刻销毁，无需等 10 秒。")
                    : TextLang.pick(lang, "Official: unwanted rolls must wait 10s to expire.", "官方：不想要的物品需等待 10 秒自动消失。");
            case SIDEBAR_COMPANION_TIER_HIGHLIGHT -> enabled
                    ? TextLang.pick(lang, "Highlight AI companions on the right sidebar with [IV]/[III]/[II]/[I] colors.", "在右侧计分板用 [Ⅳ]/[Ⅲ]/[Ⅱ]/[Ⅰ] 与颜色高亮 AI 陪玩。")
                    : TextLang.pick(lang, "Default: show AI companions in plain white on the right sidebar.", "默认关闭：右侧计分板按普通白色显示陪玩名字。");
            case EARLY_WAVE_ADVANCE -> enabled
                    ? TextLang.pick(lang, "Trigger next wave early once >70% killed (EZ >95%, RIP >50%).", "当前波次击杀超过 70%（简单 95% / RIP 50%）时立刻刷新下一波。")
                    : TextLang.pick(lang, "Official: waves release strictly on fixed timers.", "官方：按原版固定时间表依次刷新波次。");
            case FAST_ROUND_GAP -> enabled
                    ? TextLang.pick(lang, "Shortens inter-round rest from 10s to 6s in RIP mode (Wave-1 Giant stays 10s).", "RIP 模式下切回合休整时间从 10 秒缩短至 6 秒（首波巨人默认保留 10 秒）。")
                    : TextLang.pick(lang, "Official: 10s inter-round rest on all difficulties.", "官方：全难度保持 10 秒回合休整时间。");
            case FAST_ROUND_GAP_WAVE1_GIANT -> enabled
                    ? TextLang.pick(lang, "Also shortens Wave-1 Giant rounds to 6s (clips first 3-beep warning).", "首波刷巨人的回合也缩短至 6 秒（裁掉前 4 秒首组三连音警报）。")
                    : TextLang.pick(lang, "Default: Wave-1 Giant rounds keep full 10s rest & 9s warning.", "默认关闭：首波刷巨人的回合保留完整 10 秒休整与 9 秒警报。");
            case RIP_EXTENDED_ROUNDS -> enabled
                    ? TextLang.pick(lang, "AA RIP: Reworked R61–100 & R106–135 Abyssal Overtime.\nIncludes Affixes, Overclock, 4th Perk & Herobrine.", "AA RIP：启用 R61–100 重做与 R106–135 深渊加时。\n含深渊词条、超限强化、第 4 隐藏 Perk 与 Herobrine。")
                    : TextLang.pick(lang, "Official AA RIP: Classic R1–105 wave table.\nNo Abyssal Overtime, Overclock or Herobrine.", "官方原版 AA RIP：使用经典 R1–105 波次表。\n无深渊加时、超限强化与 Herobrine。");
            case BLACK_HOLE_HIT_GOLD -> enabled
                    ? TextLang.pick(lang, "Prison: +20 gold per enemy hit by explosion.", "Prison：黑洞爆炸每命中 1 名敌人额外给 20 金币。")
                    : TextLang.pick(lang, "Official: no hit gold.", "官方：黑洞枪不给命中金币。");
            case BLACK_HOLE_STRAIGHT_TRAJECTORY -> enabled
                    ? TextLang.pick(lang, "Prison: straight constant-speed projectile.", "Prison：无重力无阻力直线弹道。")
                    : TextLang.pick(lang, "Official-style gravity & drag curve.", "官方近似重力与阻力抛物线。");
            case SPACE_BLASTER_TIMER_JITTER -> enabled
                    ? TextLang.pick(lang, "AA: ±0.3s random jitter on Space Blaster timers.", "AA：太空射手射击间隔随机浮动 ±0.3 秒。")
                    : TextLang.pick(lang, "Official AA: fixed 4.5s / 1.5s timers.", "官方 AA：固定 4.5 秒 / 1.5 秒间隔。");
            case SKILL_ICE_BIND -> enabled
                    ? TextLang.pick(lang, "In Lucky Chest: 5s freeze + 5s slow + 75% fire DMG.", "加入幸运池：全场冰冻 5 秒 + 减速 5 秒 + 火焰系 75% 伤害。")
                    : TextLang.pick(lang, "Excluded from Lucky Chest pool.", "不加入幸运池。");
            case SKILL_MAGIC_ARMOR -> enabled
                    ? TextLang.pick(lang, "In Lucky Chest: 12s Prot IV Netherite + stack-free Ruinous Blade (1.5s CD).", "加入幸运池：12 秒下界合金保护 IV + 近战替换破灭刃击（无被动，1.5 秒 CD）。")
                    : TextLang.pick(lang, "Excluded from Lucky Chest pool.", "不加入幸运池。");
            case SKILL_METEOR -> enabled
                    ? TextLang.pick(lang, "In Lucky Chest: 5m radius 40 DPS + 50% slow for 10s.", "加入幸运池：5 格半径持续 10 秒 40 点/秒伤害 + 50% 减速。")
                    : TextLang.pick(lang, "Excluded from Lucky Chest pool.", "不加入幸运池。");
            case MAGIC_ARMOR_PROTECTION_IV_TIER -> enabled
                    ? TextLang.pick(lang, "Full Prot IV armor lowers Magic Armor CD to 30s.", "全套保护 IV 护甲可将魔铠 CD 降至 30 秒。")
                    : TextLang.pick(lang, "Standard Magic Armor CD tier (40s full diamond).", "按标准魔铠冷却档计算（全钻 40 秒）。");
        };
    }

    // ------------------------------------------------------------------
    // Click / Close handlers
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(final InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final MenuView view = openMenus.get(player.getUniqueId());
        if (view == null || !view.inventory.equals(event.getView().getTopInventory())) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() == null
                || !view.inventory.equals(event.getClickedInventory())) {
            return;
        }
        if (!event.isLeftClick() && !event.isRightClick()) {
            return;
        }
        final int slot = event.getRawSlot();
        final GameSession session = game.currentSession();
        if (session == null || session.getPhase() != GamePhase.COUNTDOWN
                || session.getPlayer(player.getUniqueId()) == null) {
            closeMenu(player);
            removeHotbarItem(player);
            player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "Rules can only be edited during preparation.",
                    "只能在准备阶段修改规则。"), NamedTextColor.RED));
            return;
        }

        if (slot == COMPANION_SLOT && game.companionBridge().openMenu(player, new GameViewImpl(game))) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.25f);
            return;
        }
        if (slot == COUNTDOWN_CONTROL_SLOT) {
            if (event.isShiftClick()) {
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                game.forceStart(player);
                return;
            }
            final boolean ok = event.isRightClick()
                    ? game.extendCountdown(player, COUNTDOWN_EXTEND_SECONDS)
                    : game.toggleCountdownPause(player);
            if (ok) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.3f);
            }
            return;
        }

        if (slot == PREV_PAGE_SLOT && view.page > 0) {
            view.page--;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.15f);
            render(view, session, player, LocalizedText.lang(player));
            return;
        }
        if (slot == NEXT_PAGE_SLOT) {
            final int total = view.activeTab.applicableOptions(session.getMapId()).size();
            final int totalPages = Math.max(1, (total + CONTENT_COUNT - 1) / CONTENT_COUNT);
            if (view.page + 1 < totalPages) {
                view.page++;
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.25f);
                render(view, session, player, LocalizedText.lang(player));
                return;
            }
        }
        final SettingsTab clickedTab = view.tabSlots.get(slot);
        if (clickedTab != null) {
            if (view.activeTab != clickedTab) {
                view.activeTab = clickedTab;
                view.page = 0;
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
                render(view, session, player, LocalizedText.lang(player));
            }
            return;
        }

        boolean changed = false;
        if (slot == MODE_OFFICIAL_SLOT) {
            changed = session.applyGameplayPreset(GameplayPreset.OFFICIAL);
        } else if (slot == MODE_ENHANCED_SLOT) {
            changed = session.applyGameplayPreset(GameplayPreset.ENHANCED);
        } else if (slot == MODE_ENHANCED_PLUS_SLOT) {
            changed = session.applyGameplayPreset(GameplayPreset.ENHANCED_PLUS);
        } else if (slot == DIFFICULTY_EZ_SLOT || slot == DIFFICULTY_NORMAL_SLOT || slot == DIFFICULTY_RIP_SLOT) {
            final GameDifficulty target = slot == DIFFICULTY_EZ_SLOT ? GameDifficulty.EZ
                    : (slot == DIFFICULTY_NORMAL_SLOT ? GameDifficulty.NORMAL : GameDifficulty.RIP);
            if (game.canChooseDifficulty(player, target)) {
                changed = session.setDifficulty(target);
            } else {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.55f, 1.0f);
            }
        } else {
            final GameplayOption option = view.optionSlots.get(slot);
            if (option != null) {
                changed = session.toggleGameplayOption(option);
            }
        }

        if (changed) {
            game.applySessionWorldDifficulty();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.35f);
            game.refreshHud();
        }
        refreshOpenMenus();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(final InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final MenuView view = openMenus.get(player.getUniqueId());
        if (view != null && view.inventory.equals(event.getView().getTopInventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(final InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            final MenuView view = openMenus.get(player.getUniqueId());
            if (view != null && view.inventory.equals(event.getInventory())) {
                openMenus.remove(player.getUniqueId());
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(final PlayerQuitEvent event) {
        openMenus.remove(event.getPlayer().getUniqueId());
    }

    /** Redraws every currently-open rules menu after a shared session change. */
    public void refreshOpenMenus() {
        final GameSession session = game.currentSession();
        for (final Map.Entry<UUID, MenuView> entry : new ArrayList<>(openMenus.entrySet())) {
            final Player online = Bukkit.getPlayer(entry.getKey());
            if (online == null || !online.isOnline() || session == null
                    || session.getPhase() != GamePhase.COUNTDOWN) {
                continue;
            }
            if (entry.getValue().inventory.equals(online.getOpenInventory().getTopInventory())) {
                render(entry.getValue(), session, online, LocalizedText.lang(online));
            }
        }
        if (session == null || session.getPhase() != GamePhase.COUNTDOWN) {
            closeAll();
        }
    }

    // ------------------------------------------------------------------
    // Cleanup & Item helpers
    // ------------------------------------------------------------------

    /** Closes and removes everything belonging to the preparation phase. */
    public void closeAll() {
        for (final UUID id : new ArrayList<>(openMenus.keySet())) {
            final Player online = Bukkit.getPlayer(id);
            final MenuView view = openMenus.remove(id);
            if (online == null) {
                continue;
            }
            if (view != null && view.inventory.equals(online.getOpenInventory().getTopInventory())) {
                online.closeInventory();
            }
            removeHotbarItem(online);
        }
        final GameSession session = game.currentSession();
        if (session != null) {
            for (final GamePlayer gp : session.getPlayers()) {
                final Player online = Bukkit.getPlayer(gp.getUuid());
                if (online != null) {
                    removeHotbarItem(online);
                }
            }
        }
    }

    public void releaseFor(final Player player) {
        closeMenu(player);
        removeHotbarItem(player);
    }

    public void closeMenu(final Player player) {
        if (player == null) {
            return;
        }
        final MenuView view = openMenus.remove(player.getUniqueId());
        if (view != null && view.inventory.equals(player.getOpenInventory().getTopInventory())) {
            player.closeInventory();
        }
    }

    public void removeHotbarItem(final Player player) {
        if (player == null) {
            return;
        }
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            final ItemStack item = player.getInventory().getItem(slot);
            if (isSettingsItem(item)) {
                player.getInventory().setItem(slot, null);
            }
        }
    }

    private static ItemStack filler(final Material material) {
        final ItemStack stack = new ItemStack(material);
        hideTooltip(stack);
        return stack;
    }

    /** Sets {@code minecraft:tooltip_display{hide_tooltip:true}} so empty filler slots show no hover box. */
    public static void hideTooltip(final ItemStack stack) {
        if (stack == null) {
            return;
        }
        try {
            stack.setData(io.papermc.paper.datacomponent.DataComponentTypes.TOOLTIP_DISPLAY,
                    io.papermc.paper.datacomponent.item.TooltipDisplay.tooltipDisplay()
                            .hideTooltip(true)
                            .build());
        } catch (final Throwable ignored) {
        }
    }

    private static Component line(final String text, final NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static void addLoreLines(final List<Component> lore, final String text, final NamedTextColor color) {
        if (text == null) {
            return;
        }
        for (final String row : text.split("\\R", -1)) {
            lore.add(line(row, color));
        }
    }

    private static final java.lang.reflect.Method TOOLTIP_SPLIT_LINES = findTooltipSplitLinesMethod();

    private static java.lang.reflect.Method findTooltipSplitLinesMethod() {
        try {
            return io.papermc.paper.datacomponent.item.TooltipDisplay.Builder.class
                    .getMethod("splitLines", boolean.class);
        } catch (final Throwable ignored) {
            return null;
        }
    }

    /** Sets {@code minecraft:tooltip_display{split_lines:false}} on Paper 26.4.1+ to prevent ugly tooltip wrapping. */
    public static void disableTooltipLineWrap(final ItemStack stack) {
        if (stack == null || TOOLTIP_SPLIT_LINES == null) {
            return;
        }
        try {
            final io.papermc.paper.datacomponent.item.TooltipDisplay existing =
                    stack.getData(io.papermc.paper.datacomponent.DataComponentTypes.TOOLTIP_DISPLAY);
            final io.papermc.paper.datacomponent.item.TooltipDisplay.Builder builder =
                    io.papermc.paper.datacomponent.item.TooltipDisplay.tooltipDisplay();
            if (existing != null) {
                builder.hideTooltip(existing.hideTooltip());
                builder.hiddenComponents(existing.hiddenComponents());
            }
            TOOLTIP_SPLIT_LINES.invoke(builder, Boolean.FALSE);
            stack.setData(io.papermc.paper.datacomponent.DataComponentTypes.TOOLTIP_DISPLAY, builder.build());
        } catch (final Throwable ignored) {
        }
    }

    private static void addGlint(final ItemStack stack) {
        final ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
            stack.setItemMeta(meta);
        }
        disableTooltipLineWrap(stack);
    }

    private static ItemStack menuItem(final Material material, final String name,
                                      final NamedTextColor color, final List<Component> lore) {
        final ItemStack stack = new ItemStack(material);
        final ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
            if (lore != null && !lore.isEmpty()) {
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.values());
            stack.setItemMeta(meta);
        }
        disableTooltipLineWrap(stack);
        return stack;
    }
}
