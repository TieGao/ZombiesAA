package io.github.zombiesaa.runtime.hud;

import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameIntroText;
import io.github.zombiesaa.core.session.MapDifficultyRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.components.SkillItemFactory;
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
import io.github.zombiesaa.map.AARegions;

import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.hud.HudManager.PowerUpBarView;
import io.github.zombiesaa.runtime.hud.PlayerHud;
import io.github.zombiesaa.hud.SidebarPlayerStatus;
import static io.github.zombiesaa.hud.HudManager.difficultyLabel;
import static io.github.zombiesaa.hud.HudManager.introBossBarTitle;
import static io.github.zombiesaa.hud.HudManager.lockHunger;
import static io.github.zombiesaa.hud.HudManager.powerUpBarView;
import static io.github.zombiesaa.hud.HudManager.reloadingActionBar;
import static io.github.zombiesaa.hud.HudManager.tabNameComponent;

/**
 * P5 (R5-03): the per-player sidebar renderer extracted from {@code HudService}.
 * Package-private implementation detail; {@code HudService} remains the only
 * public HUD entry point and owns the ordering of the HUD tick.
 */
final class SidebarService {

    private final HudHost host;

    SidebarService(final HudHost host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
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

    private MapRules currentMapRules() {
        return host.mapRules();
    }

    void updateSidebar(final Player player, final GamePlayer gp, final PlayerHud hud,
                       final GameSession session, final MapDefinition activeMap,
                       final List<GamePlayer> players, final int countdownLeft,
                       final boolean roundTransitionPending, final int wavesSpawned,
                       final int wavesTotal, final long now) {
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
        final boolean highlightCompanionTiers = session.getGameplayOptions()
                .isEnabled(io.github.zombiesaa.core.session.GameplayOption.SIDEBAR_COMPANION_TIER_HIGHLIGHT);
        final String rowLabel = formatSidebarPlayerLabel(hud.board(), row.getName(), highlightCompanionTiers);
        if (status != null) {
            lines.add(rowLabel + ": " + status);
        } else {
            lines.add(rowLabel + ": \u00a76" + formatGold(row.getGold()));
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
    }

    /** Highlights AI companion tier badges on the right-hand sidebar while leaving human rows unchanged. */
    private static String formatSidebarPlayerLabel(final org.bukkit.scoreboard.Scoreboard board,
                                                   final String name, final boolean highlightCompanionTiers) {
        if (name == null) {
            return "\u00a7f";
        }
        org.bukkit.scoreboard.Team team = board != null ? board.getEntryTeam(name) : null;
        if (team == null && Bukkit.getScoreboardManager() != null) {
            team = Bukkit.getScoreboardManager().getMainScoreboard().getEntryTeam(name);
        }
        if (team != null && highlightCompanionTiers) {
            switch (team.getName()) {
                case "zc_tier_extreme":
                    return "\u00a74\u00a7l[\u2163]\u00a7r\u00a7c " + name + "\u00a7f";
                case "zc_tier_high":
                    return "\u00a75[\u2162]\u00a7d " + name + "\u00a7f";
                case "zc_tier_mid":
                    return "\u00a79[\u2161]\u00a7b " + name + "\u00a7f";
                case "zc_tier_low":
                    return "\u00a78[\u2160]\u00a77 " + name + "\u00a7f";
                default:
                    break;
            }
        }
        if (team != null && team.hasColor()) {
            return team.getColor().toString() + name;
        }
        return "\u00a7f" + name;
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
}
