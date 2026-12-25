package io.github.zombiesaa.runtime;
import io.github.zombiesaa.core.session.MapDifficultyRules;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.GameplayPreset;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.core.session.GameplayOption;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GameDifficulty;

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
 * Preparation/countdown-only settings UI for the per-session gameplay rules.
 *
 * <p>A right-clickable settings item is placed in the centre slot
 * {@link HotbarLayout#CENTER_SLOT}
 * during COUNTDOWN. The 45-slot menu renders the current session snapshot,
 * offers Official / Enhanced preset buttons and the independently toggleable
 * options applicable to this map. Every change mutates only {@link GameSession} while still in
 * COUNTDOWN; once round one starts the item is removed, the menu is closed and
 * {@link GameSession} freezes the snapshot. All clicks in the menu, including
 * bottom-inventory/shift/number/drop actions, are cancelled.</p>
 */
public final class GameSettingsMenu implements Listener {
    private static final int MENU_SIZE = 45;
    private static final int INFO_SLOT = 4;
    private static final int OFFICIAL_SLOT = 11;
    private static final int ENHANCED_SLOT = 15;
    private static final int OPTIONS_START = 18;
    private static final int CLOSE_SLOT = 31;
    private static final int DIFFICULTY_LABEL_SLOT = 36;
    private static final int DIFFICULTY_EZ_SLOT = 38;
    private static final int DIFFICULTY_NORMAL_SLOT = 40;
    private static final int DIFFICULTY_RIP_SLOT = 42;

    private final GameManager game;
    private final NamespacedKey settingsItemKey;
    private final Map<UUID, Inventory> openMenus = new HashMap<>();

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
                || session.getPlayer(player.getUniqueId()) == null) {
            return;
        }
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
                List.of(
                        Component.text(TextLang.pick(lang,
                                "Right-click during preparation to choose the preset and rules.",
                                "准备阶段右键打开，可切换预设并单独开关玩法规则。"),
                                NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang,
                                "Shared by the whole game and locked when round 1 starts.",
                                "全队共享；第 1 回合开始后锁定。"), NamedTextColor.DARK_GRAY)));
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(settingsItemKey, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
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

    private void open(final Player player, final GameSession session) {
        final Inventory inventory = Bukkit.createInventory(null, MENU_SIZE,
                Component.text(TextLang.pick(LocalizedText.lang(player),
                        "Zombies · Game Settings", "僵尸末日 · 游戏设置"), NamedTextColor.DARK_PURPLE));
        openMenus.put(player.getUniqueId(), inventory);
        render(inventory, session, player, LocalizedText.lang(player));
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.55f, 1.25f);
    }

    private void render(final Inventory inventory, final GameSession session,
                        final Player viewer, final String lang) {
        final GameplayOptions options = session.getGameplayOptions();
        final GameplayPreset currentPreset = options.matchingPreset();
        for (int slot = 0; slot < MENU_SIZE; slot++) {
            inventory.setItem(slot, filler());
        }
        inventory.setItem(INFO_SLOT, infoItem(session, currentPreset, lang));
        inventory.setItem(OFFICIAL_SLOT, presetItem(GameplayPreset.OFFICIAL, currentPreset, lang,
                session.getMapId()));
        inventory.setItem(ENHANCED_SLOT, presetItem(GameplayPreset.ENHANCED, currentPreset, lang,
                session.getMapId()));
        final List<GameplayOption> values = GameplayOption.forMap(session.getMapId());
        for (int i = 0; i < values.size() && OPTIONS_START + i < MENU_SIZE; i++) {
            final GameplayOption option = values.get(i);
            inventory.setItem(OPTIONS_START + i, optionItem(option, options.isEnabled(option), lang));
        }
        renderDifficulty(inventory, session, viewer, lang);
        inventory.setItem(CLOSE_SLOT, menuItem(Material.BARRIER,
                TextLang.pick(lang, "Close", "关闭"),
                List.of(Component.text(TextLang.pick(lang,
                        "Keep the current settings and return to the game.",
                        "保留当前设置并返回游戏。"), NamedTextColor.GRAY))));
    }

    private static ItemStack filler() {
        return menuItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
    }

    private static ItemStack infoItem(final GameSession session, final GameplayPreset preset,
                                      final String lang) {
        final String current = preset == GameplayPreset.OFFICIAL
                ? TextLang.pick(lang, "Official (default)", "官方（默认）")
                : preset == GameplayPreset.ENHANCED
                        ? "Enhanced"
                        : TextLang.pick(lang, "Custom", "自定义");
        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text(TextLang.pick(lang, "Current preset: ", "当前预设："), NamedTextColor.GRAY)
                .append(Component.text(current, NamedTextColor.GREEN)));
        if (MapDifficultyRules.supportsDifficultySelection(session.getMapId())) {
            lore.add(Component.text(TextLang.pick(lang, "Difficulty: ", "难度："), NamedTextColor.GRAY)
                    .append(Component.text(difficultyName(session.getDifficulty(), lang),
                            NamedTextColor.GREEN)));
        }
        lore.add(Component.text(TextLang.pick(lang,
                "Changes are shared by the team and apply immediately.",
                "修改对全队生效并立即应用。"), NamedTextColor.GRAY));
        lore.add(Component.text(TextLang.pick(lang,
                "Locked automatically when round 1 starts.",
                "第 1 回合开始后自动锁定。"), NamedTextColor.DARK_GRAY));
        return menuItem(Material.PAPER,
                TextLang.pick(lang, "Current Rules", "当前规则"), lore);
    }

    private static ItemStack presetItem(final GameplayPreset preset,
                                        final GameplayPreset active, final String lang,
                                        final String mapId) {
        final boolean selected = preset == active;
        final String name = preset == GameplayPreset.OFFICIAL
                ? TextLang.pick(lang, "Official (default)", "官方（默认）")
                : TextLang.pick(lang, "Enhanced (current)", "Enhanced（当前）");
        final List<Component> lore = new ArrayList<>();
        lore.add(Component.text(selected
                ? TextLang.pick(lang, "▶ Currently selected", "▶ 当前已选")
                : TextLang.pick(lang, "Click to apply this preset", "点击应用此预设"),
                selected ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        if (preset == GameplayPreset.OFFICIAL) {
            addLoreLines(lore, TextLang.pick(lang,
                    "50% block; one-hit Zapper bounces;\n"
                            + "manual shotgun pellets; one Double Gold / Carpenter per round;\n"
                            + "Ultimate Perk off; 1.5x crits; crit armor bypass on; Zapper auto-aim off;\n"
                            + "no Lucky Chest remaining-draw hint.",
                    "50% 格挡；电击枪每目标单次弹射；\n"
                            + "霰弹枪逐弹丸射线；双倍金币/木匠每回合各一次；\n"
                            + "终极 Perk 关闭；暴击 1.5×；暴击破甲开；电击枪自瞄关；\n"
                            + "不提示幸运箱剩余次数。"),
                    NamedTextColor.GRAY);
        } else {
            addLoreLines(lore, TextLang.pick(lang,
                    "Full block; repeat Zapper bounces;\n"
                            + "shotgun auto-targeting; repeat Double Gold / Carpenter;\n"
                            + "Ultimate Perk on; 2.0x crits; crit armor bypass on; Zapper auto-aim off;\n"
                            + "Lucky Chest remaining-draw hint on.",
                    "剑格挡 100%；电击枪重复弹射；\n"
                            + "霰弹枪自瞄；双倍金币/木匠可重复掉落；\n"
                            + "终极 Perk 开启；暴击 2.0×；暴击破甲开；电击枪自瞄关；\n"
                            + "显示幸运箱剩余次数。"),
                    NamedTextColor.GRAY);
        }
        if (GameplayOption.BLACK_HOLE_HIT_GOLD.appliesTo(mapId)) {
            lore.add(Component.text(TextLang.pick(lang,
                    preset == GameplayPreset.ENHANCED
                            ? "Black Hole Gun hit gold: on (remake-only)."
                            : "Black Hole Gun hit gold: off (official).",
                    preset == GameplayPreset.ENHANCED
                            ? "黑洞枪命中金币：开启（仅 remake）。"
                            : "黑洞枪命中金币：关闭（官方）。"), NamedTextColor.GRAY));
            lore.add(Component.text(TextLang.pick(lang,
                    preset == GameplayPreset.ENHANCED
                            ? "Black Hole trajectory: straight line (remake-only)."
                            : "Black Hole trajectory: ballistic projectile.",
                    preset == GameplayPreset.ENHANCED
                            ? "黑洞枪弹道：直线（仅 remake）。"
                            : "黑洞枪弹道：抛射物弧线。"), NamedTextColor.GRAY));
        }
        if (GameplayOption.SPACE_BLASTER_TIMER_JITTER.appliesTo(mapId)) {
            lore.add(Component.text(TextLang.pick(lang,
                    preset == GameplayPreset.ENHANCED
                            ? "Space Blaster timer: ±0.3 s jitter (Enhanced)."
                            : "Space Blaster timer: fixed intervals (official).",
                    preset == GameplayPreset.ENHANCED
                            ? "太空射手 Timer：±0.3 s 浮动（Enhanced）。"
                            : "太空射手 Timer：固定间隔（官方）。"), NamedTextColor.GRAY));
        }
        return menuItem(selected ? Material.ENCHANTED_BOOK : Material.BOOK,
                (selected ? "▶ " : "") + name, lore);
    }

    private static String difficultyName(final GameDifficulty difficulty, final String lang) {
        return switch (difficulty) {
            case EZ -> TextLang.pick(lang, "EZ", "EZ 模式");
            case NORMAL -> TextLang.pick(lang, "Normal", "普通模式");
            case RIP -> TextLang.pick(lang, "RIP", "RIP");
        };
    }

    /**
     * Difficulty row for every known map (including AA): EZ / Normal / RIP.
     * Normal and RIP keep the host/party-size gates; EZ is always available.
     */
    private void renderDifficulty(final Inventory inventory, final GameSession session,
                                  final Player viewer, final String lang) {
        if (!MapDifficultyRules.supportsDifficultySelection(session.getMapId())) {
            return;
        }
        inventory.setItem(DIFFICULTY_LABEL_SLOT, menuItem(Material.NETHER_STAR,
                TextLang.pick(lang, "Difficulty", "难度"),
                List.of(
                        Component.text(TextLang.pick(lang,
                                "EZ / Normal / RIP follow the official map rules.",
                                "EZ / 普通 / RIP 按各张地图的官方规则启用。"),
                                NamedTextColor.GRAY),
                        Component.text(TextLang.pick(lang,
                                "Only the party leader can change it; Normal/RIP need 3+ players.",
                                "只有队长可以更改；普通/RIP 需要至少 3 人同队。"),
                                NamedTextColor.GRAY))));
        inventory.setItem(DIFFICULTY_EZ_SLOT,
                difficultyItem(session, viewer, GameDifficulty.EZ, lang));
        inventory.setItem(DIFFICULTY_NORMAL_SLOT,
                difficultyItem(session, viewer, GameDifficulty.NORMAL, lang));
        inventory.setItem(DIFFICULTY_RIP_SLOT,
                difficultyItem(session, viewer, GameDifficulty.RIP, lang));
    }

    private ItemStack difficultyItem(final GameSession session, final Player viewer,
                                     final GameDifficulty target, final String lang) {
        final boolean selected = session.getDifficulty() == target;
        final boolean canChoose = game.canChooseDifficulty(viewer, target);
        final boolean leader = game.difficultyLeaderId() == null
                || game.difficultyLeaderId().equals(viewer.getUniqueId());
        final Material material = selected ? Material.ENCHANTED_BOOK
                : canChoose ? Material.BOOK : Material.BARRIER;
        final List<Component> lore = new ArrayList<>();
        if (selected) {
            lore.add(Component.text(TextLang.pick(lang, "▶ Current difficulty", "▶ 当前难度"),
                    NamedTextColor.GREEN));
        } else if (canChoose) {
            lore.add(Component.text(TextLang.pick(lang, "Click to select", "点击选择"),
                    NamedTextColor.YELLOW));
        } else {
            final String reason;
            if (!leader) {
                reason = TextLang.pick(lang,
                        "Only the party leader can change the difficulty.",
                        "只有队长（host）可以更改难度。");
            } else if (session.isDifficultyLocked()) {
                reason = TextLang.pick(lang,
                        "The party fell below 3 players; the chosen difficulty is kept and locked.",
                        "队伍人数已不足 3 人；当前难度保留，但无法再更改。");
            } else {
                reason = TextLang.pick(lang,
                        "Normal and RIP require a party of at least 3 players at game start.",
                        "普通与 RIP 需要开局时至少 3 人同队。");
            }
            addLoreLines(lore, reason, NamedTextColor.RED);
        }
        addLoreLines(lore, switch (target) {
            case EZ -> TextLang.pick(lang,
                    "Easy world difficulty; permanent Resistance I (20%);\n"
                            + "Regen III out of combat, II after a hit;\n"
                            + "AA keeps only 75 rounds (105 becomes 71-75).",
                    "世界难度为简单；常驻抗性提升 I（20% 减伤）；\n"
                            + "脱战恢复 III，受击后直接降为 II；\n"
                            + "AA 仅保留 75 回合（原 101-105 变为 71-75）。");
            case NORMAL -> TextLang.pick(lang,
                    "Normal world difficulty; the standard full 105-round flow.\n"
                            + "Regen III out of combat, I after a hit.",
                    "世界难度为普通；标准完整 105 回合流程。\n"
                            + "脱战恢复 III，受击后直接降为 I。");
            case RIP -> TextLang.pick(lang,
                    "Hard world difficulty; mobs deal 1.5x damage.\n"
                            + "Pig zombie enrages at half health; Eye Hunter moves and shoots;\n"
                            + "Charged Creeper centre is lethal; The Old One may hold a diamond axe.\n"
                            + "Regen III out of combat, I after a hit.",
                    "世界难度为困难；怪物伤害 1.5 倍。\n"
                            + "僵尸猪人半血激怒；眼球猎手边走边射；\n"
                            + "高压苦力怕中心可秒杀；长者 6.66% 持钻石斧。\n"
                            + "脱战恢复 III，受击后直接降为 I。");
        }, NamedTextColor.GRAY);
        return menuItem(material,
                (selected ? "▶ " : "") + difficultyName(target, lang), lore);
    }

    private static ItemStack optionItem(final GameplayOption option, final boolean enabled,
                                        final String lang) {
        final Material material;
        if (option == GameplayOption.ULTIMATE_PERK) {
            material = enabled ? Material.NETHER_STAR : Material.BARRIER;
        } else {
            material = enabled ? Material.LIME_DYE : Material.GRAY_DYE;
        }
        final List<Component> lore = new ArrayList<>();
        final String value = option == GameplayOption.ENHANCED_CRIT_DAMAGE
                ? (enabled ? "2.0x" : "1.5x")
                : (enabled ? TextLang.pick(lang, "ON", "开启")
                        : TextLang.pick(lang, "OFF", "关闭"));
        lore.add(Component.text(TextLang.pick(lang, "Value: ", "当前值："), NamedTextColor.GRAY)
                .append(Component.text(value, enabled ? NamedTextColor.GREEN : NamedTextColor.YELLOW)));
        addLoreLines(lore, optionDescription(option, enabled, lang), NamedTextColor.GRAY);
        lore.add(Component.text(TextLang.pick(lang,
                "Click to toggle",
                "点击切换"), NamedTextColor.YELLOW));
        return menuItem(material,
                optionName(option, lang), lore);
    }

    private static String optionName(final GameplayOption option, final String lang) {
        return switch (option) {
            case ENHANCED_SWORD_BLOCK -> TextLang.pick(lang, "Knife Block 100%", "剑格挡 100%");
            case ZAPPER_REPEAT_HITS -> TextLang.pick(lang, "Zapper Repeat Hits", "电击枪弹射补足");
            case SHOTGUN_AUTO_AIM -> TextLang.pick(lang, "Shotgun Auto-Targeting", "霰弹枪自瞄");
            case REPEAT_ROUND_POWER_UPS -> TextLang.pick(lang,
                    "Repeat Double Gold / Carpenter", "双倍金币/木匠可重复掉落");
            case ZAPPER_AUTO_AIM -> TextLang.pick(lang, "Zapper Auto-Aim", "电击枪自瞄");
            case ULTIMATE_PERK -> TextLang.pick(lang, "Ultimate Perk", "终极 Perk");
            case ENHANCED_CRIT_DAMAGE -> TextLang.pick(lang,
                    "Critical Damage 2.0x", "暴击伤害 2.0x");
            case CRIT_ARMOR_BYPASS -> TextLang.pick(lang,
                    "Critical Armor Bypass", "暴击无视护甲");
            case LUCKY_CHEST_USES_HINT -> TextLang.pick(lang,
                    "Show Lucky Chest Draws Left", "显示幸运箱剩余次数");
            case BLACK_HOLE_HIT_GOLD -> TextLang.pick(lang,
                    "Black Hole Gun Hit Gold (Remake-only)",
                    "黑洞枪命中金币（仅 remake）");
            case BLACK_HOLE_STRAIGHT_TRAJECTORY -> TextLang.pick(lang,
                    "Black Hole Gun Straight Trajectory (Remake-only)",
                    "黑洞枪直线弹道（仅 remake）");
            case SPACE_BLASTER_TIMER_JITTER -> TextLang.pick(lang,
                    "Space Blaster Timer Jitter (AA)",
                    "太空射手 Timer 浮动（仅 AA）");
        };
    }

    private static String optionDescription(final GameplayOption option, final boolean enabled,
                                            final String lang) {
        return switch (option) {
            case ENHANCED_SWORD_BLOCK -> enabled
                    ? TextLang.pick(lang,
                            "Current shield-style block stacks with armor\n"
                                    + "and can reach full immunity.",
                            "保留当前盾式格挡与护甲叠加，\n高护甲时可完全免伤。")
                    : TextLang.pick(lang,
                            "Official: blocking removes 50% of damage,\n"
                                    + "then armor applies to the remainder.",
                            "官方：格挡先免伤 50%，\n剩余伤害再计算护甲。");
            case ZAPPER_REPEAT_HITS -> enabled
                    ? TextLang.pick(lang,
                            "One target can be hit 2x (base) / 3x (Ultimate)\nper trigger pull.",
                            "同一目标每次扳机最多受击 2 次（基础）/\n3 次（终极）。")
                    : TextLang.pick(lang,
                            "Official: each target can be hit only once\nper trigger pull.",
                            "官方：每次扳机每个目标\n只受击 1 次。");
            case SHOTGUN_AUTO_AIM -> enabled
                    ? TextLang.pick(lang,
                            "Targets in the cone are selected automatically\nand receive the pellets.",
                            "自动选取前方扇形内目标，\n并分配全部弹丸。")
                    : TextLang.pick(lang,
                            "Official: every pellet is an independent spread ray;\nonly real hits settle.",
                            "官方：每粒弹丸独立散射射线，\n只结算真正命中的目标。");
            case REPEAT_ROUND_POWER_UPS -> enabled
                    ? TextLang.pick(lang,
                            "Double Gold and Carpenter may drop\nmultiple times in one round.",
                            "同一回合可多次随机掉落\n双倍金币和木匠。")
                    : TextLang.pick(lang,
                            "Official: Double Gold and Carpenter can each drop\nat most once per round.",
                            "官方：双倍金币与木匠\n每回合各最多随机掉落一次。");
            case ZAPPER_AUTO_AIM -> enabled
                    ? TextLang.pick(lang,
                            "If the crosshair misses, lock the nearest zombie\nin a 25-degree cone.",
                            "准星未命中时，自动锁定 25°\n前方扇形内最近的僵尸。")
                    : TextLang.pick(lang,
                            "Off: only a direct crosshair hit\ntriggers the Zapper.",
                            "关闭：只有准星直接命中的目标\n才会触发。");
            case ULTIMATE_PERK -> enabled
                    ? TextLang.pick(lang,
                            "This game only: buy in the Perk Vending Machine\nafter 4/4 diamond; kept through death and rejoin.",
                            "仅本局有效：集齐 4/4 钻石套后\n可在售货机购买；死亡与退出重连后保留。")
                    : TextLang.pick(lang,
                            "Disabled in the vending machine;\ncannot be bought or granted.",
                            "在自动售货机中禁用，\n不可购买或发放。");
            case ENHANCED_CRIT_DAMAGE -> enabled
                    ? TextLang.pick(lang,
                            "Enhanced critical hits deal\n2.0x base damage.",
                            "Enhanced 暴击造成\n2.0 倍基础伤害。")
                    : TextLang.pick(lang,
                            "Official critical hits deal\n1.5x base damage.",
                            "官方暴击造成\n1.5 倍基础伤害。");
            case CRIT_ARMOR_BYPASS -> enabled
                    ? TextLang.pick(lang,
                            "Critical damage completely ignores\nenemy armor and defense.",
                            "暴击伤害完全无视\n敌方护甲与防御。")
                    : TextLang.pick(lang,
                            "Critical hits keep their multiplier\nbut take normal armor reduction.",
                            "暴击保留倍率，\n但仍按正常护甲规则减伤。");
            case LUCKY_CHEST_USES_HINT -> enabled
                    ? TextLang.pick(lang,
                            "Show the remaining draws in the claim\nmessage for finite Lucky Chests.",
                            "领取提示中显示有限次数幸运箱\n的剩余可抽取次数（辅助 mod 风格）。")
                    : TextLang.pick(lang,
                            "Official: no remaining-draw hint is shown,\nnot even for AA's unlimited chest.",
                            "官方：不提示剩余可抽取次数，\nAA 无限抽取宝箱同样不提示。");
            case BLACK_HOLE_HIT_GOLD -> enabled
                    ? TextLang.pick(lang,
                            "Remake-only extra, Prison only: each enemy hit\nby the Black Hole explosion grants 20 gold.",
                            "仅 remake / 仅 Prison：黑洞爆炸命中的每个敌人\n额外给予 20 金币。")
                    : TextLang.pick(lang,
                            "Official: the Black Hole Gun grants no hit gold.",
                            "官方：黑洞枪不给予命中金币。");
            case BLACK_HOLE_STRAIGHT_TRAJECTORY -> enabled
                    ? TextLang.pick(lang,
                            "Remake-only extra, Prison only: no gravity or drag;\nthe projectile flies straight at constant speed.",
                            "仅 remake / 仅 Prison：无重力、无阻力，\n抛射物保持恒速沿直线飞行。")
                    : TextLang.pick(lang,
                            "Official-style approximation: gravity and drag bend\nthe projectile [remake values].",
                            "官方风格近似：抛射物受重力和阻力影响\n（数值为 remake）。");
            case SPACE_BLASTER_TIMER_JITTER -> enabled
                    ? TextLang.pick(lang,
                            "Enhanced, AA only: every Space Blaster / Mini timer\nrolls a uniform ±0.3 s jitter around its base interval.",
                            "Enhanced / 仅 AA：普通与迷你太空射手的每个 Timer\n在基础间隔上均匀随机浮动 ±0.3 s。")
                    : TextLang.pick(lang,
                            "Official, AA only: fixed 4.5 s (Space Blaster) /\n1.5 s (Mini Space Blaster) timers, no jitter.",
                            "官方 / 仅 AA：固定间隔（普通 4.5 s /\n迷你 1.5 s），不浮动。");
        };
    }

    /** Adds a multi-line description as separate item-lore lines instead of one long line. */
    private static void addLoreLines(final List<Component> lore, final String text,
                                     final NamedTextColor color) {
        if (text == null) {
            return;
        }
        for (final String line : text.split("\\R", -1)) {
            lore.add(Component.text(line, color));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(final InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final Inventory menu = openMenus.get(player.getUniqueId());
        if (menu == null || !menu.equals(event.getView().getTopInventory())) {
            return;
        }
        // Cancel every click while our menu is open, including the player's
        // bottom inventory, shift-clicks, number keys, drops and double-clicks.
        event.setCancelled(true);
        if (event.getClickedInventory() == null || !menu.equals(event.getClickedInventory())) {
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
        boolean changed = false;
        if (slot == OFFICIAL_SLOT) {
            changed = session.applyGameplayPreset(GameplayPreset.OFFICIAL);
        } else if (slot == ENHANCED_SLOT) {
            changed = session.applyGameplayPreset(GameplayPreset.ENHANCED);
        } else if (slot >= OPTIONS_START
                && slot < OPTIONS_START + GameplayOption.forMap(session.getMapId()).size()) {
            final List<GameplayOption> options = GameplayOption.forMap(session.getMapId());
            final int optionIndex = slot - OPTIONS_START;
            if (optionIndex < options.size()) {
                changed = session.toggleGameplayOption(options.get(optionIndex));
            }
        } else if (slot == DIFFICULTY_EZ_SLOT || slot == DIFFICULTY_NORMAL_SLOT
                || slot == DIFFICULTY_RIP_SLOT) {
            final GameDifficulty target = slot == DIFFICULTY_EZ_SLOT
                    ? GameDifficulty.EZ
                    : slot == DIFFICULTY_NORMAL_SLOT ? GameDifficulty.NORMAL : GameDifficulty.RIP;
            if (game.canChooseDifficulty(player, target)) {
                changed = session.setDifficulty(target);
            }
        } else if (slot == CLOSE_SLOT) {
            closeMenu(player);
            return;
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

    /** Redraws every currently-open rules menu after a shared session change. */
    public void refreshOpenMenus() {
        final GameSession session = game.currentSession();
        for (final Map.Entry<UUID, Inventory> entry : new ArrayList<>(openMenus.entrySet())) {
            final Player online = Bukkit.getPlayer(entry.getKey());
            if (online == null || !online.isOnline() || session == null
                    || session.getPhase() != GamePhase.COUNTDOWN) {
                continue;
            }
            if (entry.getValue().equals(online.getOpenInventory().getTopInventory())) {
                render(entry.getValue(), session, online, LocalizedText.lang(online));
            }
        }
        if (session == null || session.getPhase() != GamePhase.COUNTDOWN) {
            closeAll();
        }
    }

    // ------------------------------------------------------------------
    // Cleanup
    // ------------------------------------------------------------------

    /** Closes and removes everything belonging to the preparation phase. */
    public void closeAll() {
        for (final UUID id : new ArrayList<>(openMenus.keySet())) {
            final Player online = Bukkit.getPlayer(id);
            final Inventory menu = openMenus.remove(id);
            if (online == null) {
                continue;
            }
            if (menu != null && menu.equals(online.getOpenInventory().getTopInventory())) {
                online.closeInventory();
            }
            removeHotbarItem(online);
        }
        for (final Player online : Bukkit.getOnlinePlayers()) {
            removeHotbarItem(online);
        }
    }

    private void closeMenu(final Player player) {
        final Inventory menu = openMenus.remove(player.getUniqueId());
        if (menu != null && menu.equals(player.getOpenInventory().getTopInventory())) {
            player.closeInventory();
        }
    }

    /** Releases one player's settings UI/hotbar item when they leave COUNTDOWN early. */
    public void releaseFor(final Player player) {
        if (player == null) {
            return;
        }
        closeMenu(player);
        removeHotbarItem(player);
    }

    private void removeHotbarItem(final Player player) {
        if (player == null) {
            return;
        }
        final ItemStack inSlot = player.getInventory().getItem(HotbarLayout.CENTER_SLOT);
        if (isSettingsItem(inSlot)) {
            player.getInventory().setItem(HotbarLayout.CENTER_SLOT, null);
            if (player.getInventory().getHeldItemSlot() == HotbarLayout.CENTER_SLOT) {
                player.getInventory().setHeldItemSlot(HotbarLayout.FIRST_GUN_SLOT);
            }
        }
    }

    private static ItemStack menuItem(final Material material, final String name,
                                      final List<Component> lore) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(lore.stream().map(line -> line.decoration(TextDecoration.ITALIC, false)).toList());
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }
}
