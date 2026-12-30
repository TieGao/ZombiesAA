package io.github.zombiesaa.runtime.hud;

import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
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
import io.github.zombiesaa.hud.SidebarPlayerStatus;
import static io.github.zombiesaa.hud.HudManager.difficultyLabel;
import static io.github.zombiesaa.hud.HudManager.introBossBarTitle;
import static io.github.zombiesaa.hud.HudManager.lockHunger;
import static io.github.zombiesaa.hud.HudManager.powerUpBarView;
import static io.github.zombiesaa.hud.HudManager.reloadingActionBar;
import static io.github.zombiesaa.hud.HudManager.tabNameComponent;

/**
 * P5 (R5-03): Tab kill-count names extracted from {@code HudService}.
 * Package-private; HudService delegates the two public operations.
 */
final class TabNameService {

    private final HudHost host;

    TabNameService(final HudHost host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }

    /**
     * UUIDs of participants whose {@code player.playerListName} this HUD has
     * rewritten for the current session (task-42). Only these are restored on
     * cleanup, so a non-participant's Tab name is never touched.
     */
    private final Set<UUID> tabNameUsers = new LinkedHashSet<>();

    /** Plain Tab row (no kill count) used for GAME_OVER / restored participants. */
    private static Component plainTabName(final String name) {
        return plainTabName(name, null);
    }

    private static Component plainTabName(final String name, final NamedTextColor color) {
        return Component.text(name == null ? "" : name,
                color == null ? NamedTextColor.WHITE : color);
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
    public void updateTabNames() {
        final GameSession session = host.session();
        if (session == null) {
            return;
        }
        final boolean showKills = session.getPhase() != GamePhase.GAME_OVER;
        for (final GamePlayer gp : session.getPlayers()) {
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline()) {
                continue;
            }
            final NamedTextColor teamColor = activeTeamColor(player);
            Component desired = showKills
                    ? tabNameComponent(gp.getName(), gp.getKills(), teamColor)
                    : plainTabName(player.getName(), teamColor);
            final Component teamPrefix = activeTeamPrefix(player);
            if (teamPrefix != null && !Component.empty().equals(teamPrefix)) {
                desired = teamPrefix.append(desired);
            }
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
    public void restoreTabNames() {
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

    private static Component activeTeamPrefix(final Player player) {
        if (player == null) {
            return null;
        }
        final String name = player.getName();
        final org.bukkit.scoreboard.Scoreboard playerBoard = player.getScoreboard();
        if (playerBoard != null) {
            final org.bukkit.scoreboard.Team team = playerBoard.getEntryTeam(name);
            if (team != null && team.prefix() != null && !Component.empty().equals(team.prefix())) {
                return team.prefix();
            }
        }
        if (Bukkit.getScoreboardManager() != null) {
            final org.bukkit.scoreboard.Team mainTeam =
                    Bukkit.getScoreboardManager().getMainScoreboard().getEntryTeam(name);
            if (mainTeam != null && mainTeam.prefix() != null && !Component.empty().equals(mainTeam.prefix())) {
                return mainTeam.prefix();
            }
        }
        return null;
    }

    /**
     * Reads the rank/team colour from the player's current scoreboard team.
     * ArcadeCore mirrors a per-player rank team onto every game HUD board and
     * sets its colour from the player's Rank; AI companion bots have no such
     * team and therefore keep their existing Tab formatting.
     */
    private static NamedTextColor activeTeamColor(final Player player) {
        if (player == null) {
            return null;
        }
        final String name = player.getName();
        final org.bukkit.scoreboard.Scoreboard playerBoard = player.getScoreboard();
        if (playerBoard != null) {
            final org.bukkit.scoreboard.Team team = playerBoard.getEntryTeam(name);
            if (team != null && team.hasColor() && team.color() instanceof NamedTextColor color) {
                return color;
            }
        }
        if (Bukkit.getScoreboardManager() != null) {
            final org.bukkit.scoreboard.Team mainTeam =
                    Bukkit.getScoreboardManager().getMainScoreboard().getEntryTeam(name);
            if (mainTeam != null && mainTeam.hasColor()
                    && mainTeam.color() instanceof NamedTextColor color) {
                return color;
            }
        }
        return null;
    }
}
