package io.github.zombiesaa.runtime.lifecycle;

import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.runtime.admin.AdminDebugHost;
import io.github.zombiesaa.runtime.admin.AdminDebugService;
import io.github.zombiesaa.game.PlayerSnapshot;
import io.github.zombiesaa.game.GameDifficulty;
import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.core.map.MapIntroProfile;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.MapRegistry;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.weapon.ShotBehavior;
import io.github.zombiesaa.zombie.ZombieKind;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.zombie.DamageReductionRules;
import io.github.zombiesaa.zombie.HeavyMobRules;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Difficulty;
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
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.SlimeSplitEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetEvent;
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
import java.util.Collections;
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
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import io.github.zombiesaa.game.RuntimeSupport;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.runtime.hud.HudHost;
import io.github.zombiesaa.runtime.hud.HudService;
import io.github.zombiesaa.runtime.GameContext;
import io.github.zombiesaa.game.RuntimeSupport.ArmorDisplay;
import io.github.zombiesaa.game.RuntimeSupport.BlockChange;
import io.github.zombiesaa.game.RuntimeSupport.ComponentLabel;
import io.github.zombiesaa.game.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.game.RuntimeSupport.WindowRuntime;
import io.github.zombiesaa.runtime.map.MapHost;
import io.github.zombiesaa.runtime.map.MapService;
import io.github.zombiesaa.runtime.weapon.WeaponCombatService;
import io.github.zombiesaa.runtime.weapon.WeaponFxService;
import io.github.zombiesaa.runtime.weapon.WeaponHost;
import io.github.zombiesaa.runtime.weapon.WeaponSkillService;
import io.github.zombiesaa.runtime.zombie.ZombieBossService;
import io.github.zombiesaa.runtime.zombie.ZombieAiService;
import io.github.zombiesaa.runtime.zombie.ZombieCarrierService;
import io.github.zombiesaa.runtime.zombie.ZombieCleanupService;
import io.github.zombiesaa.runtime.zombie.ZombieFxService;
import io.github.zombiesaa.runtime.zombie.ZombieCubeService;
import io.github.zombiesaa.runtime.zombie.ZombieLifecycleService;
import io.github.zombiesaa.runtime.zombie.ZombieRangedService;
import io.github.zombiesaa.runtime.zombie.ZombieSpawnService;
import io.github.zombiesaa.runtime.zombie.ZombieUfoService;
import io.github.zombiesaa.zombie.ZombieManager;
import static io.github.zombiesaa.hud.HudManager.lockHunger;
import io.github.zombiesaa.game.*;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.runtime.lifecycle.GameLifecycleState;
import static io.github.zombiesaa.game.GameManager.reply;
import static io.github.zombiesaa.game.GameManager.replyf;
import static io.github.zombiesaa.game.RuntimeSupport.cancelTask;
import static io.github.zombiesaa.game.RuntimeSupport.clampInt;

/**
 * P5 (R5-04): lobby/guide/difficulty bookkeeping, return-to-lobby bed flow,
 * /rejoin, /forcejoin and the per-player rejoin snapshot.
 *
 * <p>Package-private collaborator of {@link GameLifecycleService}; it holds
 * only the lifecycle-only fields moved out of the P4 facade and reads/writes
 * shared runtime state through the same single {@link GameLifecycleState}.</p>
 */
final class GameJoinService {

    private final GameManager host;
    private final GameLifecycleState state;
    private final GameSettingsMenu settingsMenu;
    private final java.util.function.Consumer<String> cleanupSession;

    private final Map<UUID, BukkitTask> lobbyReturnTasks = new HashMap<>();
    private final Set<UUID> hiddenGuides = new HashSet<>();
    private UUID difficultyLeaderId;
    private int initialPartySize = 1;
    private final Map<UUID, RejoinState> rejoinInventories = new LinkedHashMap<>();

    private record RejoinState(ItemStack[] contents, int heldSlot, Set<PerkType> perks,
                               int extraHealthTier, int ultimatePerkTier) {
    }

    GameJoinService(final GameManager host, final GameLifecycleState state,
                    final GameSettingsMenu settingsMenu,
                    final java.util.function.Consumer<String> cleanupSession) {
        this.host = java.util.Objects.requireNonNull(host, "host");
        this.state = java.util.Objects.requireNonNull(state, "state");
        this.settingsMenu = java.util.Objects.requireNonNull(settingsMenu, "settingsMenu");
        this.cleanupSession = java.util.Objects.requireNonNull(cleanupSession, "cleanupSession");
    }

    UUID difficultyLeaderId() { return difficultyLeaderId; }
    int initialPartySize() { return initialPartySize; }

    /** Snapshot the party leader and starting size at the same point as the former startGame. */
    void setParty(final UUID leaderId, final int size) {
        this.difficultyLeaderId = leaderId;
        this.initialPartySize = size;
    }

    /** A brand-new game never inherits a previous game's /rejoin loadouts. */
    void clearRejoinInventories() { rejoinInventories.clear(); }

    /** Session cleanup / failed-start rollback: reset all join/lobby state in the original order. */
    void resetSessionState() {
        rejoinInventories.clear();
        difficultyLeaderId = null;
        initialPartySize = 1;
        cancelLobbyReturnTasks();
    }

    public boolean canChooseDifficulty(final Player player, final GameDifficulty target) {
        return player != null && state.session() != null && MapDifficultyRules.canSelect(
                state.session().getMapId(), target, player.getUniqueId(), difficultyLeaderId,
                initialPartySize, state.session().getPlayers().size(), state.session().getDifficulty(),
                state.session().isDifficultyLocked());
    }

    public boolean toggleGuideHidden(final Player player) {
        if (player == null) {
            return false;
        }
        final UUID id = player.getUniqueId();
        if (hiddenGuides.remove(id)) {
            if (state.session() != null && state.session().getPhase() == GamePhase.COUNTDOWN
                    && state.session().getPlayer(id) != null
                    && (player.getInventory().getItem(HotbarLayout.MELEE_SLOT) == null
                    || player.getInventory().getItem(HotbarLayout.MELEE_SLOT).getType().isAir())) {
                player.getInventory().setItem(HotbarLayout.MELEE_SLOT,
                        HotbarPlaceholders.guide(LocalizedText.lang(player)));
            }
            player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "The Guide book will appear again during preparation.",
                    "指南书将重新在准备阶段出现。"), NamedTextColor.GREEN));
            return false;
        }
        hiddenGuides.add(id);
        if (state.session() != null && state.session().getPhase() == GamePhase.COUNTDOWN
                && state.session().getPlayer(id) != null
                && HotbarPlaceholders.tagOf(player.getInventory().getItem(HotbarLayout.MELEE_SLOT))
                        == HotbarPlaceholders.Tag.GUIDE) {
            player.getInventory().setItem(HotbarLayout.MELEE_SLOT, null);
        }
        player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                "The Guide book is hidden.",
                "已隐藏指南书。"), NamedTextColor.YELLOW));
        return true;
    }

    public boolean tryUseLobbyBed(final PlayerInteractEvent event) {
        if (event == null || event.getHand() != EquipmentSlot.HAND) {
            return false;
        }
        final Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return false;
        }
        if (HotbarPlaceholders.tagOf(event.getItem()) != HotbarPlaceholders.Tag.BED) {
            return false;
        }
        event.setCancelled(true);
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        final Player player = event.getPlayer();
        if (state.session() == null || state.session().getPhase() != GamePhase.COUNTDOWN
                || state.session().getPlayer(player.getUniqueId()) == null) {
            return true;
        }
        requestReturnToLobby(player);
        return true;
    }

    private void requestReturnToLobby(final Player player) {
        final UUID id = player.getUniqueId();
        if (lobbyReturnTasks.containsKey(id)) {
            player.sendActionBar(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "Returning to the lobby in 3 seconds...",
                    "将在 3 秒后返回大厅……"), NamedTextColor.YELLOW));
            return;
        }
        player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                "Returning to the lobby in 3 seconds.",
                "将在 3 秒后返回大厅。"), NamedTextColor.YELLOW));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f, 1.2f);
        lobbyReturnTasks.put(id, Bukkit.getScheduler().runTaskLater(state.plugin(),
                () -> finishReturnToLobby(player), PreGameRules.RETURN_TO_LOBBY_DELAY_TICKS));
    }

    private void finishReturnToLobby(final Player player) {
        final UUID id = player.getUniqueId();
        lobbyReturnTasks.remove(id);
        if (state.session() == null || state.session().getPhase() != GamePhase.COUNTDOWN
                || state.session().getPlayer(id) == null) {
            return;
        }
        leaveCountdownToLobby(player);
    }

    private void leaveCountdownToLobby(final Player player) {
        final UUID id = player.getUniqueId();
        if (state.session() == null || state.session().getPhase() != GamePhase.COUNTDOWN) {
            return;
        }
        settingsMenu.releaseFor(player);
        if (state.session().removePlayer(id) == null) {
            return;
        }
        settingsMenu.refreshOpenMenus();
        final PlayerSnapshot snapshot = state.snapshots().remove(id);
        state.huds().remove(id);
        host.clearPowerUpBars(id);
        host.restoreTabNames();
        final Location lobby = state.worldManager().getSpawn("lobby");
        if (snapshot != null) {
            snapshot.restore(player, lobby);
        } else if (lobby != null) {
            player.teleport(lobby);
        }
        player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                "Returned to the lobby.", "已返回大厅。"), NamedTextColor.GREEN));
        if (state.session().getPlayers().isEmpty()) {
            cleanupSession.accept("all players returned to lobby during preparation");
            return;
        }
        host.broadcast(lang -> Component.text(TextLang.fmt(lang,
                "{0} returned to the lobby during preparation.",
                "{0} 在准备阶段返回了大厅。", player.getName()), NamedTextColor.YELLOW));
        host.updateHud();
    }

    void cancelLobbyReturnTasks() {
        for (final BukkitTask task : lobbyReturnTasks.values()) {
            cancelTask(task);
        }
        lobbyReturnTasks.clear();
    }

    public void cancelLobbyReturnTask(final UUID id) {
        final BukkitTask task = lobbyReturnTasks.remove(id);
        if (task != null) {
            cancelTask(task);
        }
    }

    public boolean rejoin(final CommandSender sender) {
        if (!(sender instanceof final Player player)) {
            reply(sender, NamedTextColor.RED,
                    "Only players can use /rejoin.", "只有玩家可以使用 /rejoin。");
            return false;
        }
        if (state.session() == null) {
            reply(sender, NamedTextColor.RED,
                    "There is no active game to rejoin.", "当前没有可重新加入的对局。");
            return false;
        }
        final GamePlayer gp = state.session().getPlayer(player.getUniqueId());
        if (gp == null) {
            reply(sender, NamedTextColor.RED,
                    "You are not a player in the current game.",
                    "你不是当前对局中的玩家。");
            return false;
        }
        if (state.snapshots().containsKey(player.getUniqueId())) {
            reply(sender, NamedTextColor.YELLOW,
                    "You are already in the game.", "你已经在游戏中了。");
            return false;
        }
        if (state.session().getPhase() != GamePhase.RUNNING) {
            if (state.session().getPhase() == GamePhase.GAME_OVER) {
                reply(sender, NamedTextColor.RED,
                        "The game is already over; you can no longer rejoin.",
                        "游戏已经结束，无法再重新加入。");
            } else {
                reply(sender, NamedTextColor.RED,
                        "You can only rejoin while the game is running.",
                        "只能在游戏进行中重新加入。");
            }
            return false;
        }
        if (state.activeSpawn() == null) {
            reply(sender, NamedTextColor.RED,
                    "The game arena is not ready yet.", "游戏场地尚未就绪。");
            return false;
        }
        restoreRejoiningPlayer(player, gp);
        host.broadcast(lang -> Component.text(TextLang.fmt(lang,
                "{0} rejoined the game!", "{0} 重新加入了游戏！", gp.getName()),
                NamedTextColor.GOLD));
        return true;
    }

    public boolean forceJoin(final CommandSender sender, final String rawTarget) {
        final Player target;
        if (rawTarget == null || rawTarget.isBlank()) {
            if (!(sender instanceof final Player self)) {
                reply(sender, NamedTextColor.YELLOW,
                        "Usage: /forcejoin <player>", "用法：/forcejoin <玩家>");
                return false;
            }
            target = self;
        } else {
            final Player named = Bukkit.getPlayerExact(rawTarget.trim());
            if (named == null || !named.isOnline()) {
                replyf(sender, NamedTextColor.RED,
                        "Player not online: {0}", "玩家不在线：{0}", rawTarget);
                return false;
            }
            if (sender instanceof final Player self && !self.getUniqueId().equals(named.getUniqueId())
                    && !sender.hasPermission("zombies.admin")) {
                reply(sender, NamedTextColor.RED,
                        "You can only use /forcejoin on yourself.",
                        "你只能对自己使用 /forcejoin。");
                return false;
            }
            target = named;
        }
        if (state.session() == null) {
            reply(sender, NamedTextColor.RED,
                    "There is no active game to join.", "当前没有可加入的对局。");
            return false;
        }
        final UUID id = target.getUniqueId();
        final GamePlayer gp = state.session().getPlayer(id);
        if (gp != null) {
            if (state.snapshots().containsKey(id)) {
                replyf(sender, NamedTextColor.YELLOW,
                        "{0} is already in the game.", "{0} 已经在游戏中了。", target.getName());
                return false;
            }
            // Quit earlier in this session: same restore path as /rejoin.
            if (state.session().getPhase() != GamePhase.RUNNING) {
                if (state.session().getPhase() == GamePhase.GAME_OVER) {
                    replyf(sender, NamedTextColor.RED,
                            "The game is over; {0} can no longer rejoin.",
                            "游戏已经结束，{0} 无法再重新加入。", target.getName());
                } else {
                    reply(sender, NamedTextColor.RED,
                            "Rejoining is only possible while the game is running.",
                            "只能在游戏进行中重新加入。");
                }
                return false;
            }
            if (state.activeSpawn() == null) {
                reply(sender, NamedTextColor.RED,
                        "The game arena is not ready yet.", "游戏场地尚未就绪。");
                return false;
            }
            restoreRejoiningPlayer(target, gp);
            host.broadcast(lang -> Component.text(TextLang.fmt(lang,
                    "{0} rejoined the game!", "{0} 重新加入了游戏！", gp.getName()),
                    NamedTextColor.GOLD));
            if (sender != target) {
                replyf(sender, NamedTextColor.GREEN,
                        "{0} rejoined the game.", "{0} 重新加入了游戏。", gp.getName());
            }
            return true;
        }
        // A brand-new participant.
        if (state.session().getPhase() == GamePhase.GAME_OVER) {
            reply(sender, NamedTextColor.RED,
                    "The game is over; you can no longer join.",
                    "游戏已经结束，你无法再加入。");
            return false;
        }
        if (state.activeMap() == null || state.activeSpawn() == null) {
            reply(sender, NamedTextColor.RED,
                    "The game arena is not ready yet.", "游戏场地尚未就绪。");
            return false;
        }
        if (state.session().getPlayers().size() >= state.activeMap().maxPlayers()) {
            reply(sender, NamedTextColor.RED, "The game is full.", "游戏人数已满。");
            return false;
        }
        state.snapshots().put(id, PlayerSnapshot.capture(target));
        host.preparePlayer(target, state.activeSpawn());
        final GamePlayer joined = new GamePlayer(id, target.getName());
        if (!state.session().addPlayer(joined)) {
            // Practically unreachable (gp == null was checked above): undo.
            final PlayerSnapshot rollback = state.snapshots().remove(id);
            if (rollback != null) {
                rollback.restore(target, null);
            }
            replyf(sender, NamedTextColor.RED,
                    "{0} could not be added to the game.",
                    "无法将 {0} 加入游戏。", target.getName());
            return false;
        }
        host.syncPerkEffects(target, joined);
        if (state.session().getPhase() == GamePhase.COUNTDOWN) {
            host.applyPreGameLoadout(target, joined);
            settingsMenu.giveHotbarItem(target);
        }
        host.updateHud();
        host.broadcast(lang -> Component.text(TextLang.fmt(lang,
                "{0} joined the game!", "{0} 加入了游戏！", joined.getName()), NamedTextColor.GOLD));
        if (sender != target) {
            replyf(sender, NamedTextColor.GREEN,
                    "{0} joined the game.", "{0} 加入了游戏。", joined.getName());
        }
        return true;
    }

    public void saveRejoinState(final Player player, final GamePlayer gp) {
        final UUID id = gp.getUuid();
        if (!state.snapshots().containsKey(id)) {
            return;
        }
        final ItemStack[] raw = player.getInventory().getContents();
        final ItemStack[] copy = new ItemStack[raw.length];
        for (int i = 0; i < raw.length; i++) {
            copy[i] = raw[i] == null ? null : raw[i].clone();
        }
        rejoinInventories.put(id, new RejoinState(copy, player.getInventory().getHeldItemSlot(),
                new LinkedHashSet<>(gp.getPerks()), gp.getExtraHealthTier(), gp.getUltimatePerkTier()));
    }

    private void restoreRejoiningPlayer(final Player player, final GamePlayer gp) {
        final UUID id = gp.getUuid();
        state.snapshots().put(id, PlayerSnapshot.capture(player));
        final RejoinState saved = rejoinInventories.remove(id);
        // 2026-12-22 user rule: a quitter who comes back mid-round starts in
        // the DEAD state; only the next round start revives them. Do not clear
        // the quit flag via the normal round-start/resurrection path here.
        final boolean wasQuit = gp.isQuit();
        if (wasQuit) {
            gp.markRejoinedDead();
        } else {
            gp.reviveAtRoundStart();
        }
        if (saved != null) {
            // task-41: markDowned() no longer wipes perks, so a quitter may
            // still own the same perks / Extra Health tiers that were saved.
            // Restore the saved state EXACTLY: clear first, then re-grant, or
            // grantPerk(EXTRA_HEALTH) would stack the saved tiers on top of
            // the retained ones and double the quitter's max health.
            gp.clearPerks();
            for (final PerkType perk : saved.perks()) {
                if (perk != PerkType.EXTRA_HEALTH && perk != PerkType.ULTIMATE) {
                    gp.grantPerk(perk);
                }
            }
            for (int i = 0; i < saved.extraHealthTier(); i++) {
                gp.grantPerk(PerkType.EXTRA_HEALTH);
            }
            for (int i = 0; i < saved.ultimatePerkTier(); i++) {
                gp.grantPerk(PerkType.ULTIMATE);
            }
        }
        host.preparePlayer(player, state.activeSpawn());
        if (saved != null) {
            final ItemStack[] raw = saved.contents();
            final ItemStack[] copy = new ItemStack[raw.length];
            for (int i = 0; i < raw.length; i++) {
                copy[i] = raw[i] == null ? null : raw[i].clone();
            }
            player.getInventory().setContents(copy);
            player.getInventory().setHeldItemSlot(Math.max(0, Math.min(8, saved.heldSlot())));
        }
        host.syncPerkEffects(player, gp);
        player.setHealth(gp.getMaxHealth());
        state.m4Runtime().applyArmor(player, gp);
        if (gp.isDead()) {
            player.setGameMode(GameMode.SPECTATOR);
        }
        // task-43: /rejoin and /forcejoin (existing participant) re-pin hunger
        // after preparePlayer + inventory restore, before the HUD refresh.
        lockHunger(player);
        host.updateHud();
    }

    /** Whether the player chose to hide guide items for this server lifetime. */
    public boolean isGuideHidden(final UUID playerId) {
        return hiddenGuides.contains(playerId);
    }
}
