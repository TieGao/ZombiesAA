package io.github.zombiesaa.runtime.admin;
import io.github.zombiesaa.core.session.DifficultyRoundRules;

import io.github.zombiesaa.core.session.*;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.WeaponSlotRules;
import io.github.zombiesaa.components.LuckyChestMachine;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.components.PowerUpService;
import io.github.zombiesaa.core.content.LuckyReward;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.map.PowerUpPattern;

import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.MapRuleResolver;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.zombie.CubeGroundMovement;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.zombie.ZombieAppearance;
import io.github.zombiesaa.zombie.VanillaMobVariants;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.AbstractSkeleton;
import io.github.zombiesaa.compat.CubeMobCompat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Admin/debug commands ({@code /zombies debug ...}) used for acceptance tests.
 */

public final class AdminDebugService {

    /**
     * Port to the one live runtime (GameManager). The service stores no
     * session/map/weapon state of its own; every read goes through this host.
     */
    private final AdminDebugHost host;

    public AdminDebugService(final AdminDebugHost host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }
    // ----------------------------------------------------- test/admin helpers

    /**
     * Admin-only M2 verification helper: adds gold directly (legacy 3-arg overload).
     */
    public void debugGold(final CommandSender sender, final String playerName, final long amount) {
        debugGold(sender, playerName, "add", Long.toString(amount));
    }

    /**
     * Reworked {@code /zb debug gold} &amp; {@code /gold} command:
     * supports target selectors ({@code @a}, {@code *}, {@code everyone}, {@code @s},
     * {@code @p}, {@code @r}, or Bukkit entity selectors) and player names, plus
     * explicit {@code set} / {@code add} / {@code remove} actions or legacy direct amount
     * (treated as {@code add}).
     */
    public void debugGold(final CommandSender sender, final String targetArg,
                          final String actionOrAmount, final String maybeAmount) {
        final GameSession session = host.session();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            i18nSend(sender, NamedTextColor.RED,
                    "No RUNNING game to modify gold in.", "当前没有进行中的对局，无法修改金币。");
            return;
        }
        final String action;
        final String amountRaw;
        if (maybeAmount == null) {
            action = "add";
            amountRaw = actionOrAmount;
        } else {
            action = actionOrAmount == null ? "" : actionOrAmount.trim().toLowerCase(Locale.ROOT);
            amountRaw = maybeAmount;
        }
        if (!action.equals("set") && !action.equals("add") && !action.equals("remove")) {
            i18nSend(sender, NamedTextColor.YELLOW,
                    "Usage: /gold <target|@a|*|everyone> [set|add|remove] <amount>",
                    "用法：/gold <目标|@a|*|everyone> [set|add|remove] <数量>");
            return;
        }
        final long amount;
        try {
            amount = Long.parseLong(amountRaw == null ? "" : amountRaw.trim());
        } catch (final NumberFormatException ex) {
            i18nSend(sender, NamedTextColor.RED,
                    "Gold amount must be an integer.", "金币数量必须是整数。");
            return;
        }
        final long minAmount = action.equals("set") ? 0L : 1L;
        if (amount < minAmount || amount > 10_000_000L) {
            i18nSendf(sender, NamedTextColor.RED,
                    "Amount must be between {0} and 10000000.",
                    "数量必须在 {0} 到 10000000 之间。", minAmount);
            return;
        }
        final List<GamePlayer> targets = resolveGoldTargets(sender, session, targetArg);
        if (targets.isEmpty()) {
            i18nSendf(sender, NamedTextColor.RED,
                    "No active game player matched target: {0}",
                    "当前对局中没有匹配到目标玩家：{0}", targetArg);
            return;
        }
        for (final GamePlayer gp : targets) {
            switch (action) {
                case "set" -> gp.setGold(amount);
                case "add" -> gp.addGold(amount);
                case "remove" -> gp.removeGold(amount);
                default -> { }
            }
            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online != null && online.isOnline()) {
                switch (action) {
                    case "set" -> i18nFeedbackf(online, NamedTextColor.GOLD,
                            "Gold set to {0} G (admin)", "金币已设为 {0} 金币（管理员）", gp.getGold());
                    case "add" -> i18nFeedbackf(online, NamedTextColor.GOLD,
                            "+{0} G (admin)", "+{0} 金币（管理员）", amount);
                    case "remove" -> i18nFeedbackf(online, NamedTextColor.GOLD,
                            "-{0} G (admin)", "-{0} 金币（管理员）", amount);
                    default -> { }
                }
            }
        }
        if (targets.size() == 1) {
            final GamePlayer gp = targets.get(0);
            switch (action) {
                case "set" -> i18nSendf(sender, NamedTextColor.GREEN,
                        "Set {0}'s gold to {1} G.", "已将 {0} 的金币设为 {1} 金币。",
                        gp.getName(), gp.getGold());
                case "add" -> i18nSendf(sender, NamedTextColor.GREEN,
                        "Added {0} G to {1} (now {2} G).", "已向 {1} 添加 {0} 金币（当前 {2} 金币）。",
                        amount, gp.getName(), gp.getGold());
                case "remove" -> i18nSendf(sender, NamedTextColor.GREEN,
                        "Removed {0} G from {1} (now {2} G).", "已从 {1} 扣除 {0} 金币（当前 {2} 金币）。",
                        amount, gp.getName(), gp.getGold());
                default -> { }
            }
        } else {
            switch (action) {
                case "set" -> i18nSendf(sender, NamedTextColor.GREEN,
                        "Set gold of {0} player(s) to {1} G.", "已将 {0} 名玩家的金币设为 {1} 金币。",
                        targets.size(), amount);
                case "add" -> i18nSendf(sender, NamedTextColor.GREEN,
                        "Added {0} G to {1} player(s).", "已向 {1} 名玩家各添加 {0} 金币。",
                        amount, targets.size());
                case "remove" -> i18nSendf(sender, NamedTextColor.GREEN,
                        "Removed {0} G from {1} player(s).", "已从 {1} 名玩家各扣除 {0} 金币。",
                        amount, targets.size());
                default -> { }
            }
        }
        host.refreshHud();
    }

    private static List<GamePlayer> resolveGoldTargets(final CommandSender sender,
                                                       final GameSession session,
                                                       final String rawTarget) {
        if (rawTarget == null || rawTarget.isBlank()) {
            return List.of();
        }
        final String token = rawTarget.trim();
        final String lower = token.toLowerCase(Locale.ROOT);
        if (lower.equals("*") || lower.equals("everyone") || lower.equals("@a")) {
            return new ArrayList<>(session.getPlayers());
        }
        if (lower.equals("@s")) {
            if (sender instanceof Player p) {
                final GamePlayer gp = session.getPlayer(p.getUniqueId());
                return gp == null ? List.of() : List.of(gp);
            }
            return List.of();
        }
        if (token.startsWith("@")) {
            final List<GamePlayer> matched = new ArrayList<>();
            final Set<UUID> seen = new HashSet<>();
            try {
                for (final Entity entity : Bukkit.selectEntities(sender, token)) {
                    if (entity instanceof Player p && seen.add(p.getUniqueId())) {
                        final GamePlayer gp = session.getPlayer(p.getUniqueId());
                        if (gp != null) {
                            matched.add(gp);
                        }
                    }
                }
            } catch (final IllegalArgumentException ignored) {
                // Invalid vanilla selector syntax: fall through to empty list.
            }
            return matched;
        }
        final Player exact = Bukkit.getPlayerExact(token);
        if (exact != null) {
            final GamePlayer gp = session.getPlayer(exact.getUniqueId());
            if (gp != null) {
                return List.of(gp);
            }
        }
        for (final GamePlayer gp : session.getPlayers()) {
            if (gp.getName().equalsIgnoreCase(token)) {
                return List.of(gp);
            }
        }
        return List.of();
    }

    /**
     * Default {@code /zb debug} output: displays live session RNG state
     * (next Lucky Chest reward, global &amp; personal Luck, RNG correction toggle,
     * Power-Up patterns for Insta Kill / Max Ammo / Shopping Spree, Bonus Gold round,
     * and pending scheduled drops for the current round).
     */
    public void sendDebugRngInfo(final CommandSender sender) {
        final GameSession session = host.session();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            i18nSend(sender, NamedTextColor.RED,
                    "No RUNNING game to inspect RNG for. Use /zb help for command usage.",
                    "当前没有进行中的对局，无法查看 RNG 信息。可使用 /zb help 查看指令帮助。");
            return;
        }
        final String lang = LocalizedText.lang(sender);
        final boolean zh = TextLang.isChinese(lang);
        final MapDefinition map = host.activeMap();
        final List<String> pool = SkillAccessRules.augmentLuckyPool(
                session.getGameplayOptions(), session.getMapId(),
                map == null ? List.of() : map.luckyChestPool());
        final LuckyReward forced = session.getForcedNextLuckyReward();
        final LuckyReward nextReward = LuckyChestMachine.peekNextReward(session, pool);
        final String nextLabel = formatLuckyReward(nextReward, lang);
        final String nextTag = forced != null
                ? (zh ? " [管理员已指定]" : " [Forced]")
                : (zh ? " [下一抽预览]" : " [Queued]");

        final PowerUpService powerUps = host.m4Runtime().powerUps();
        final PowerUpPattern pattern = powerUps.currentPattern(session);
        final int bonusGoldRound = powerUps.scheduledBonusGoldRound(session);
        final boolean bonusDoubleTriggered = powerUps.isBonusGoldDoubleGoldTriggered(session);
        final boolean bonusDoubleOption = session.getGameplayOptions().bonusGoldDoubleGoldPair();
        final boolean rngCorrection = session.getGameplayOptions().luckyChestRngCorrection();

        sender.sendMessage(Component.text(
                zh ? "=== ZombiesAA RNG 调试信息（第 " + session.getRound() + " 回合）==="
                        : "=== ZombiesAA RNG Debug Info (Round " + session.getRound() + ") ===",
                NamedTextColor.GOLD));
        sender.sendMessage(Component.text(
                (zh ? "抽奖箱下一抽：" : "Next Lucky Chest: ") + nextLabel + nextTag,
                forced != null ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.AQUA));
        final StringBuilder luckLine = new StringBuilder();
        luckLine.append(zh ? "全局 Luck：" : "Global Luck: ")
                .append(formatSigned(session.getGlobalLuckyChestLuck()))
                .append(zh ? " | RNG修正：" : " | RNG Correction: ")
                .append(rngCorrection ? (zh ? "开启" : "ON") : (zh ? "关闭" : "OFF"));
        if (sender instanceof Player p) {
            final GamePlayer gp = session.getPlayer(p.getUniqueId());
            if (gp != null) {
                final int effective = Math.max(-100, Math.min(100,
                        session.getGlobalLuckyChestLuck() + gp.getLuckyChestLuck()));
                luckLine.append(zh ? " | 你的 Luck：" : " | Your Luck: ")
                        .append(formatSigned(gp.getLuckyChestLuck()))
                        .append(zh ? " (总计 " : " (Effective ")
                        .append(formatSigned(effective)).append(")");
            }
        }
        sender.sendMessage(Component.text(luckLine.toString(), NamedTextColor.YELLOW));

        if (pattern != null) {
            final String instaText = pattern.instaKillPattern() == 1
                    ? (zh ? "Insta 2 (R2,5,8,11,14,17,20,23)" : "Insta 2 (R2,5,8,11,14,17,20,23)")
                    : (zh ? "Insta 3 (R3,6,9,12,15,18,21,24)" : "Insta 3 (R3,6,9,12,15,18,21,24)");
            final String maxText = pattern.maxAmmoPattern() == 1
                    ? (zh ? "Max 2 (R2,5,8,12,16, X1/X6)" : "Max 2 (R2,5,8,12,16, X1/X6)")
                    : (zh ? "Max 3 (R3,6,9,13,17, X2/X7)" : "Max 3 (R3,6,9,13,17, X2/X7)");
            final String shopText = switch (pattern.shoppingPattern()) {
                case 1 -> "X5 (R5,15,45,55...)";
                case 2 -> "X6 (R6,16,26,36...)";
                case 3 -> "X7 (R7,17,27,37...)";
                default -> zh ? "无" : "None";
            };
            sender.sendMessage(Component.text(
                    (zh ? "道具 Pattern：" : "Power-Up Pattern: ")
                            + instaText + " | " + maxText,
                    NamedTextColor.GREEN));
            sender.sendMessage(Component.text(
                    (zh ? "购物狂潮掉落：" : "Shopping Spree: ") + shopText,
                    NamedTextColor.DARK_PURPLE));
        }
        if (bonusGoldRound > 0) {
            final String bgStatus = session.hasUsedBonusGold()
                    ? (zh ? "本局已使用" : "Already used")
                    : ("R" + bonusGoldRound
                            + (bonusDoubleOption
                                    ? (bonusDoubleTriggered
                                            ? (zh ? " (+必定双倍金币)" : " (+Guaranteed Double Gold)")
                                            : (zh ? " (未触发伴随双倍金币)" : " (No paired Double Gold)"))
                                    : ""));
            sender.sendMessage(Component.text(
                    (zh ? "额外金钱回合：" : "Bonus Gold Round: ") + bgStatus,
                    NamedTextColor.GOLD));
        }
        final List<PowerUpType> pending = powerUps.pendingRoundScheduledDrops();
        final StringBuilder pendingText = new StringBuilder();
        for (int i = 0; i < pending.size(); i++) {
            if (i > 0) {
                pendingText.append(", ");
            }
            pendingText.append(TextNames.powerUp(pending.get(i), lang));
        }
        sender.sendMessage(Component.text(
                (zh ? "本回合待掉落计划道具：" : "Pending Round Drops: ")
                        + (pending.isEmpty() ? (zh ? "无" : "None") : pendingText),
                NamedTextColor.GRAY));
    }

    private static String formatSigned(final int value) {
        return value > 0 ? "+" + value : Integer.toString(value);
    }

    private static String formatLuckyReward(final LuckyReward reward, final String lang) {
        if (reward == null) {
            return TextLang.pick(lang, "None", "无");
        }
        if (reward.kind() == LuckyReward.Kind.WEAPON) {
            final WeaponType wt = WeaponType.byId(reward.id());
            return (wt == null ? reward.id() : TextNames.weapon(wt, lang)) + " (" + reward.token() + ")";
        }
        final SkillType st = SkillType.byId(reward.id());
        return (st == null ? reward.id() : TextNames.skill(st, lang)) + " (" + reward.token() + ")";
    }

    /**
     * Admin-only M3 verification helper: gives a specific weapon form into a
     * weapon slot. {@code slotArg} is the 1-based original hotbar slot
     * (1 = melee, 2-4 = guns); when omitted the melee form goes to slot 1 and
     * a firearm goes to the first empty gun slot (or the currently held gun /
     * slot 2 when all three are full).
     */
    public void debugGiveWeapon(final CommandSender sender, final String playerName,
                                final String weaponId, final String slotArg) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final WeaponType type = WeaponType.byId(weaponId == null ? null
                : weaponId.trim().toLowerCase(Locale.ROOT));
        if (type == null) {
            i18nSendf(sender, NamedTextColor.RED,
                    "Unknown weapon id: {0}. Use a lowercase id from WeaponType.",
                    "未知武器 id：{0}。请使用 WeaponType 中的小写 id。", weaponId);
            return;
        }
        // R2-04: the active map's rules decide which hotbar slots are gun
        // slots (AA 2-4 unchanged; Standard30 2-3 until Extra Weapon, then
        // 2-4 — P7 R7-02).
        final io.github.zombiesaa.core.map.MapRules mapRules = host.mapRules();
        final GamePlayer gp = host.session().getPlayer(target.getUniqueId());
        final boolean hasExtraWeapon = gp != null && gp.hasPerk(
                io.github.zombiesaa.core.content.PerkType.EXTRA_WEAPON);
        int slot = -1;
        if (slotArg != null && !slotArg.isBlank()) {
            try {
                slot = Integer.parseInt(slotArg.trim()) - 1;
            } catch (final NumberFormatException ex) {
                i18nSend(sender, NamedTextColor.RED,
                        "Slot must be an integer (1 = melee, 2-4 = guns).",
                        "栏位必须是整数（1 = 近战，2–4 = 枪械）。");
                return;
            }
            if (!HotbarLayout.isWeaponSlot(slot, mapRules, hasExtraWeapon)
                    || (type.isMelee() != (slot == HotbarLayout.MELEE_SLOT))) {
                i18nSend(sender, NamedTextColor.RED,
                        "Slot mismatch: melee forms use slot 1; firearms use slots 2-4.",
                        "栏位不匹配：近战形态使用栏位 1；枪械使用栏位 2–4。");
                return;
            }
        }
        if (slot < 0) {
            if (type.isMelee()) {
                slot = HotbarLayout.MELEE_SLOT;
            } else {
                final int gunSlotCount = HotbarLayout.gunSlotCount(mapRules, hasExtraWeapon);
                final java.util.List<WeaponType> gunSlots =
                        new java.util.ArrayList<>(gunSlotCount);
                for (int candidate = HotbarLayout.FIRST_GUN_SLOT;
                     candidate < HotbarLayout.FIRST_GUN_SLOT + gunSlotCount; candidate++) {
                    final WeaponType existing = host.weaponItems().weaponOf(target.getInventory().getItem(candidate));
                    gunSlots.add(existing != null && existing.isFirearm() ? existing : null);
                }
                slot = WeaponSlotRules.chooseGunSlot(
                        gunSlots, target.getInventory().getHeldItemSlot(), mapRules, hasExtraWeapon);
                if (slot < 0) {
                    slot = HotbarLayout.FIRST_GUN_SLOT;
                }
            }
        }
        target.getInventory().setItem(slot, host.weaponItems().create(type, LocalizedText.lang(target)));
        gp.getWeapon(type);
        gp.rememberWeaponForm(type);
        i18nFeedbackf(target, NamedTextColor.GREEN,
                "Equipped {0} in slot {1}.", "已装备 {0} 到栏位 {1}。",
                TextNames.weapon(type, LocalizedText.lang(target)), slot + 1);
        i18nSendf(sender, NamedTextColor.GREEN,
                "Gave {0} ({1}) to {2} in hotbar slot {3}.",
                "已将 {0}（{1}）给予 {2}，位于快捷栏第 {3} 格。",
                type.getId(), TextNames.weapon(type, LocalizedText.lang(sender)),
                target.getName(), slot + 1);
        host.refreshHud();
    }

    /**
     * Admin-only M3 helper: runs the real Ultimate upgrade for the item in the
     * player's main hand ({@link GameSession#tryUpgradeWeapon(UUID, WeaponType)}),
     * charging 1500 G and replacing the held item with its next form.
     */
    public void debugUpgradeWeapon(final CommandSender sender, final String playerName) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final WeaponType held = host.weaponItems().weaponOf(target.getInventory().getItemInMainHand());
        if (held == null) {
            i18nSend(sender, NamedTextColor.RED,
                    "Hold a weapon in the main hand before upgrading.",
                    "升级前请先手持一把武器。");
            return;
        }
        final GameSession.UpgradeResult result = host.session().tryUpgradeWeapon(target.getUniqueId(), held);
        switch (result.outcome()) {
            case UPGRADED -> {
                target.getInventory().setItem(target.getInventory().getHeldItemSlot(),
                        host.weaponItems().create(result.upgraded(), LocalizedText.lang(target)));
                target.playSound(target.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.3f);
                i18nFeedbackf(target, NamedTextColor.GREEN,
                        "Upgraded to {0}  (-{1} G, {2} G left)",
                        "已升级为 {0}  （-{1} 金币，剩余 {2} 金币）",
                        TextNames.weapon(result.upgraded(), LocalizedText.lang(target)),
                        result.cost(), result.remainingGold());
                i18nSendf(sender, NamedTextColor.GREEN,
                        "Upgraded {0}: {1} -> {2} for {3} G.",
                        "已升级 {0}：{1} -> {2}，花费 {3} 金币。",
                        target.getName(), held.getId(), result.upgraded().getId(), result.cost());
                host.refreshHud();
            }
            case MAX_TIER -> i18nSendf(sender, NamedTextColor.YELLOW,
                    "{0} is already at its maximum tier.", "{0}已达到最高阶。",
                    TextNames.weapon(held, LocalizedText.lang(sender)));
            case NOT_UPGRADABLE -> i18nSendf(sender, NamedTextColor.YELLOW,
                    "{0} has no upgrade chain.", "{0}没有可升级路线。",
                    TextNames.weapon(held, LocalizedText.lang(sender)));
            case INSUFFICIENT_GOLD -> {
                i18nSendf(sender, NamedTextColor.RED,
                        "Not enough gold: need {0} G, player has {1} G.",
                        "金币不足：需要 {0} 金币，玩家拥有 {1} 金币。",
                        result.cost(), result.remainingGold());
                i18nFeedbackf(target, NamedTextColor.RED,
                        "Not enough gold to upgrade ({0} G).", "金币不足，无法升级（{0} 金币）。",
                        result.cost());
            }
            default -> i18nSendf(sender, NamedTextColor.RED,
                    "Cannot upgrade right now ({0}).", "当前无法升级（{0}）。", result.outcome());
        }
    }

    /** Admin-only M3 helper: grant/equip a skill into hotbar slot 5 (index 4) and clear its cooldown. */
    public void debugGiveSkill(final CommandSender sender, final String playerName, final String skillId) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final SkillType skill = SkillType.byId(skillId == null ? null : skillId.trim().toLowerCase(Locale.ROOT));
        if (skill == null) {
            i18nSendf(sender, NamedTextColor.RED,
                    "Unknown skill id: {0} (heal | lightning_rod).",
                    "未知技能 id：{0}（heal | lightning_rod）。", skillId);
            return;
        }
        final GamePlayer gp = host.session().getPlayer(target.getUniqueId());
        gp.setSkill(skill);
        target.getInventory().setItem(HotbarLayout.SKILL_SLOT,
                host.skillItems().create(skill, LocalizedText.lang(target)));
        i18nFeedbackf(target, NamedTextColor.AQUA,
                "Skill equipped: {0} (right-click to use).",
                "已装备技能：{0}（右键使用）。", TextNames.skill(skill, LocalizedText.lang(target)));
        i18nSendf(sender, NamedTextColor.GREEN,
                "Gave skill {0} to {1} (hotbar slot 5).",
                "已将技能 {0} 给予 {1}（快捷栏第 5 格）。", skill.getId(), target.getName());
        host.refreshHud();
    }

    /**
     * Admin-only M3 helper: buys the next tier of a perk through the real AA
     * purchase path ({@link GameSession#tryBuyPerk(UUID, PerkType)}), deducting
     * its AA price and applying runtime effects. Machine/power gating is not
     * required for this debug helper.
     */
    public void debugBuyPerk(final CommandSender sender, final String playerName, final String perkId) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final PerkType perk = PerkType.byId(perkId == null ? null : perkId.trim().toLowerCase(Locale.ROOT));
        if (perk == null) {
            i18nSendf(sender, NamedTextColor.RED,
                    "Unknown perk id: {0} (speed | frozen_bullets | quick_fire | quick_revive | extra_health | ultimate).",
                    "未知增益 id：{0}（speed | frozen_bullets | quick_fire | quick_revive | extra_health | ultimate）。",
                    perkId);
            return;
        }
        final GameSession.PerkPurchaseResult result = host.session().tryBuyPerk(target.getUniqueId(), perk);
        switch (result.outcome()) {
            case PURCHASED -> {
                final GamePlayer gp = host.session().getPlayer(target.getUniqueId());
                host.syncPerkEffects(target, gp);
                target.playSound(target.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.45f);
                final String targetLang = LocalizedText.lang(target);
                final String senderLang = LocalizedText.lang(sender);
                final String targetLabel = perkLabel(perk, result.tier(), targetLang);
                final String senderLabel = perkLabel(perk, result.tier(), senderLang);
                i18nFeedbackf(target, NamedTextColor.GREEN,
                        "Perk bought: {0}  (-{1} G, {2} G left)",
                        "已购买增益：{0}  （-{1} 金币，剩余 {2} 金币）",
                        targetLabel, result.cost(), result.remainingGold());
                i18nSendf(sender, NamedTextColor.GREEN,
                        "Bought {0} for {1} ({2} G; {3} G left).",
                        "已为 {1} 购买 {0}（{2} 金币；剩余 {3} 金币）。",
                        senderLabel, target.getName(), result.cost(), result.remainingGold());
                host.refreshHud();
            }
            case INSUFFICIENT_GOLD -> {
                i18nSendf(sender, NamedTextColor.RED,
                        "Not enough gold: need {0} G, player has {1} G.",
                        "金币不足：需要 {0} 金币，玩家拥有 {1} 金币。",
                        result.cost(), result.remainingGold());
                i18nFeedbackf(target, NamedTextColor.RED,
                        "Not enough gold for {0} ({1} G).",
                        "金币不足，无法购买{0}（{1} 金币）。",
                        TextNames.perk(perk, LocalizedText.lang(target)), result.cost());
            }
            case ALREADY_OWNED -> i18nSendf(sender, NamedTextColor.YELLOW,
                    "{0} already owns {1}.", "{0} 已拥有 {1}。",
                    target.getName(), TextNames.perk(perk, LocalizedText.lang(sender)));
            case MAX_TIER -> i18nSendf(sender, NamedTextColor.YELLOW,
                    "{0} is already at maximum tier.", "{0}已达到最高阶。",
                    TextNames.perk(perk, LocalizedText.lang(sender)));
            case LOCKED -> i18nSendf(sender, NamedTextColor.RED,
                    "ULTIMATE PERK is locked: complete the 4/4 diamond armour set first.",
                    "终极增益尚未解锁：请先集齐 4/4 钻石套。");
            case DISABLED -> i18nSendf(sender, NamedTextColor.RED,
                    "The Ultimate Perk is disabled in the current game settings.",
                    "当前游戏设置未启用终极增益。");
            case SLOTS_FULL -> {
                i18nSendf(sender, NamedTextColor.YELLOW,
                        "{0} already owns 3 perks; replace one before buying {1}.",
                        "{0} 已拥有 3 个增益；购买 {1} 前需要先替换一个。",
                        target.getName(), TextNames.perk(perk, LocalizedText.lang(sender)));
                i18nFeedbackf(target, NamedTextColor.YELLOW,
                        "Perk slots full (3/3) — open the Perk Vending Machine to choose a replacement.",
                        "增益已满（3/3）——打开增益自动售货机选择要替换的增益。");
            }
            default -> i18nSendf(sender, NamedTextColor.RED,
                    "Cannot buy perk right now ({0}).", "当前无法购买该增益（{0}）。", result.outcome());
        }
    }

    /** Admin-only M3 helper: free perk grant for isolated effect tests (no gold or power check). */
    public void debugGrantPerk(final CommandSender sender, final String playerName, final String perkId) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final PerkType perk = PerkType.byId(perkId == null ? null : perkId.trim().toLowerCase(Locale.ROOT));
        if (perk == null) {
            i18nSendf(sender, NamedTextColor.RED,
                    "Unknown perk id: {0}.", "未知增益 id：{0}。", perkId);
            return;
        }
        final GamePlayer gp = host.session().getPlayer(target.getUniqueId());
        if (perk == PerkType.ULTIMATE && !host.session().getGameplayOptions().ultimatePerk()) {
            i18nSendf(sender, NamedTextColor.RED,
                    "The Ultimate Perk is disabled in the current game settings.",
                    "当前游戏设置未启用终极增益。");
            return;
        }
        final boolean granted;
        if (perk.isTiered()) {
            granted = gp.getPerkTier(perk) < perk.maxTier() && gp.grantPerk(perk);
        } else {
            granted = gp.grantPerk(perk);
        }
        if (!granted) {
            final String senderLang = LocalizedText.lang(sender);
            if (gp.hasPerk(perk)) {
                i18nSendf(sender, NamedTextColor.YELLOW,
                        "{0} already has {1}" + (perk.isTiered() ? " at max tier." : "."),
                        "{0} 已拥有 {1}" + (perk.isTiered() ? "，且已达到最高阶。" : "。"),
                        target.getName(), TextNames.perk(perk, senderLang));
            } else {
                i18nSendf(sender, NamedTextColor.YELLOW,
                        "{0} already owns 3 perks — remove one with the Quick Menu or the Perk Vending Machine before granting {1}.",
                        "{0} 已拥有 3 个增益——请先用快速获取菜单或增益自动售货机移除/替换一个，再发放 {1}。",
                        target.getName(), TextNames.perk(perk, senderLang));
            }
            return;
        }
        host.syncPerkEffects(target, gp);
        final String targetLabel = perkLabel(perk, gp.getPerkTier(perk), LocalizedText.lang(target));
        final String senderLabel = perkLabel(perk, gp.getPerkTier(perk), LocalizedText.lang(sender));
        i18nFeedbackf(target, NamedTextColor.LIGHT_PURPLE,
                "Perk granted: {0}", "已发放增益：{0}", targetLabel);
        i18nSendf(sender, NamedTextColor.GREEN,
                "Granted {0} to {1} (max_health={2}).",
                "已向 {1} 发放 {0}（最大生命={2}）。",
                senderLabel, target.getName(), formatDamage(gp.getMaxHealth()));
        host.refreshHud();
    }

    /** Admin-only helper: refill every owned firearm state without paying. */
    public void debugRefill(final CommandSender sender, final String playerName) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final GamePlayer gp = host.session().getPlayer(target.getUniqueId());
        for (final WeaponState state : gp.getOwnedWeaponStates()) {
            if (!state.getType().isMelee()) {
                state.refill();
            }
        }
        i18nFeedback(target, NamedTextColor.GREEN,
                "All firearms refilled (admin test).", "所有枪械弹药已补满（管理员测试）。");
        i18nSendf(sender, NamedTextColor.GREEN,
                "Refilled all owned firearms of {0}.", "已补满 {0} 拥有的所有枪械。", target.getName());
        host.refreshHud();
    }

    /** Resolves an online participant for admin debug helpers, or sends a uniform error. */
    Player debugTarget(final CommandSender sender, final String playerName) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            i18nSend(sender, NamedTextColor.RED,
                    "No RUNNING game to use this debug command in.",
                    "当前没有进行中的对局，无法使用此调试命令。");
            return null;
        }
        final Player target = playerName == null ? null : Bukkit.getPlayerExact(playerName);
        if (target == null || host.session().getPlayer(target.getUniqueId()) == null) {
            i18nSendf(sender, NamedTextColor.RED,
                    "Not a player in the active game: {0}",
                    "{0} 不是当前对局中的玩家。", playerName);
            return null;
        }
        return target;
    }

    /**
     * Admin-only verification helper: kills all currently spawned zombies
     * with {@code killer} as the credited player. Death events go through the
     * normal handler, so kill counters, round clear and cleanup are the real
     * runtime paths (not a direct state mutation). It does not mint gold:
     * AA hit gold is paid by real weapon hits, and this helper deals its
     * damage directly without going through a gun or knife.
     */
    public void debugKillZombies(final CommandSender sender, final String playerName) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            i18nSend(sender, NamedTextColor.RED,
                    "No RUNNING game to kill zombies in.",
                    "当前没有进行中的对局，无法清除僵尸。");
            return;
        }
        final Player killer = Bukkit.getPlayerExact(playerName);
        if (killer == null || host.session().getPlayer(killer.getUniqueId()) == null) {
            i18nSendf(sender, NamedTextColor.RED,
                    "Not a player in the active game: {0}",
                    "{0} 不是当前对局中的玩家。", playerName);
            return;
        }
        final List<TrackedZombie> snapshot = new ArrayList<>(host.zombies().values());
        if (snapshot.isEmpty()) {
            i18nSend(sender, NamedTextColor.YELLOW,
                    "No live zombies to kill.", "没有存活的僵尸可清除。");
            return;
        }
        int killed = 0;
        for (final TrackedZombie tracked : snapshot) {
            final LivingEntity entity = tracked.entity();
            if (entity.isValid() && !entity.isDead()) {
                host.damageZombieFromSession(entity, killer, Math.max(1000.0, entity.getHealth() + 100.0));
                killed++;
            }
        }
        i18nSendf(sender, NamedTextColor.GREEN,
                "Admin test kill triggered for {0} zombie(s), credited to {1}.",
                "已触发管理员测试清除 {0} 只僵尸，击杀记入 {1}。", killed, killer.getName());
    }

    /**
     * Admin-only M5 verification helper: jump the running game to round
     * {@code roundNumber}. Uses the normal wave-scheduler path, so the target
     * round's waves, totals and HUD behave exactly like a real round.
     */
    public void debugSetRound(final CommandSender sender, final int roundNumber) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            i18nSend(sender, NamedTextColor.RED,
                    "No RUNNING game to change the round in.",
                    "当前没有进行中的对局，无法更改回合。");
            return;
        }
        final boolean ripExt = host.session().isRipExtendedActive();
        final int maxRound = host.activeMap() == null ? 0 : host.activeMap().maxRound(host.session().getDifficulty(), ripExt);
        final int maxDisplay = DifficultyRoundRules.maxDisplayRound(
                host.session().getMapId(), host.session().getDifficulty(), maxRound);
        final int sourceRound = host.activeMap() == null ? -1
                : DifficultyRoundRules.sourceRoundForDisplay(host.session().getMapId(),
                        host.session().getDifficulty(), roundNumber, maxRound);
        final RoundDefinition target = sourceRound < 1 ? null
                : host.activeMap().round(sourceRound, host.session().getDifficulty(), ripExt).orElse(null);
        if (target == null) {
            i18nSendf(sender, NamedTextColor.RED,
                    "No such round: {0} (configured 1..{1}).",
                    "不存在该回合：{0}（已配置 1..{1}）。",
                    roundNumber, maxDisplay);
            return;
        }
        final int previous = host.session().getDisplayRound();
        if (!host.jumpToRound(sourceRound)) {
            i18nSendf(sender, NamedTextColor.RED,
                    "Could not jump to round {0}.", "无法跳转至第 {0} 回合。", roundNumber);
            return;
        }
        final Title.Times times = Title.Times.times(Duration.ofMillis(150),
                Duration.ofMillis(900), Duration.ofMillis(250));
        for (final Player online : host.onlineParticipants()) {
            final String lang = LocalizedText.lang(online);
            online.showTitle(Title.title(
                    Component.text(TextLang.isChinese(lang)
                            ? "第" + roundNumber + "回合" : "ROUND " + roundNumber, NamedTextColor.RED),
                    Component.text(TextLang.fmt(lang,
                            "Debug jump ({0} zombies, {1} waves)",
                            "调试跳转（{0} 只僵尸，{1} 波）",
                            target.totalZombies(), target.waveCount()), NamedTextColor.GRAY),
                    times));
        }
        i18nSendf(sender, NamedTextColor.GREEN,
                "Jumped from round {0} to round {1} ({2} zombies, {3} waves, first wave at {4}s).",
                "已从第 {0} 回合跳转至第 {1} 回合（{2} 只僵尸，{3} 波，第一波在 {4} 秒）。",
                previous, roundNumber, target.totalZombies(), target.waveCount(),
                target.waves().get(0).atSeconds());
    }

    /** Admin-only M2 verification helper: downs a participant through the normal down path. */
    public void debugDown(final CommandSender sender, final String playerName) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            i18nSend(sender, NamedTextColor.RED,
                    "No RUNNING game to down a player in.",
                    "当前没有进行中的对局，无法击倒玩家。");
            return;
        }
        final Player target = Bukkit.getPlayerExact(playerName);
        final GamePlayer gp = target == null ? null : host.session().getPlayer(target.getUniqueId());
        if (target == null || gp == null) {
            i18nSendf(sender, NamedTextColor.RED,
                    "Not a player in the active game: {0}",
                    "{0} 不是当前对局中的玩家。", playerName);
            return;
        }
        if (gp.isDowned()) {
            i18nSendf(sender, NamedTextColor.YELLOW,
                    "{0} is already down.", "{0} 已经倒地了。", target.getName());
            return;
        }
        host.downPlayer(target);
        i18nSendf(sender, NamedTextColor.GREEN,
                "Downed {0} via the runtime down path.",
                "已通过运行时倒地流程击倒 {0}。", target.getName());
    }

    /**
     * Admin-only debug helper: force-revive a downed/dead participant (or the
     * sender when no name is supplied) so a tester can self-revive.
     */
    public void debugRevive(final CommandSender sender, final String playerName) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            i18nSend(sender, NamedTextColor.RED,
                    "No RUNNING game to revive a player in.",
                    "当前没有进行中的对局，无法复活玩家。");
            return;
        }
        final String name = playerName == null || playerName.isBlank()
                ? (sender instanceof Player player ? player.getName() : null)
                : playerName;
        final Player target = name == null ? null : Bukkit.getPlayerExact(name);
        final GamePlayer gp = target == null ? null : host.session().getPlayer(target.getUniqueId());
        if (target == null || gp == null) {
            i18nSendf(sender, NamedTextColor.RED,
                    "Not a player in the active game: {0}",
                    "{0} 不是当前对局中的玩家。", String.valueOf(name));
            return;
        }
        if (!host.m4Runtime().debugRevive(target, gp)) {
            i18nSendf(sender, NamedTextColor.YELLOW,
                    "{0} is not downed or dead.", "{0} 当前没有倒地或死亡。", target.getName());
            return;
        }
        i18nSendf(sender, NamedTextColor.GREEN,
                "Revived {0} via the debug path.", "已通过调试路径复活 {0}。", target.getName());
    }

    /** Admin-only M2 verification helper: break one intact board of a window. */
    public void debugBreakWindow(final CommandSender sender, final String windowId) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            i18nSend(sender, NamedTextColor.RED,
                    "No RUNNING game to damage a window in.",
                    "当前没有进行中的对局，无法破坏窗户。");
            return;
        }
        WindowRuntime chosen = null;
        if (windowId == null || windowId.isBlank()) {
            for (final WindowRuntime runtime : host.windowRuntimes().values()) {
                if (runtime.remainingIntact() > 0) {
                    chosen = runtime;
                    break;
                }
            }
        } else {
            chosen = host.windowRuntimes().get(windowId);
        }
        if (chosen == null) {
            i18nSendf(sender, NamedTextColor.RED,
                    "Unknown window: {0}", "未知窗户：{0}", windowId);
            return;
        }
        int index = -1;
        for (int i = 0; i < chosen.positions.size(); i++) {
            if (!chosen.broken[i]) {
                index = i;
                break;
            }
        }
        if (index < 0 || !host.breakWindowBoardAt(chosen, index)) {
            i18nSendf(sender, NamedTextColor.YELLOW,
                    "Window {0} has no intact boards left.",
                    "窗户 {0} 没有完好的窗板了。", chosen.definition.id());
            return;
        }
        i18nSendf(sender, NamedTextColor.GREEN,
                "Broke one board on window {0} (broken={1}).",
                "已破坏窗户 {0} 的一块窗板（已破坏数={1}）。",
                chosen.definition.id(), host.session().getBrokenBoards(chosen.definition.id()));
        host.refreshHud();
    }

    /**
     * Admin acceptance helper for the 2026-12-22 cube ground-walk rewrite:
     * spawns one untracked Slime / MagmaCube at the arena centre, installs the
     * zombie-style MoveControl and logs its position while it walks 5 blocks
     * on the flat floor. {@code step} starts on the lower terrace
     * (9.5,71,12.5) and walks up the one-block ledge to (7.5,72,12.5); the
     * per-tick log shows the zombie-style arc (no one-tick Y snap). Everything
     * is removed after 5 s.
     */
    public void debugCubeProbe(final CommandSender sender, final String kindArg) {
        final World world = Bukkit.getWorld("ZombiesAA");
        if (world == null) {
            sender.sendMessage(Component.text("ZombiesAA world is not loaded.", NamedTextColor.RED));
            return;
        }
        final String arg = kindArg == null ? "blob" : kindArg.toLowerCase(Locale.ROOT);
        final boolean mega = arg.contains("mega");
        final boolean big = arg.contains("big");
        // "husk" spawns an ordinary zombie body at the same spot for a
        // side-by-side comparison of the step-up motion. Keywords combine:
        // "step" = one-block ledge route, "magma" = MagmaCube, "stepmagma" =
        // MagmaCube on the ledge route.
        final boolean husk = arg.contains("husk");
        final boolean step = arg.contains("step") || husk;
        final ZombieKind kind = mega ? ZombieKind.MEGA_MAGMA
                : arg.contains("magma") ? ZombieKind.MAGMA_BLOB : ZombieKind.BLOB;
        final ZombieAppearance skin = ZombieAppearance.of(kind);
        if (skin == null) {
            sender.sendMessage(Component.text("No skin for " + kind.id(), NamedTextColor.RED));
            return;
        }
        final Location spawn = step ? new Location(world, 9.5, 71.0, 12.5)
                : new Location(world, 0.5, 72.0, 12.5);
        final Location target = step ? new Location(world, 7.5, 72.0, 12.5)
                : new Location(world, 5.5, 72.0, 12.5);
        // Probe entities must not randomize into vanilla variants either
        // (random cube size, chicken jockey, gear, leader bonuses, ...).
        final Entity created = VanillaMobVariants.spawnUnrandomized(world, spawn,
                husk ? EntityType.HUSK : skin.entityType());
        if (!(created instanceof LivingEntity living)) {
            if (created != null) {
                created.remove();
            }
            sender.sendMessage(Component.text("Cube probe spawn failed.", NamedTextColor.RED));
            return;
        }
        final String label = husk ? "husk" : kind.id();
        if (husk) {
            sender.sendMessage(Component.text("[cubeprobe] husk spawn="
                    + formatLoc(living.getLocation()), NamedTextColor.GRAY));
        } else {
            if (CubeMobCompat.isCube(living)) {
                CubeMobCompat.setApiSize(living, CubeSplitRules.apiSize(mega ? 23 : big ? 8 : 1));
            }
            final CubeGroundMovement.Result installed = CubeGroundMovement.install(living);
            sender.sendMessage(Component.text("[cubeprobe] " + label + " spawn="
                    + formatLoc(living.getLocation()) + " install=" + installed.success()
                    + " " + installed.detail(), NamedTextColor.GRAY));
        }
        final int[] ticks = {0};
        final BukkitTask[] task = {null};
        task[0] = Bukkit.getScheduler().runTaskTimer(host.plugin(), () -> {
            ticks[0] += 1;
            if (ticks[0] == 20 && living instanceof Mob mob) {
                final boolean path = mob.getPathfinder().moveTo(
                        target, 1.0);
                final var current = mob.getPathfinder().getCurrentPath();
                host.plugin().getLogger().info("[cubeprobe] " + label
                        + " path=" + path + " start=" + formatLoc(living.getLocation())
                        + " points=" + (current == null ? "null" : current.getPoints()));
            }
            if (ticks[0] >= 20) {
                host.plugin().getLogger().info("[cubeprobe] " + label + " t=" + ticks[0]
                        + " loc=" + formatLoc(living.getLocation())
                        + " onGround=" + living.isOnGround()
                        + " vy=" + String.format(Locale.ROOT, "%.3f", living.getVelocity().getY()));
            }
            if (ticks[0] >= 100) {
                task[0].cancel();
                if (living.isValid()) {
                    living.remove();
                }
            }
        }, 1L, 1L);
    }

    /** Pure health-number formatting (was inherited from RuntimeSupport). */
    /**
     * P7 R7-02 live Paper-server diagnostic ({@code /zombies debug deprobe [profileId|all]}):
     * loads the bundled {@code maps/deadend.yml}, resolves all 14 DE profiles
     * through the real {@code zombie-skins}/{@code zombie-stats} rule pipeline,
     * spawns each real entity in Paper's pre-add callback, checks body age,
     * chest/legs/boots/helmet/main-hand equipment and profile tag on the LIVE
     * server entity, then removes it and verifies zero leftover entities.
     * Also verifies sourced difficulty-scoped boss HP (240/330/520 -> 550 -> 750)
     * and Blaze HP (40/48/55) from the live loaded YAML.
     *
     * <p>No game session is started or modified, and AA slots are not touched
     * (only temporary probes high in the air that are removed in the same tick).</p>
     */
    public void runDeProfileProbe(final CommandSender sender, final String profileArg) {
        final String wanted = profileArg == null || profileArg.isBlank()
                ? "all" : profileArg.trim().toLowerCase(java.util.Locale.ROOT);
        final List<String> targets = new ArrayList<>();
        for (final String id : io.github.zombiesaa.zombie.DeadEndMobRules.profileIds()) {
            if (wanted.equals("all") || wanted.equals(id)) {
                targets.add(id);
            }
        }
        if (targets.isEmpty()) {
            sender.sendMessage(Component.text("DE_PROFILE_PROBE_FAIL unknown profile: " + profileArg, NamedTextColor.RED));
            return;
        }
        final MapDefinition de;
        final List<String> warnings = new ArrayList<>();
        try (InputStream in = host.plugin().getResource("maps/deadend.yml")) {
            if (in == null) {
                sender.sendMessage(Component.text("DE_PROFILE_PROBE_FAIL bundled maps/deadend.yml missing", NamedTextColor.RED));
                return;
            }
            de = MapLoader.load(in, warnings::add);
        } catch (final Exception ex) {
            sender.sendMessage(Component.text("DE_PROFILE_PROBE_FAIL deadend.yml load error: " + ex, NamedTextColor.RED));
            return;
        }
        final io.github.zombiesaa.core.map.MapRules rules = MapRuleResolver.forMap(de);
        World world = Bukkit.getWorld("ZombiesDeadEnd");
        if (world == null) {
            world = Bukkit.getWorld("ZombiesAA");
        }
        if (world == null) {
            sender.sendMessage(Component.text("DE_PROFILE_PROBE_FAIL no test world loaded", NamedTextColor.RED));
            return;
        }
        final Location spot = new Location(world, 17.5, 200.0, 23.5);
        world.getChunkAt(spot);
        final Set<java.util.UUID> beforeIds = new HashSet<>();
        for (final Entity e : world.getEntities()) {
            beforeIds.add(e.getUniqueId());
        }

        int pass = 0;
        int fail = 0;
        final List<String> problems = new ArrayList<>();
        for (final String profile : targets) {
            final ZombieKind slot = io.github.zombiesaa.zombie.DeadEndMobRules.slotForProfile(profile);
            final ZombieAppearance appearance = io.github.zombiesaa.runtime.zombie.ZombieOverridePolicy
                    .appearance(rules, slot);
            final boolean skinOk = appearance != null && profile.equals(appearance.id())
                    && ZombieAppearance.byId(profile) != null;
            boolean ok = skinOk;
            String why = skinOk ? "" : "skin-resolve ";
            for (final GameDifficulty diff : new GameDifficulty[]{GameDifficulty.EZ, GameDifficulty.NORMAL, GameDifficulty.RIP}) {
                final double hp = io.github.zombiesaa.runtime.zombie.ZombieOverridePolicy.maxHealth(
                        rules, diff, slot, 1, slot.maxHealth());
                final double expectedBoss = io.github.zombiesaa.zombie.DeadEndMobRules.bossHealth(profile, diff);
                final double expected = expectedBoss > 0.0
                        ? expectedBoss
                        : (profile.equals(io.github.zombiesaa.zombie.DeadEndMobRules.P_BLAZE)
                                ? io.github.zombiesaa.zombie.DeadEndMobRules.blazeHealth(diff) : -1.0);
                if (expected > 0.0 && Math.abs(hp - expected) > 1.0e-6) {
                    ok = false;
                    why += "hp[" + diff.getId() + "]=" + hp + "(want " + expected + ") ";
                }
            }

            LivingEntity living = null;
            try {
                final ZombieAppearance finalAppearance = appearance;
                final Entity created = VanillaMobVariants.spawnUnrandomized(world, spot,
                        appearance.entityType(), l -> {
                            finalAppearance.applySpawnState(l);
                            l.setAI(false);
                            l.setGravity(false);
                            l.addScoreboardTag(io.github.zombiesaa.zombie.ZombieTags.profileTag(profile));
                        });
                if (!(created instanceof LivingEntity le)) {
                    ok = false;
                    why += "spawn-null ";
                } else {
                    living = le;
                    final String tagWant = io.github.zombiesaa.zombie.ZombieTags.profileTag(profile);
                    if (!living.getScoreboardTags().contains(tagWant)) {
                        ok = false;
                        why += "missing-profile-tag ";
                    }
                    if (living instanceof Zombie z && z.isBaby() != appearance.baby()) {
                        ok = false;
                        why += "age-mismatch(baby=" + z.isBaby() + " want=" + appearance.baby() + ") ";
                    }
                    final EntityEquipment eq = living.getEquipment();
                    final Material[] wantBody = {
                            appearance.chestplate(), appearance.leggings(), appearance.boots()};
                    final ItemStack[] gotBody = eq == null ? null
                            : new ItemStack[]{eq.getChestplate(), eq.getLeggings(), eq.getBoots()};
                    for (int i = 0; i < 3; i++) {
                        final Material wantMat = wantBody[i];
                        final Material gotMat = gotBody == null || gotBody[i] == null ? null : gotBody[i].getType();
                        if (wantMat == null) {
                            if (gotMat != null && !gotMat.isAir()) {
                                ok = false;
                                why += "unexpected-armor[" + i + "]=" + gotMat + " ";
                            }
                        } else if (gotMat != wantMat) {
                            ok = false;
                            why += "missing-armor[" + i + "]=" + gotMat + "(want " + wantMat + ") ";
                        }
                    }
                    final Material helmetMat = appearance.helmetMaterial();
                    final ItemStack helm = eq == null ? null : eq.getHelmet();
                    if (helmetMat != null) {
                        if (helm == null || helm.getType() != helmetMat) {
                            ok = false;
                            why += "helmet=" + (helm == null ? "null" : helm.getType()) + "(want " + helmetMat + ") ";
                        }
                    } else if (appearance.head() != null) {
                        if (helm == null || helm.getType().isAir()) {
                            ok = false;
                            why += "missing-head-item ";
                        }
                    }
                    final String handName = io.github.zombiesaa.runtime.zombie.ZombieOverridePolicy
                            .profileMainHand(profile, 1);
                    final Material wantHand = handName != null ? Material.valueOf(handName) : appearance.mainHand();
                    final ItemStack gotHand = eq == null ? null : eq.getItemInMainHand();
                    final Material gotHandMat = gotHand == null ? null : gotHand.getType();
                    if (wantHand != null && gotHandMat != wantHand) {
                        ok = false;
                        why += "hand=" + gotHandMat + "(want " + wantHand + ") ";
                    }
                }
            } catch (final RuntimeException ex) {
                ok = false;
                why += "exception=" + ex.getClass().getSimpleName() + ":" + ex.getMessage() + " ";
            } finally {
                if (living != null && living.isValid()) {
                    living.remove();
                }
            }
            if (ok) {
                pass++;
            } else {
                fail++;
                problems.add(profile + ": " + why);
            }
        }
        long leaked = 0;
        for (final Entity e : world.getEntities()) {
            if (!beforeIds.contains(e.getUniqueId()) && e.isValid()) {
                leaked++;
            }
        }
        final String summary = "DE_PROFILE_PROBE_PASS=" + pass + " FAIL=" + fail + " LEAKED=" + leaked
                + " WARNINGS=" + warnings.size() + " WORLD=" + world.getName();
        final boolean allOk = fail == 0 && leaked == 0 && warnings.isEmpty();
        sender.sendMessage(Component.text(summary, allOk ? NamedTextColor.GREEN : NamedTextColor.RED));
        host.plugin().getLogger().info(summary + (allOk ? " OK" : " FAILED"));
        for (final String p : problems) {
            sender.sendMessage(Component.text("  PROBE_PROBLEM " + p, NamedTextColor.RED));
            host.plugin().getLogger().warning("DE_PROFILE_PROBE_PROBLEM " + p);
        }
    }

    static String formatDamage(final double damage) {
        if (Math.abs(damage - Math.rint(damage)) < 0.0001) {
            return Long.toString(Math.round(damage));
        }
        return String.format(Locale.ROOT, "%.1f", damage);
    }

    static String formatLoc(final Location location) {
        return String.format(Locale.ROOT, "%.2f/%.2f/%.2f",
                location.getX(), location.getY(), location.getZ());
    }

    // ------------------------------------------------- task-49 i18n helpers

    /** Label used by debug feedback: {@code <Perk> Tier N} in EN, {@code <增益> 第 N 阶} in ZH. */
    static String perkLabel(final PerkType perk, final int tier, final String lang) {
        final String name = TextNames.perk(perk, lang);
        if (!perk.isTiered()) {
            return name;
        }
        return TextLang.isChinese(lang)
                ? name + " 第 " + tier + " 阶"
                : name + " Tier " + tier;
    }

    private static void i18nSend(final CommandSender sender, final NamedTextColor color,
                                 final String en, final String zh) {
        sender.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(sender), en, zh), color));
    }

    private static void i18nSendf(final CommandSender sender, final NamedTextColor color,
                                  final String en, final String zh, final Object... args) {
        sender.sendMessage(Component.text(TextLang.fmt(LocalizedText.lang(sender), en, zh, args), color));
    }

    private void i18nFeedback(final Player target, final NamedTextColor color,
                              final String en, final String zh) {
        host.feedback(target, TextLang.pick(LocalizedText.lang(target), en, zh), color);
    }

    private void i18nFeedbackf(final Player target, final NamedTextColor color,
                               final String en, final String zh, final Object... args) {
        host.feedback(target, TextLang.fmt(LocalizedText.lang(target), en, zh, args), color);
    }

    // ------------------------------------------------------------- M4 hooks

    /** Admin-only hook: /zombies debug powerup <player> <id>. */
    public void debugPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        host.m4Runtime().debugPowerUp(sender, playerName, powerUpId);
    }

    /** Admin-only hook: /zombies debug machine <player> <componentId> [teamService]. */
    public void debugMachine(final CommandSender sender, final String playerName,
                             final String componentId, final String option) {
        host.m4Runtime().debugMachine(sender, playerName, componentId, option);
    }

    /** Admin-only hook: /zombies debug drop <player> <powerUpId>. */
    public void debugDropPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        host.m4Runtime().debugDrop(sender, playerName, powerUpId);
    }
}
