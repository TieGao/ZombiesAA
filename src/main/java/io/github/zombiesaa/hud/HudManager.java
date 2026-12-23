package io.github.zombiesaa.hud;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GameDifficulty;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.game.GameIntroText;
import io.github.zombiesaa.game.HungerLock;
import io.github.zombiesaa.game.MapDifficultyRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.i18n.TextNames;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.game.PlayerSnapshot;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.core.map.MapIntroProfile;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.weapon.ReloadFeedbackRules;
import io.github.zombiesaa.weapon.WeaponCooldownRules;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.weapon.ShotBehavior;
import io.github.zombiesaa.zombie.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.bossbar.BossBar;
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
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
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
import io.github.zombiesaa.game.GameRuntimeBase;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.map.AARegions;
import io.github.zombiesaa.map.MapRuntime;
import io.github.zombiesaa.weapon.WeaponCombat;
import io.github.zombiesaa.zombie.ZombieManager;

/**
 * HUD layer: per-player sidebar ({@link PlayerHud}), vanilla XP-bar ammo /
 * cooldown display and action-bar feedback. Ammo = XP level (magazine +
 * reserve), cooldown = XP progress (0%..99.98% while cooling, 99.99% ready).
 * Hit gold is sent to chat by {@code WeaponCombat}, not to the action bar.
 */

public abstract class HudManager extends GameRuntimeBase {

    /**
     * One merged countdown BossBar per player (2026-12-20 feedback: the original
     * stacks every active timed power-up into a single top bar, e.g.
     * {@code Double Gold, Insta Kill - 6.6s}, instead of one bar per effect).
     */
    private final Map<UUID, PowerUpBarState> powerUpBars = new HashMap<>();
    /**
     * 2-tick task refreshing the merged power-up bossbars at 0.1 s countdown
     * precision (the 10-tick HUD task alone would only give 0.5 s). Started in
     * {@code GameManager.startHudTask()} and cancelled with the other HUD tasks.
     */
    protected BukkitTask powerUpBarTask;
    /**
     * One PINK waiting-lobby BossBar per player during the COUNTDOWN intro
     * phase (2026-12-20 feedback, English + Simplified-Chinese client
     * screenshots): {@code Playing ZOMBIES} for English clients,
     * {@code 体验僵尸末日} for Chinese clients (the server address was removed
     * on the user's second correction). Kept separate from
     * {@link #powerUpBars} (which only has data for active timed power-ups in
     * RUNNING), so the two bars can never stack or overwrite.
     */
    private final Map<UUID, IntroBarState> introBars = new HashMap<>();

    /** One player's intro bar plus the language its title was last rendered in. */
    private static final class IntroBarState {
        final BossBar bar;
        String language;

        IntroBarState(final BossBar bar, final String language) {
            this.bar = bar;
            this.language = language;
        }
    }

    /**
     * Cached merged bar for one player: the {@link BossBar} is created once and
     * reused for the whole session, only its name/progress are updated.
     */
    private static final class PowerUpBarState {
        final BossBar bar;
        Component lastTitle;
        float lastProgress = Float.NaN;

        PowerUpBarState(final BossBar bar) {
            this.bar = bar;
        }
    }
    /** Original sidebar row 1: date in MM/dd/yy (2026-12-19 client capture §一/§六). */
    private static final DateTimeFormatter SIDEBAR_DATE = DateTimeFormatter.ofPattern("MM/dd/yy");
    /**
     * Distinct invisible spacer rows for the in-game sidebar (2026-12-20 14:42
     * feedback: restore the original's two gaps). A scoreboard keys rows by
     * their exact string, so two different runs of reset (§r) codes keep both
     * rows as separate keys while still rendering as blank. Pure formatting
     * codes are used on purpose: zero-width-space variants rendered as stray
     * boxes in the client (2026-12-20 15:5x feedback). Same approach as the
     * waiting-lobby intro sidebar ({@link GameIntroText#BLANK_ROW_1} /
     * {@link GameIntroText#BLANK_ROW_2}).
     */
    /**
     * 2026-12-20 17:0x feedback ("日期与回合间应该有一行留白"): a third spacer
     * between the date row and the round row. It needs its own key (a third
     * run of reset codes) so the scoreboard keeps it as a separate row.
     */
    private static final String SIDEBAR_BLANK_ROW_0 = "\u00a7r\u00a7r\u00a7r";
    private static final String SIDEBAR_BLANK_ROW_1 = "\u00a7r";
    private static final String SIDEBAR_BLANK_ROW_2 = "\u00a7r\u00a7r";

    protected HudManager(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
    }

    /**
     * UUIDs of participants whose {@code player.playerListName} this HUD has
     * rewritten for the current session (task-42). Only these are restored on
     * cleanup, so a non-participant's Tab name is never touched.
     */
    private final Set<UUID> tabNameUsers = new LinkedHashSet<>();

    /**
     * 2026-12-20 task-50: participants whose actionbar is currently owned by
     * the persistent red bold {@code RELOADING} indicator (holding a gun that
     * is reloading). A player leaves the set on reload completion, on switching
     * to a gun that is not reloading, and when going down.
     */
    private final Set<UUID> reloadingIndicatorPlayers = new HashSet<>();
    /** Session the reload-indicator bookkeeping belongs to; a new session resets it. */
    private GameSession reloadIndicatorSession;

    protected void updateHud() {
        if (session == null) {
            reloadingIndicatorPlayers.clear();
            reloadIndicatorSession = null;
            return;
        }
        if (reloadIndicatorSession != session) {
            reloadingIndicatorPlayers.clear();
            reloadIndicatorSession = session;
        }
        final List<GamePlayer> players = session.getPlayers();
        for (final GamePlayer gp : players) {
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null) {
                continue;
            }
            PlayerHud hud = huds.get(gp.getUuid());
            if (hud == null) {
                hud = new PlayerHud(player, currentMapRules().intro());
                huds.put(gp.getUuid(), hud);
            }
            // Downed players are represented by a lying Mannequin corpse; the
            // real player is hidden in spectator (2026-12-19 corpse feedback).
            // This also covers a reconnect that restored the old lobby mode.
            if (gp.isDowned() && player.getGameMode() != GameMode.SPECTATOR) {
                player.setGameMode(GameMode.SPECTATOR);
            }
            // task-43: participants never go hungry during the match; every
            // 0.5 s HUD tick re-pins foodLevel=20 / saturation=20. Lobby players
            // are not in a session, so updateHud() returns above and never
            // reaches this line.
            lockHunger(player);
            final long now = System.currentTimeMillis();
            final List<String> lines = new ArrayList<>();
            final boolean introPhase = session.getPhase() == GamePhase.COUNTDOWN;
            final Component sidebarHeader;
            if (introPhase) {
                // 2026-12-20 feedback ("游戏开始 intro 准备阶段"): waiting-lobby
                // sidebar from the English + Simplified-Chinese client
                // screenshots, in the player's own client language (Paper
                // Player.locale(): language "zh" -> Chinese, otherwise English).
                // The bold gold game name is the scoreboard objective's display
                // name; the body has date / blank / Map / Players / blank /
                // Starting in Ns (no website row since the 2026-12-20 second
                // correction). No gold rows, Time, Kills or Area during COUNTDOWN.
                final String introLang = GameIntroText.languageFor(player.locale());
                // R2-04: the waiting-lobby text is the active map's intro
                // profile. AA yields the identical historical strings (incl.
                // 外星游乐园); Standard30 shows its own display name in both
                // languages with the same generic header/labels.
                final MapIntroProfile intro = currentMapRules().intro();
                sidebarHeader = Component.text(intro.lobbyHeader(introLang), NamedTextColor.GOLD)
                        .decorate(TextDecoration.BOLD);
                lines.addAll(intro.waitingLobbyBodyLines(
                        introLang,
                        LocalDate.now().format(SIDEBAR_DATE),
                        players.size(),
                        activeMap == null ? players.size() : activeMap.maxPlayers(),
                        Math.max(0, countdownLeft)));
            } else {
                // 2026-12-20 13:49 user feedback ("游戏内右侧面板 UI 还是不符合
                // 预期，排布太紧凑了"): the original in-game sidebar is grouped
                // with two blank rows, not one tight column. Order:
                // date / Round (+ wave progress) / Zombies Left / blank /
                // player rows / blank / Difficulty / Time + Kills on one line /
                // Area. Labels follow each player's own client language, like
                // the intro sidebar. The old "ALIEN ARCARIUM" header is replaced
                // with the original ZOMBIES / 僵尸末日 title.
                final String language = GameIntroText.languageFor(player.locale());
                final boolean zh = GameIntroText.isChinese(language);
                sidebarHeader = Component.text(currentMapRules().intro().lobbyHeader(language), NamedTextColor.GOLD)
                        .decorate(TextDecoration.BOLD);
                lines.add("\u00a77" + LocalDate.now().format(SIDEBAR_DATE));
                // 2026-12-20 17:0x feedback: one blank row between the date and
                // the round (in-game sidebar). The waiting-lobby intro sidebar
                // above already has its own date/blank/Map spacing.
                lines.add(SIDEBAR_BLANK_ROW_0);
                switch (session.getPhase()) {
                    case RUNNING -> {
                        if (roundTransitionPending) {
                            lines.add(zh
                                    ? "\u00a7c第" + session.getDisplayRound() + "回合 \u00a77已清场"
                                    : "\u00a7cRound " + session.getDisplayRound() + " \u00a77cleared");
                        } else {
                            final StringBuilder roundLine = new StringBuilder(zh
                                    ? "\u00a7c第" + session.getDisplayRound() + "回合"
                                    : "\u00a7cRound " + session.getDisplayRound());
                            if (wavesTotal > 0) {
                                // Round progress stays TEXT in the scoreboard (the
                                // original never used a bossbar for it).
                                roundLine.append(" \u00a77(").append(wavesSpawned).append("/")
                                        .append(wavesTotal).append(")");
                            }
                            lines.add(roundLine.toString());
                            lines.add(zh
                                    ? "\u00a7f剩余僵尸：\u00a7a" + session.getRemainingZombies()
                                    : "\u00a7fZombies Left: \u00a7a" + session.getRemainingZombies());
                        }
                    }
                    case GAME_OVER -> {
                        lines.add(zh
                                ? "\u00a7f状态: " + (session.isVictory() ? "\u00a7a胜利" : "\u00a7c游戏结束")
                                : "\u00a7fStatus: "
                                + (session.isVictory() ? "\u00a7aVICTORY" : "\u00a7cGAME OVER"));
                        // Keep the remaining-zombie count that the old GAME_OVER
                        // sidebar already carried via the session state.
                        lines.add(zh
                                ? "\u00a7f剩余僵尸：\u00a7a" + session.getRemainingZombies()
                                : "\u00a7fZombies Left: \u00a7a" + session.getRemainingZombies());
                    }
                    default -> {
                        // COUNTDOWN is handled in the introPhase branch above.
                    }
                }
                // Distinct invisible spacers: a scoreboard keys rows by their
                // exact string; pure formatting codes (§r vs §r§r) are different
                // keys and render no glyphs (no zero-width spaces).
                lines.add(SIDEBAR_BLANK_ROW_1);
                for (final GamePlayer row : players) {
                    // task-41: downed (still revivable) = yellow "Waiting for
                    // revive" / "等待救援"; DEAD (window expired) stays red
                    // "DEAD" / "已死亡"; alive = the gold amount row.
                    final String status = SidebarPlayerStatus.label(zh, row.isDead(), row.isDowned(),
                            row.isQuit());
                    if (status != null) {
                        lines.add("\u00a7f" + row.getName() + ": " + status);
                    } else {
                        lines.add("\u00a7f" + row.getName() + ": \u00a76" + formatGold(row.getGold()));
                    }
                }
                lines.add(SIDEBAR_BLANK_ROW_2);
                if (activeMap != null
                        && MapDifficultyRules.supportsDifficultySelection(activeMap.id())) {
                    lines.add((zh ? "\u00a7f难度: \u00a7a" : "\u00a7fDifficulty: \u00a7a")
                            + difficultyLabel(session.getDifficulty(), zh));
                }
                lines.add((zh ? "\u00a7f时间: " : "\u00a7fTime: ")
                        + "\u00a7a" + formatClock(session.getElapsedMillis(now))
                        + (zh ? "\u00a7f 击杀: \u00a7a" : "\u00a7f Kills: \u00a7a") + gp.getKills());
                lines.add((zh ? "\u00a7f区域: " : "\u00a7fArea: ") + "\u00a7a"
                        + (activeMap != null
                                ? activeMap.areaNameAt(player.getLocation().getX(),
                                        player.getLocation().getZ(), language)
                                : AARegions.areaAt(player.getLocation().getX(),
                                        player.getLocation().getZ(), language)));
            }
            // Sidebar header = the objective's display name: gold bold
            // ZOMBIES / 僵尸末日 in both COUNTDOWN and the match (per client
            // language). Only touched when it actually changes.
            final org.bukkit.scoreboard.Objective sidebarObjective =
                    hud.board().getObjective("zombiesaa");
            if (sidebarObjective != null && !sidebarHeader.equals(sidebarObjective.displayName())) {
                sidebarObjective.displayName(sidebarHeader);
            }
            hud.update(lines);
            updateIntroBar(player, introPhase);
            updatePowerUpBar(player, session, now);
            updateXpBar(player, gp, now);
            // Transient actionbar feedback (reload, purchases, errors) is held
            // for actionBarUntil; once that expires clear the bar. The periodic
            // gun/ammo text was removed: magazine ammo and the shoot cooldown
            // now live on the vanilla XP bar (level = magazine, progress = cd),
            // and hit gold is a chat message.
            final Long until = actionBarUntil.get(gp.getUuid());
            if (until != null && now >= until) {
                actionBarUntil.remove(gp.getUuid());
                // A map-layer interaction prompt (machine/door/window) owns the
                // actionbar while the player keeps the same target; do not wipe
                // it just because an older feedback hold expired in this tick.
                if (!hasInteractionHint(gp.getUuid())) {
                    player.sendActionBar(Component.empty());
                }
            }
            // 2026-12-20 task-50: holding a gun that is reloading keeps red
            // bold "RELOADING" (§c§l) in the actionbar until that reload
            // completes. It is refreshed every HUD tick (0.5 s) so the client
            // never lets it expire, and is cleared on the same tick the reload
            // completes, the player switches to a gun that is not reloading,
            // or the player goes down. Transient feedback (e.g. "Already
            // reloading..." after another left click) owns the actionbar for
            // its hold window; RELOADING resumes right after it expires.
            final WeaponType heldNow = weaponItems.weaponOf(player.getInventory().getItemInMainHand());
            final WeaponState heldState = heldNow == null ? null : gp.getWeapon(heldNow);
            final boolean showReloading = ReloadFeedbackRules.showsReloadingIndicator(
                    session.getPhase() == GamePhase.RUNNING, gp.isDowned(), heldNow, heldState, now);
            final boolean feedbackHold = actionBarUntil.getOrDefault(gp.getUuid(), 0L) > now;
            final boolean wasShowingReloading = reloadingIndicatorPlayers.contains(gp.getUuid());
            switch (ReloadFeedbackRules.actionBarAction(showReloading, wasShowingReloading, feedbackHold)) {
                case SHOW_RELOADING -> {
                    reloadingIndicatorPlayers.add(gp.getUuid());
                    player.sendActionBar(reloadingActionBar());
                }
                case CLEAR -> {
                    reloadingIndicatorPlayers.remove(gp.getUuid());
                    player.sendActionBar(Component.empty());
                }
                case NONE -> {
                    if (!showReloading) {
                        // The indicator ended while a transient feedback message
                        // was still on screen: forget it so that the existing
                        // hold-expiry logic above clears the message later.
                        reloadingIndicatorPlayers.remove(gp.getUuid());
                    }
                }
            }
        }
        // task-42: participants' Tab rows carry their kill count; refreshed by
        // the same 0.5 s HUD tick (and immediately on join / rejoin / game over).
        updateTabNames();
    }

    /**
     * Actionbar shown while the held gun is reloading (2026-12-20 task-50):
     * red bold {@code RELOADING} (§c§l), the exact text in
     * {@link ReloadFeedbackRules#RELOADING_TEXT}. Built fresh per send; no
     * state is mutated here.
     */
    public static Component reloadingActionBar() {
        return Component.text(ReloadFeedbackRules.RELOADING_TEXT, NamedTextColor.RED, TextDecoration.BOLD);
    }

    // ------------------------------------------------------------------
    // task-43: hunger lock (foodLevel=20, saturation=20)
    // ------------------------------------------------------------------

    /**
     * Pins one participant's hunger to the task-43 lock values:
     * {@code foodLevel = 20}, {@code saturation = 20.0}. Called for every
     * online participant on each HUD tick (inside {@link #updateHud()}) and
     * explicitly on the revive / rejoin / forcejoin / round-start paths.
     * Values are only written when they actually drifted, so the lock does not
     * spam packets while the player is already full. Nothing else (health,
     * potions, speed, exhaustion) is touched.
     */
    public static void lockHunger(final Player player) {
        if (player == null) {
            return;
        }
        if (!HungerLock.isLocked(player.getFoodLevel(), player.getSaturation())) {
            player.setFoodLevel(HungerLock.FOOD_LEVEL);
            player.setSaturation(HungerLock.SATURATION);
        }
    }

    // ------------------------------------------------------------------
    // task-42: Tab list kill count
    // ------------------------------------------------------------------

    /**
     * Tab-list component for one participant: white player name, a space, then
     * the kill count in gray (e.g. {@code Ice_Axe 12}; {@code 0} is shown).
     * Pure formatting; the string rule lives in {@link TabDisplayName}.
     */
    public static Component tabNameComponent(final String name, final int kills) {
        final String safeName = name == null ? "" : name;
        return Component.text(safeName, NamedTextColor.WHITE)
                .append(Component.text(" ", NamedTextColor.WHITE))
                .append(Component.text(String.valueOf(TabDisplayName.clampedKills(kills)),
                        NamedTextColor.GRAY));
    }

    /** Plain Tab row (no kill count) used for GAME_OVER / restored participants. */
    private static Component plainTabName(final String name) {
        return Component.text(name == null ? "" : name);
    }

    /**
     * Rewrites {@code player.playerListName} for every online participant of
     * the current session (task-42). COUNTDOWN and RUNNING show
     * {@code <name> <kills>} (kills gray, 0 included); GAME_OVER restores the
     * plain player name. Runs at the end of {@link #updateHud()} so the 0.5 s
     * HUD tick refreshes the kills, and joins / forcejoins / rejoins pick it
     * up immediately because they call {@code updateHud()}. Non-participants
     * are never visited.
     */
    protected void updateTabNames() {
        if (session == null) {
            return;
        }
        final boolean showKills = session.getPhase() != GamePhase.GAME_OVER;
        for (final GamePlayer gp : session.getPlayers()) {
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline()) {
                continue;
            }
            final Component desired = showKills
                    ? tabNameComponent(gp.getName(), gp.getKills())
                    : plainTabName(player.getName());
            if (!desired.equals(player.playerListName())) {
                player.playerListName(desired);
            }
            if (showKills) {
                tabNameUsers.add(gp.getUuid());
            } else {
                tabNameUsers.remove(gp.getUuid());
            }
        }
    }

    /**
     * Restores the plain player name on every participant whose Tab row this
     * HUD rewrote. Called from {@code GameManager.cleanupSession()} (which
     * covers GAME_OVER end, admin stop, plugin disable, last-player quit and
     * countdown cancellation) and {@code GameManager.abortSetup()} (failed
     * start rollback). Only {@link #tabNameUsers} is touched, so
     * non-participants keep whatever Tab name they had.
     */
    protected void restoreTabNames() {
        for (final UUID id : tabNameUsers) {
            final Player player = Bukkit.getPlayer(id);
            if (player == null || !player.isOnline()) {
                continue;
            }
            final Component plain = plainTabName(player.getName());
            if (!plain.equals(player.playerListName())) {
                player.playerListName(plain);
            }
        }
        tabNameUsers.clear();
    }

    /**
     * Whether the map layer currently shows a persistent interaction prompt
     * (right-click / sneak hint) in this player's actionbar. Overridden by
     * {@code MapRuntime}; the HUD layer alone (tests, non-map contexts) has
     * none.
     */
    protected boolean hasInteractionHint(final UUID playerId) {
        return false;
    }

    /**
     * 2026-12-20 feedback (user screenshot {@code Double Gold, Insta Kill - 6.6s}):
     * every active timed power-up is merged into <b>one</b> BossBar per player.
     *
     * <ul>
     *   <li>Title: active names in a fixed order — ascending display name
     *       (Double Gold, Insta Kill, Shopping Spree), which matches the
     *       reference screenshot and keeps the order stable while the seconds
     *       tick down — joined with {@code ", "}. Each name uses its theme
     *       colour (Insta Kill red, Double Gold gold, Shopping Spree dark
     *       purple); the suffix {@code " - X.Xs"} is green with 0.1 s precision
     *       (rounded up, so an active buff never shows 0.0s).</li>
     *   <li>Number: the <b>longest still-active</b> power-up's remaining time
     *       (the maximum / latest expiry). Per the user's 2026-12-20
     *       clarification — "激活道具上方的时间会优先展示最长的" — the single
     *       shared countdown shows how long the longest-running active buff
     *       still lasts, so it does not jump down when a shorter buff (Insta
     *       Kill, 10 s) runs alongside Double Gold (30 s) / Shopping Spree
     *       (20 s).</li>
     *   <li>Bar: PINK with overlay PROGRESS (matches the screenshot). Progress =
     *       that longest remaining / the same power-up's full duration, clamped
     *       to 0..1, so the bar drains together with the displayed number until
     *       the longest buff ends.</li>
     * </ul>
     *
     * <p>Instant power-ups (Max Ammo / Carpenter / Bonus Gold) never create a
     * bar. When nothing timed is active the bar is hidden and its map entry
     * removed.</p>
     */

    /** Merged-bar content for one player at a moment in time. */
    public record PowerUpBarView(List<PowerUpType> active, Component title, float progress) {
    }

    /**
     * Pure snapshot of the merged power-up bossbar for {@code session} at
     * {@code now} — the active timed types, the merged title and the progress
     * — or {@code null} when no timed power-up is active. No Bukkit calls, so
     * {@code RuntimeSelfTest} can assert exactly what the HUD renders.
     */
    public static PowerUpBarView powerUpBarView(final GameSession session, final long now) {
        return powerUpBarView(TextLang.EN, session, now);
    }

    /**
     * task-49: localised snapshot of the merged power-up bossbar. The legacy
     * two-argument overload stays the exact English self-test contract.
     */
    public static PowerUpBarView powerUpBarView(final String lang, final GameSession session,
                                                final long now) {
        if (session == null) {
            return null;
        }
        final List<PowerUpType> active = new ArrayList<>();
        long longestRemaining = Long.MIN_VALUE;
        PowerUpType longest = null;
        for (final PowerUpType type : PowerUpType.values()) {
            if (!type.isTimed()) {
                continue;
            }
            final long remaining = session.getPowerUpRemainingMillis(type, now);
            if (remaining <= 0L) {
                continue;
            }
            active.add(type);
            if (remaining > longestRemaining) {
                longestRemaining = remaining;
                longest = type;
            }
        }
        if (longest == null) {
            return null;
        }
        final float progress = Math.max(0.0f, Math.min(1.0f,
                (float) ((double) longestRemaining / (double) longest.getDurationMillis())));
        return new PowerUpBarView(List.copyOf(active), powerUpBarTitle(lang, active, longestRemaining),
                progress);
    }

    /**
     * Builds the merged title: names in fixed ascending display-name order
     * (Double Gold, Insta Kill, Shopping Spree), each in its theme colour,
     * followed by {@code " - X.Xs"} in green. Duplicate/null/non-timed entries
     * are ignored.
     */
    public static Component powerUpBarTitle(final List<PowerUpType> active, final long displayRemainingMillis) {
        return powerUpBarTitle(TextLang.EN, active, displayRemainingMillis);
    }

    /**
     * task-49: localised merged title. Order/theme colours are unchanged; the
     * EN output equals the legacy two-argument overload byte for byte, while
     * ZH renders localised names and a {@code 秒} suffix.
     */
    public static Component powerUpBarTitle(final String lang, final List<PowerUpType> active,
                                            final long displayRemainingMillis) {
        final List<PowerUpType> ordered = new ArrayList<>();
        if (active != null) {
            for (final PowerUpType type : active) {
                if (type != null && type.isTimed() && !ordered.contains(type)) {
                    ordered.add(type);
                }
            }
        }
        ordered.sort(Comparator.comparing(PowerUpType::getDisplayName));
        Component title = Component.empty();
        for (int i = 0; i < ordered.size(); i++) {
            if (i > 0) {
                title = title.append(Component.text(", "));
            }
            final PowerUpType type = ordered.get(i);
            title = title.append(Component.text(TextNames.powerUp(type, lang), powerUpBarNameColor(type)));
        }
        return title.append(Component.text(" - " + formatPowerUpSeconds(displayRemainingMillis)
                        + (TextLang.isChinese(lang) ? "秒" : "s"),
                NamedTextColor.GREEN));
    }

    /** Theme colour of a timed power-up name inside the merged bossbar title. */
    private static NamedTextColor powerUpBarNameColor(final PowerUpType type) {
        return switch (type) {
            case INSTA_KILL -> NamedTextColor.RED;
            case DOUBLE_GOLD -> NamedTextColor.GOLD;
            case SHOPPING_SPREE -> NamedTextColor.DARK_PURPLE;
            default -> NamedTextColor.WHITE;
        };
    }

    /**
     * Remaining seconds for the merged title at 0.1 s precision, rounded
     * <b>up</b> so an active buff never displays 0.0s: 6600 ms → "6.6",
     * 6543 ms → "6.6", 6601 ms → "6.7", 10000 ms → "10.0".
     */
    public static String formatPowerUpSeconds(final long remainingMillis) {
        if (remainingMillis <= 0L) {
            return "0.0";
        }
        final long tenths = (remainingMillis + 99L) / 100L;
        return (tenths / 10L) + "." + (tenths % 10L);
    }

    /**
     * Updates one player's single merged power-up bossbar. The {@link BossBar}
     * is created once and reused for the session; only the name (when the
     * 0.1 s text changes) and the progress are touched, and the bar is
     * hidden/removed as soon as no timed power-up is active.
     */
    private void updatePowerUpBar(final Player player, final GameSession session, final long now) {
        final PowerUpBarView view = powerUpBarView(LocalizedText.lang(player), session, now);
        final UUID id = player.getUniqueId();
        final PowerUpBarState state = powerUpBars.get(id);
        if (view == null) {
            if (state != null) {
                player.hideBossBar(state.bar);
                powerUpBars.remove(id);
            }
            return;
        }
        if (state == null) {
            final BossBar bar = BossBar.bossBar(view.title(), view.progress(),
                    BossBar.Color.PINK, BossBar.Overlay.PROGRESS);
            final PowerUpBarState created = new PowerUpBarState(bar);
            created.lastTitle = view.title();
            created.lastProgress = view.progress();
            powerUpBars.put(id, created);
            player.showBossBar(bar);
            return;
        }
        if (!view.title().equals(state.lastTitle)) {
            state.bar.name(view.title());
            state.lastTitle = view.title();
        }
        if (Float.compare(view.progress(), state.lastProgress) != 0) {
            state.bar.progress(view.progress());
            state.lastProgress = view.progress();
        }
    }

    /**
     * Title of the COUNTDOWN waiting-lobby bossbar, in the player's client
     * language (2026-12-20 English + Simplified-Chinese screenshots). The
     * MC.HYPIXEL.NET server address was removed on the user's second
     * correction ("服务器信息" = Hypixel address):
     * <ul>
     *   <li>en — {@code Playing ZOMBIES}: {@code Playing } gold,
     *       {@code ZOMBIES} gold + bold;</li>
     *   <li>zh — {@code 体验僵尸末日}: {@code 体验} gold, {@code 僵尸末日}
     *       white.</li>
     * </ul>
     * The bar itself is PINK / overlay PROGRESS / progress 1.0 in both.
     */
    public static Component introBossBarTitle(final String language) {
        // Legacy API (tests / callers without a map): the AA profile, whose
        // bossbar strings are identical to the historical literals.
        return introBossBarTitle(MapIntroProfile.alienArcadium(), language);
    }

    /**
     * Rules-aware form of {@link #introBossBarTitle(String)}: the plain text
     * comes from {@code intro.bossBarText(language)} and keeps the captured
     * styling — en: gold {@code Playing } + gold-bold {@code ZOMBIES}; zh:
     * gold {@code 体验} + white {@code 僵尸末日}. AA and Standard30 share the
     * same generic bossbar words today, so the AA output is byte-identical to
     * the old literals.
     */
    public static Component introBossBarTitle(final MapIntroProfile intro, final String language) {
        final MapIntroProfile profile = intro == null ? MapIntroProfile.alienArcadium() : intro;
        final String text = profile.bossBarText(language);
        if (GameIntroText.isChinese(language)) {
            final String prefix = "体验";
            if (text.startsWith(prefix)) {
                return Component.text(prefix, NamedTextColor.GOLD)
                        .append(Component.text(text.substring(prefix.length()), NamedTextColor.WHITE));
            }
            return Component.text(text, NamedTextColor.WHITE);
        }
        final String prefix = "Playing ";
        if (text.startsWith(prefix)) {
            return Component.text(prefix, NamedTextColor.GOLD)
                    .append(Component.text(text.substring(prefix.length()), NamedTextColor.GOLD)
                            .decorate(TextDecoration.BOLD));
        }
        return Component.text(text, NamedTextColor.GOLD);
    }

    /**
     * Shows / hides one player's PINK waiting-lobby bossbar. The bar is created
     * once when the COUNTDOWN intro starts and reused for the whole countdown;
     * leaving COUNTDOWN (RUNNING / cleanup / quit) hides and forgets it. The
     * title follows the player's own client language ({@link Player#locale()}),
     * and is re-rendered only if that language changes mid-countdown.
     */
    private void updateIntroBar(final Player player, final boolean show) {
        final UUID id = player.getUniqueId();
        final IntroBarState existing = introBars.get(id);
        if (!show) {
            if (existing != null) {
                player.hideBossBar(existing.bar);
                introBars.remove(id);
            }
            return;
        }
        final String language = GameIntroText.languageFor(player.locale());
        final MapIntroProfile intro = currentMapRules().intro();
        if (existing == null) {
            final BossBar bar = BossBar.bossBar(introBossBarTitle(intro, language), 1.0f,
                    BossBar.Color.PINK, BossBar.Overlay.PROGRESS);
            introBars.put(id, new IntroBarState(bar, language));
            player.showBossBar(bar);
        } else if (!language.equals(existing.language)) {
            existing.bar.name(introBossBarTitle(intro, language));
            existing.language = language;
        }
    }

    /**
     * Hides one player's intro bossbar (quit) — called from
     * {@link #clearPowerUpBars(UUID)} so the existing quit hook covers both bars.
     */
    private void clearIntroBar(final UUID playerId) {
        final IntroBarState state = introBars.remove(playerId);
        if (state == null) {
            return;
        }
        final Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            player.hideBossBar(state.bar);
        }
    }

    /** Hides every waiting-lobby intro bossbar (COUNTDOWN → RUNNING, cleanup, shutdown). */
    protected void clearIntroBars() {
        for (final Map.Entry<UUID, IntroBarState> entry : introBars.entrySet()) {
            final Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) {
                player.hideBossBar(entry.getValue().bar);
            }
        }
        introBars.clear();
    }

    /**
     * Lightweight 2-tick refresh for the merged power-up bossbars so the
     * countdown shows 0.1 s precision (the main HUD task runs every 10 ticks =
     * 0.5 s). It never rebuilds a bar: {@link #updatePowerUpBar} reuses the
     * cached {@link BossBar} and only updates name/progress or hides it.
     */
    protected void tickPowerUpBars() {
        if (session == null || cleaningUp) {
            return;
        }
        final long now = System.currentTimeMillis();
        for (final GamePlayer gp : session.getPlayers()) {
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline()) {
                continue;
            }
            updatePowerUpBar(player, session, now);
        }
    }

    /**
     * Hides every power-up bossbar and every waiting-lobby intro bossbar, and
     * cancels the 2-tick refresh task (session cleanup / shutdown).
     */
    protected void clearPowerUpBars() {
        cancelTask(powerUpBarTask);
        powerUpBarTask = null;
        for (final Map.Entry<UUID, PowerUpBarState> entry : powerUpBars.entrySet()) {
            final Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null) {
                continue;
            }
            player.hideBossBar(entry.getValue().bar);
        }
        powerUpBars.clear();
        // The waiting-lobby intro bar uses the same cleanup hooks (quit /
        // abortSetup / cleanupSession / shutdown) so it can never leak.
        clearIntroBars();
    }

    /**
     * Hides one player's power-up bossbar and waiting-lobby intro bossbar and
     * drops their cached state (quit during a session).
     */
    protected void clearPowerUpBars(final UUID playerId) {
        clearIntroBar(playerId);
        final PowerUpBarState state = powerUpBars.remove(playerId);
        if (state == null) {
            return;
        }
        final Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return;
        }
        player.hideBossBar(state.bar);
    }

    /** Original scoreboard prints comma-separated gold ("5,207"). */
    private static String formatGold(final long gold) {
        return String.format(Locale.ROOT, "%,d", gold);
    }

    /** Elapsed game time as MM:SS for the original "Time:" row. */
    private static String formatClock(final long millis) {
        final long totalSeconds = Math.max(0L, millis) / 1000L;
        return String.format(Locale.ROOT, "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L);
    }

    /** Sidebar labels: EZ / Normal / RIP. */
    public static String difficultyLabel(final GameDifficulty difficulty, final boolean zh) {
        final GameDifficulty value = difficulty == null ? GameDifficulty.EZ : difficulty;
        return switch (value) {
            case EZ -> zh ? "EZ 模式" : "EZ";
            case NORMAL -> zh ? "普通模式" : "Normal";
            case RIP -> "RIP";
        };
    }

    /**
     * Vanilla XP bar as the gun ammo / cooldown display (original-server style):
     * <ul>
     *   <li>XP level = the held firearm's total remaining ammo (magazine + reserve);</li>
     *   <li>XP progress = shoot cooldown: 0% at the moment of firing, rising to
     *       99.98% just before ready; once the cooldown is over it rests at
     *       99.99% (never an empty bar).</li>
     * </ul>
     * Melee, skills, empty slots, downed players and non-RUNNING phases show
     * level 0 / progress 0. Called every tick for the held weapon so the bar
     * animates smoothly, and from updateHud for state changes.
     */
    protected void updateXpBar(final Player player, final GamePlayer gp, final long now) {
        final WeaponType held = weaponItems.weaponOf(player.getInventory().getItemInMainHand());
        final boolean firearm = held != null && held.isFirearm();
        if (session == null || gp.isDowned() || session.getPhase() != GamePhase.RUNNING || !firearm) {
            if (player.getLevel() != 0) {
                player.setLevel(0);
            }
            if (player.getExp() != 0.0f) {
                player.setExp(0.0f);
            }
            return;
        }
        final WeaponState state = gp.getWeapon(held);
        if (state == null) {
            return;
        }
        // Original server shows the gun's TOTAL remaining ammo on the XP level
        // (magazine + reserve), not just the magazine count.
        final int level = Math.max(0, state.getAmmoInMagazine() + state.getReserveAmmo());
        final long interval = Math.max(1L, gp.getFireIntervalMillis(held));
        final long next = state.getNextFireAtMillis();
        final float progress;
        if (next == Long.MIN_VALUE || now >= next) {
            // Cooldown finished: 99.99%, not an empty bar.
            progress = 0.9999f;
        } else {
            final double elapsedRatio = WeaponCooldownRules.progress(now, next, interval);
            progress = (float) Math.max(0.0, Math.min(0.9998, elapsedRatio * 0.9998));
        }
        if (player.getLevel() != level) {
            player.setLevel(level);
        }
        if (Math.abs(player.getExp() - progress) > 0.00005f) {
            player.setExp(progress);
        }
    }

    /**
     * Keeps the passive perk effects in sync with the pure {@link GamePlayer}
     * state. Called at the start of each RUNNING tick and right after a perk
     * purchase. Quick Fire is applied in {@link #handleFire} via
     * {@link GamePlayer#getFireIntervalMillis(WeaponType)}; Frozen Bullets is
     * applied on hit; Quick Revive is exposed by
     * {@link GamePlayer#getReviveDurationMillis()}.
     */
    protected void syncPerkEffects(final Player player, final GamePlayer gp) {
        if (gp.hasPerk(PerkType.SPEED)) {
            final PotionEffect current = player.getPotionEffect(PotionEffectType.SPEED);
            if (current == null || current.getDuration() != PotionEffect.INFINITE_DURATION
                    || current.getAmplifier() != 0) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,
                        PotionEffect.INFINITE_DURATION, 0, false, false, true));
            }
        } else {
            final PotionEffect current = player.getPotionEffect(PotionEffectType.SPEED);
            if (current != null && current.getDuration() == PotionEffect.INFINITE_DURATION) {
                player.removePotionEffect(PotionEffectType.SPEED);
            }
        }
        final AttributeInstance maxHealthAttribute = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealthAttribute != null) {
            final double target = gp.getMaxHealth();
            final double oldBase = maxHealthAttribute.getBaseValue();
            if (Math.abs(oldBase - target) > 0.0001) {
                maxHealthAttribute.setBaseValue(target);
                if (target > oldBase) {
                    player.setHealth(Math.min(target, player.getHealth() + (target - oldBase)));
                } else if (player.getHealth() > target) {
                    player.setHealth(target);
                }
            }
        }
        renderHotbarPlaceholders(player, gp);
    }

    /**
     * Keeps the original hotbar layout (2026-12-19 feedback): the first empty
     * gun slot shows the captured "Gun #2" placeholder, the remaining empty gun
     * slots stay air, and the three Perk display slots show owned perk icons
     * (in acquisition order) or the "Perk #1-3" placeholders. A bought gun /
     * perk naturally replaces its placeholder. The equipped skill's stack count
     * mirrors its remaining cooldown seconds (2026-12-20 14:0x feedback).
     */
    protected void renderHotbarPlaceholders(final Player player, final GamePlayer gp) {
        // COUNTDOWN uses the separate pre-game layout (Guide + Pistol 10/999 +
        // centre Settings) and deliberately has no in-game slot placeholders.
        if (session != null && session.getPhase() == GamePhase.COUNTDOWN) {
            return;
        }
        // task-49: placeholders / perk icons belong to this player's hotbar only,
        // so they render in that player's own client language.
        final String language = LocalizedText.lang(player);
        // Every empty gun slot shows "Gun #N": AA has three gun slots from the
        // start (Pistol + Gun #2 + Gun #3 placeholders until bought). R2-04:
        // the active rules' HotbarPolicy bounds the loop — Standard30 has two
        // gun slots until the Extra Weapon perk exists (hasExtraWeapon=false),
        // so index 3 is never touched; AA still loops 1..3 unchanged.
        final int lastGunSlot = HotbarLayout.lastGunSlot(currentMapRules(), false);
        for (int slot = HotbarLayout.FIRST_GUN_SLOT; slot <= lastGunSlot; slot++) {
            final ItemStack current = player.getInventory().getItem(slot);
            if (weaponItems.weaponOf(current) != null) {
                continue;
            }
            final ItemStack desired = HotbarPlaceholders.gunSlot(slot, language);
            if (!desired.equals(current)) {
                player.getInventory().setItem(slot, desired);
            }
        }
        // Skill slot: keep the equipped skill, otherwise the gray-dye placeholder.
        // 2026-12-20 14:0x user feedback ("技能倒计时会以技能物品堆叠慢慢减少的形式
        // 呈现"): the equipped skill's stack count is the remaining cooldown in
        // whole seconds (ceil, 1..64); once ready it returns to 1.
        final ItemStack skillItem = player.getInventory().getItem(HotbarLayout.SKILL_SLOT);
        final SkillType itemSkill = skillItems.skillOf(skillItem);
        final SkillType equippedSkill = gp.getSkill();
        if (equippedSkill != null && itemSkill == equippedSkill) {
            final int stackAmount = SkillItemFactory.cooldownStackAmount(
                    gp.getSkillCooldownRemainingMillis(System.currentTimeMillis()));
            if (skillItem.getAmount() != stackAmount) {
                // clone() deep-copies the ItemMeta (customName/lore/PDC); only
                // the amount field is changed, then the slot is replaced.
                final ItemStack updated = skillItem.clone();
                updated.setAmount(stackAmount);
                player.getInventory().setItem(HotbarLayout.SKILL_SLOT, updated);
            }
        } else if (itemSkill == null) {
            final ItemStack desiredSkill = HotbarPlaceholders.skillSlot(language);
            if (!desiredSkill.equals(skillItem)) {
                player.getInventory().setItem(HotbarLayout.SKILL_SLOT, desiredSkill);
            }
        }
        final List<PerkType> owned = new ArrayList<>();
        for (final PerkType perk : PerkType.values()) {
            if (gp.hasPerk(perk)) {
                owned.add(perk);
            }
        }
        for (int i = 0; i < HotbarLayout.PERK_DISPLAY_SLOT_COUNT; i++) {
            final int slot = HotbarLayout.FIRST_PERK_SLOT + i;
            final ItemStack desired = i < owned.size()
                    ? HotbarPlaceholders.perkIcon(owned.get(i), language)
                    : HotbarPlaceholders.perkSlot(i + 1, language);
            if (!desired.equals(player.getInventory().getItem(slot))) {
                player.getInventory().setItem(slot, desired);
            }
        }
    }
}
