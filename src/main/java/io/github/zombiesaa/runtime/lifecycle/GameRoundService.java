package io.github.zombiesaa.runtime.lifecycle;
import io.github.zombiesaa.runtime.PracticeDummyManager;
import io.github.zombiesaa.runtime.GameSettingsMenu;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.core.session.GameIntroText;
import io.github.zombiesaa.core.session.DifficultyRoundRules;

import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.runtime.admin.AdminDebugHost;
import io.github.zombiesaa.runtime.admin.AdminDebugService;
import org.bukkit.plugin.Plugin;
import io.github.zombiesaa.components.SkillItemFactory;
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
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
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
import io.github.zombiesaa.runtime.RuntimeSupport;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.runtime.hud.HudHost;
import io.github.zombiesaa.runtime.hud.HudService;
import io.github.zombiesaa.runtime.GameContext;
import io.github.zombiesaa.runtime.RuntimeSupport.ArmorDisplay;
import io.github.zombiesaa.runtime.RuntimeSupport.BlockChange;
import io.github.zombiesaa.runtime.RuntimeSupport.ComponentLabel;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime;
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
import io.github.zombiesaa.core.session.*;
import io.github.zombiesaa.runtime.lifecycle.GameLifecycleState;
import static io.github.zombiesaa.runtime.GameManager.reply;
import static io.github.zombiesaa.runtime.GameManager.replyf;
import static io.github.zombiesaa.runtime.RuntimeSupport.cancelTask;
import static io.github.zombiesaa.runtime.RuntimeSupport.clampInt;

/**
 * P5 (R5-04): countdown/intro, round-one transition, forcestart, skipround and
 * the HUD/session tick drivers.
 *
 * <p>Package-private collaborator of {@link GameLifecycleService}; it owns the
 * intro quote index and the two 1-tick task handles, and uses the same single
 * {@link GameLifecycleState}.</p>
 */
final class GameRoundService {

    private final GameManager host;
    private final GameLifecycleState state;
    private final GameSettingsMenu settingsMenu;
    private final PracticeDummyManager practiceDummies;
    private final Runnable cancelLobbyReturns;
    private final Runnable applyWorldDifficulty;

    private int introQuoteIndex;
    private boolean countdownPaused;
    private BukkitTask ghastVolleyTask;
    private BukkitTask heavyChaserTask;

    GameRoundService(final GameManager host, final GameLifecycleState state,
                     final GameSettingsMenu settingsMenu, final PracticeDummyManager practiceDummies,
                     final Runnable cancelLobbyReturns, final Runnable applyWorldDifficulty) {
        this.host = java.util.Objects.requireNonNull(host, "host");
        this.state = java.util.Objects.requireNonNull(state, "state");
        this.settingsMenu = java.util.Objects.requireNonNull(settingsMenu, "settingsMenu");
        this.practiceDummies = java.util.Objects.requireNonNull(practiceDummies, "practiceDummies");
        this.cancelLobbyReturns = java.util.Objects.requireNonNull(cancelLobbyReturns, "cancelLobbyReturns");
        this.applyWorldDifficulty = java.util.Objects.requireNonNull(applyWorldDifficulty, "applyWorldDifficulty");
    }

    void beginCountdown() {
        countdownPaused = false;
        state.setCountdownLeft(state.countdownSeconds());
        settingsMenu.giveHotbarItems();
        practiceDummies.spawnAll();
        // 2026-12-20 feedback ("游戏开始 intro 准备阶段(30s)", English + Chinese
        // client screenshots): the whole intro is shown once per game —
        //   • ONE title: red Zombies / 僵尸末日 + one gray quote (per-game pick),
        //   • a PINK bossbar + waiting-lobby sidebar (HudManager, COUNTDOWN),
        //   • chat countdown lines at countdownLeft ∈ {20,10,5,4,3,2,1}:
        //     20/10 once each, then 5..1 every second (2026-12-20 09:34 feedback;
        //     the 15 s slot was removed on 2026-12-20 10:04),
        //   • a BLOCK_NOTE_BLOCK_HAT tick ONLY in the final 5 seconds (5,4,3,2,1;
        //     2026-12-20 09:23 feedback: no tick for 30..6).
        // The title is NEVER re-sent every second (the old behaviour re-showed
        // ALIEN ARCARIUM each tick); it exists for about 4 s only (2026-12-20
        // 09:xx feedback: fade 500 ms / stay 3000 ms / fade 500 ms), while the
        // sidebar + PINK bossbar carry the rest of the countdown.
        // The intro text/profile belongs to the active map rules (R2-04): AA
        // keeps its exact historical texts, Standard30 uses the same generic
        // texts with the map's own display name in both languages.
        introQuoteIndex = ThreadLocalRandom.current().nextInt(host.currentMapRules().intro().quoteCount());
        showIntroTitle();
        // 2026-12-20 09:34 feedback ("剩余5s时 左下角会进行倒计时 20s 15s 10s 会各自
        // 发一次"; 10:04 correction "将15s的挡位删掉"): chat countdown only at
        // countdownLeft = 20, 10, then 5..1 every second (15 is silent). The
        // initial value announces only if it is itself one of those seconds
        // (e.g. a 10 s countdown); 30/60 s starts stay silent until 20 s.
        if (GameIntroText.isCountdownAnnouncementSecond(state.countdownLeft())) {
            broadcastIntroStart();
        }
        // Initial tick only inside the final 5 seconds (a short countdown <= 5 s
        // still starts ticking right away; a 30 s intro is silent until 5 s).
        if (GameIntroText.isCountdownTickSoundSecond(state.countdownLeft())) {
            playCountdownTick();
        }
        host.updateHud();
        state.setCountdownTask(Bukkit.getScheduler().runTaskTimer(state.plugin(), () -> {
            if (state.session() == null || state.cleaningUp()) {
                cancelTask(state.countdownTask());
                state.setCountdownTask(null);
                countdownPaused = false;
                return;
            }
            if (host.enforceHumanPresence("no human players remaining during preparation")) {
                return;
            }
            if (countdownPaused) {
                host.updateHud();
                settingsMenu.refreshOpenMenus();
                return;
            }
            state.setCountdownLeft(state.countdownLeft() - 1);
            if (state.countdownLeft() > 0) {
                // 2026-12-20 09:23 feedback ("最后5s才会有打板的音效"):
                // BLOCK_NOTE_BLOCK_HAT only for countdownLeft = 5,4,3,2,1.
                if (GameIntroText.isCountdownTickSoundSecond(state.countdownLeft())) {
                    playCountdownTick();
                }
                // 2026-12-20 09:34: chat countdown at 20/10 once (15 s slot removed
                // 10:04), then 5/4/3/2/1 every second (same sentence for 5..1, [remake]).
                if (GameIntroText.isCountdownAnnouncementSecond(state.countdownLeft())) {
                    broadcastIntroStart();
                }
                host.updateHud();
                settingsMenu.refreshOpenMenus();
            } else {
                cancelTask(state.countdownTask());
                state.setCountdownTask(null);
                countdownPaused = false;
                beginRunningRoundOne();
            }
        }, 20L, 20L));
    }

    private void showIntroTitle() {
        final GameIntroText.TitleTiming timing = GameIntroText.introTitleTiming(state.countdownLeft());
        final MapIntroProfile intro = host.currentMapRules().intro();
        final Title.Times times = Title.Times.times(
                Duration.ofMillis(timing.fadeInMillis()),
                Duration.ofMillis(timing.stayMillis()),
                Duration.ofMillis(timing.fadeOutMillis()));
        for (final Player player : host.onlineParticipants()) {
            final String lang = GameIntroText.languageFor(player.locale());
            final Title shown = Title.title(
                    Component.text(intro.title(lang), NamedTextColor.RED),
                    Component.text(intro.quoteFor(lang, introQuoteIndex), NamedTextColor.GRAY),
                    times);
            player.showTitle(shown);
        }
    }

    private void broadcastIntroStart() {
        final MapIntroProfile intro = host.currentMapRules().intro();
        for (final Player player : host.onlineParticipants()) {
            final String lang = GameIntroText.languageFor(player.locale());
            player.sendMessage(Component.text(intro.startBroadcast(lang, state.countdownLeft()),
                    NamedTextColor.YELLOW));
        }
    }

    private void playCountdownTick() {
        for (final Player player : host.onlineParticipants()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1.0f, 1.0f);
        }
    }

    boolean isCountdownPaused() {
        return countdownPaused;
    }

    boolean toggleCountdownPause(final Player actor) {
        if (state.session() == null || state.session().getPhase() != GamePhase.COUNTDOWN) {
            return false;
        }
        countdownPaused = !countdownPaused;
        final String name = actor == null ? "Server" : actor.getName();
        host.broadcast(lang -> Component.text(name, NamedTextColor.AQUA)
                .append(Component.text(countdownPaused
                        ? TextLang.pick(lang, " paused the preparation countdown.", " 暂停了准备倒计时。")
                        : TextLang.pick(lang, " resumed the preparation countdown.", " 恢复了准备倒计时。"),
                        NamedTextColor.YELLOW)));
        host.updateHud();
        settingsMenu.refreshOpenMenus();
        return true;
    }

    boolean extendCountdown(final Player actor, final int extraSeconds) {
        if (state.session() == null || state.session().getPhase() != GamePhase.COUNTDOWN || extraSeconds <= 0) {
            return false;
        }
        final int updated = Math.min(300, Math.max(1, state.countdownLeft()) + extraSeconds);
        state.setCountdownLeft(updated);
        final String name = actor == null ? "Server" : actor.getName();
        host.broadcast(lang -> Component.text(name, NamedTextColor.AQUA)
                .append(Component.text(TextLang.pick(lang,
                        " extended preparation by +" + extraSeconds + "s (" + updated + "s left).",
                        " 延长了准备倒计时 +" + extraSeconds + " 秒（剩余 " + updated + " 秒）。"),
                        NamedTextColor.YELLOW)));
        host.updateHud();
        settingsMenu.refreshOpenMenus();
        return true;
    }

    void beginRunningRoundOne() {
        countdownPaused = false;
        if (state.session() == null || state.session().getPhase() != GamePhase.COUNTDOWN) {
            return;
        }
        if (host.enforceHumanPresence("no human players remaining before round 1")) {
            return;
        }
        if (!state.session().markRunning()) {
            return;
        }
        // Round 1 has started: bind the match id and advance every lease from
        // PREPARING to PLAYING. A failure is logged but does not stop the
        // already-running round; final cleanup still releases the ticket.
        if (!host.arcadeLeases().markPlaying()) {
            state.plugin().getLogger().warning("[zombies] Failed to advance ArcadeCore leases to PLAYING for round 1.");
        }
        cancelLobbyReturns.run();
        practiceDummies.removeAll();
        settingsMenu.closeAll();
        // The preparation phase uses a separate Guide + Pistol(10/999) hotbar.
        // Round 1 swaps in the real AA loadout and resets any pre-game shot
        // cooldown/reload so the temporary ammo cannot leak into the match.
        for (final GamePlayer gp : state.session().getPlayers()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online != null && online.isOnline()) {
                gp.resetPistolForGameStart();
                host.applyInGameLoadout(online);
            }
        }
        host.updateHud();
        state.setRoundTransitionPending(false);
        applyWorldDifficulty.run();
        // 2026-12-20: the PINK waiting-lobby intro bossbar belongs to COUNTDOWN
        // only; hide it immediately. The red "ROUND 1" title is now shown by
        // ZombieManager.spawnRound for every round (including round 1), so the
        // old duplicate "Alien + Eye Hunter are incoming" subtitle is gone.
        host.clearIntroBars();
        host.spawnRound(state.session().getRound());
    }

    public boolean forceStart(final CommandSender sender) {
        final String name = sender == null ? "Server" : sender.getName();
        if (state.session() == null) {
            reply(sender, NamedTextColor.RED,
                    "No active game to force start.", "当前没有可强制开始的对局。");
            return false;
        }
        if (state.session().getPhase() != GamePhase.COUNTDOWN) {
            reply(sender, NamedTextColor.RED,
                    "The game is not in the intro/countdown phase.",
                    "当前对局不在开场倒计时阶段。");
            return false;
        }
        // Cancel the countdown task FIRST so none of its remaining ticks can
        // call beginRunningRoundOne() again; beginRunningRoundOne() itself
        // keeps its phase/markRunning guards for repeated calls.
        cancelTask(state.countdownTask());
        state.setCountdownTask(null);
        state.setCountdownLeft(0);
        state.plugin().getLogger().info("[game] forcestart by " + name);
        host.broadcast(lang -> Component.text(name, NamedTextColor.AQUA)
                .append(Component.text(TextLang.pick(lang,
                        " force-started the game!", " 强制开始了游戏！"), NamedTextColor.YELLOW)));
        reply(sender, NamedTextColor.GREEN,
                "Force-started the game.", "已强制开始游戏。");
        beginRunningRoundOne();
        return true;
    }

    public void skipRound(final CommandSender sender, final Integer targetRound) {
        if (state.session() == null || state.session().getPhase() != GamePhase.RUNNING) {
            reply(sender, NamedTextColor.RED,
                    "There is no running game to skip a round in.",
                    "当前没有进行中的对局，无法跳过回合。");
            return;
        }
        if (sender instanceof final Player player
                && state.session().getPlayer(player.getUniqueId()) == null
                && !sender.hasPermission("zombies.admin")) {
            reply(sender, NamedTextColor.RED,
                    "Only players in the current game can skip rounds.",
                    "只有当前对局中的玩家可以跳过回合。");
            return;
        }
        final int currentSource = state.session().getRound();
        final int current = state.session().getDisplayRound();
        final int max = state.activeMap() == null ? 0 : state.activeMap().maxRound(state.session().getDifficulty());
        final int maxDisplay = DifficultyRoundRules.maxDisplayRound(
                state.session().getMapId(), state.session().getDifficulty(), max);
        final int targetSource;
        final int targetDisplay;
        if (targetRound == null) {
            // No argument: skip the current round -> the next displayed round.
            // EZ/Alien Arcadium jumps from source 70 to source 101 (display 71).
            targetSource = state.activeMap() == null ? -1
                    : DifficultyRoundRules.nextSourceRound(state.session().getMapId(),
                            state.session().getDifficulty(), currentSource, max);
            if (targetSource < 0 || state.activeMap() == null
                    || state.activeMap().round(targetSource, state.session().getDifficulty()).isEmpty()) {
                if (state.activeMap() != null && currentSource >= max) {
                    replyf(sender, NamedTextColor.RED,
                            "Round {0} is the last round; there is no round to skip to.",
                            "第 {0} 回合已是最后一回合，没有可跳过的后续回合。", current);
                } else {
                    replyf(sender, NamedTextColor.RED,
                            "No such round: {0} (configured 1..{1}).",
                            "不存在该回合：{0}（已配置 1..{1}）。", current + 1, maxDisplay);
                }
                return;
            }
            targetDisplay = DifficultyRoundRules.displayRound(state.session().getMapId(),
                    state.session().getDifficulty(), targetSource);
        } else {
            targetDisplay = targetRound;
            targetSource = DifficultyRoundRules.sourceRoundForDisplay(state.session().getMapId(),
                    state.session().getDifficulty(), targetRound, max);
            if (targetSource < 0 || state.activeMap() == null
                    || state.activeMap().round(targetSource, state.session().getDifficulty()).isEmpty()) {
                replyf(sender, NamedTextColor.RED,
                        "No such round: {0} (configured 1..{1}).",
                        "不存在该回合：{0}（已配置 1..{1}）。", targetRound, maxDisplay);
                return;
            }
            if (targetSource == currentSource) {
                replyf(sender, NamedTextColor.YELLOW,
                        "Already on round {0}; nothing to skip.",
                        "当前已经是第 {0} 回合，无需跳过。", current);
                return;
            }
        }
        if (!host.jumpToRound(targetSource)) {
            replyf(sender, NamedTextColor.RED,
                    "Could not skip to round {0}.", "无法跳过至第 {0} 回合。", targetDisplay);
            return;
        }
        // spawnRound inside jumpToRound has already shown the normal red ROUND
        // banner; only a gold chat line is added here, localised per client.
        for (final Player player : host.onlineParticipants()) {
            final String language = GameIntroText.languageFor(player.locale());
            final String message = GameIntroText.isChinese(language)
                    ? "已跳过至第 " + targetDisplay + " 回合！"
                    : "Skipped to round " + targetDisplay + "!";
            player.sendMessage(Component.text(message, NamedTextColor.GOLD));
        }
        // Participants already got the broadcast above; console / non-playing
        // admins get a separate green confirmation.
        final boolean senderIsParticipant = sender instanceof final Player player
                && state.session().getPlayer(player.getUniqueId()) != null;
        if (!senderIsParticipant) {
            replyf(sender, NamedTextColor.GREEN,
                    "Skipped from round {0} to round {1}.",
                    "已从第 {0} 回合跳过至第 {1} 回合。", current, targetDisplay);
        }
    }

    void startHudTask() {
        cancelTask(state.hudTask());
        state.setHudTask(Bukkit.getScheduler().runTaskTimer(state.plugin(), this::tickSession, RuntimeSupport.HUD_PERIOD_TICKS, RuntimeSupport.HUD_PERIOD_TICKS));
        cancelTask(state.reloadBarTask());
        state.setReloadBarTask(Bukkit.getScheduler().runTaskTimer(state.plugin(), host::tickWeaponItems, 1L, 1L));
        // 2026-12-20 feedback (merged power-up bossbar "Double Gold, Insta Kill - 6.6s"):
        // refresh the single merged bar every 2 ticks so its countdown shows 0.1 s
        // precision; the 10-tick HUD task above alone would only update it every 0.5 s.
        host.startPowerUpBarTask();
        cancelTask(state.windowRepairTask());
        state.setWindowRepairTask(Bukkit.getScheduler().runTaskTimer(state.plugin(), host::tickSneakRepairs, 10L, 10L));
        // 2026-12-22: Slime / MagmaCube walking is the ordinary ground
        // MoveControl + PathNavigation lane (installed at spawn by
        // CubeGroundMovement, driven from maintainZombies every 500 ms). This
        // 1-tick task now only runs their manual melee.
        cancelTask(state.slimeWalkTask());
        state.setSlimeWalkTask(Bukkit.getScheduler().runTaskTimer(state.plugin(), host::tickSlimeWalking, 1L, 1L));
        // 2026-12-20 gap G-05: Ghast triple-fireball volleys. Vanilla AI is off on
        // the stationary Ghasts, so a 1-tick plugin scheduler drives the attack
        // (cadence/damage = FireballRules [remake]); cancelled on every cleanup.
        cancelTask(ghastVolleyTask);
        ghastVolleyTask = Bukkit.getScheduler().runTaskTimer(state.plugin(), host::tickGhastVolleys, 1L, 1L);
        // 2026-12-20 15:5x "检查巨人 铁傀儡是否做好了索敌": 1-tick driver for the
        // street-only heavy chasers (4 Giant kinds + Iron Golem). Pins the target
        // to the nearest living participant every tick, direct-drives a pathless
        // Giant and lands the Giant's manual melee (vanilla Giant has no goals).
        cancelTask(heavyChaserTask);
        heavyChaserTask = Bukkit.getScheduler().runTaskTimer(state.plugin(), host::tickHeavyChasers, 1L, 1L);
        host.spawnDoorHolograms();
        host.spawnComponentDisplays();
    }

    private void tickSession() {
        if (state.session() == null || state.cleaningUp()) {
            return;
        }
        if (host.enforceHumanPresence("no human players remaining in game")) {
            return;
        }
        final long now = System.currentTimeMillis();
        if (state.session().getPhase() == GamePhase.RUNNING) {
            host.updateComponentLabelVisibility();
            host.updateArmorDisplays();
            host.tickInteractionHints();
            for (final GamePlayer gp : state.session().getPlayers()) {
                if (gp.isDowned()) {
                    continue;
                }
                final Player player = Bukkit.getPlayer(gp.getUuid());
                if (player == null) {
                    continue;
                }
                host.syncPerkEffects(player, gp);
                for (final WeaponState state : gp.getOwnedWeaponStates()) {
                    final WeaponType type = state.getType();
                    if (type.isMelee() || !state.tick(now)) {
                        continue;
                    }
                    // A reload keeps ticking while the player swaps guns, so
                    // entering another weapon's cooldown never freezes it.
                    // 2026-12-20 task-50: reload completion keeps only the
                    // crossbow loading-end sound. The BLOCK_NOTE_BLOCK_PLING
                    // pling and the "<Weapon> reloaded (...)" actionbar are
                    // intentionally removed; updateHud() below clears the
                    // persistent red bold RELOADING indicator on the same tick.
                    player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_END,
                            0.55f, host.reloadPitch(type));
                }
            }
            host.maintainZombies(now);
        }
        state.m4Runtime().tick(now);
        host.updateHud();
    }

    /** Cancels the two 1-tick drivers started by {@link #startHudTask()} (called by cleanup). */
    public void cancelGhastAndHeavyChaserTasks() {
        cancelTask(ghastVolleyTask);
        ghastVolleyTask = null;
        cancelTask(heavyChaserTask);
        heavyChaserTask = null;
    }
}
