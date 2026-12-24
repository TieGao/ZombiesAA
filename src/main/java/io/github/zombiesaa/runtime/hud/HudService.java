package io.github.zombiesaa.runtime.hud;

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
import io.github.zombiesaa.game.TextNames;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.game.PlayerSnapshot;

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
import io.github.zombiesaa.map.AARegions;

import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.hud.HudManager.PowerUpBarView;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.hud.SidebarPlayerStatus;
import static io.github.zombiesaa.hud.HudManager.difficultyLabel;
import static io.github.zombiesaa.hud.HudManager.introBossBarTitle;
import static io.github.zombiesaa.hud.HudManager.lockHunger;
import static io.github.zombiesaa.hud.HudManager.powerUpBarView;
import static io.github.zombiesaa.hud.HudManager.reloadingActionBar;
import static io.github.zombiesaa.hud.HudManager.tabNameComponent;

/**
 * HUD service (R4-01; slimmed in P5/R5-03): the sole public HUD entry point.
 *
 * <p>Rendering responsibilities now live in four package-private collaborators:
 * {@link SidebarService}, {@link BossBarService}, {@link TabNameService} and
 * {@link PlayerStatusHudService}. This class keeps the shared HUD tick
 * ordering, the reload-indicator/actionbar bookkeeping and the public facade.
 * It still reads the one live runtime only through {@link HudHost}.</p>
 */
public final class HudService {

    /** Port to the one live runtime (GameManager). All HUD state is owned by the HUD services. */
    private final HudHost host;

    private final SidebarService sidebar;
    private final BossBarService bossBars;
    private final TabNameService tabNames;
    private final PlayerStatusHudService playerStatus;

    public HudService(final HudHost host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
        this.sidebar = new SidebarService(host);
        this.bossBars = new BossBarService(host);
        this.tabNames = new TabNameService(host);
        this.playerStatus = new PlayerStatusHudService(host);
    }

    /**
     * 2026-12-20 task-50: participants whose actionbar is currently owned by
     * the persistent red bold {@code RELOADING} indicator (holding a gun that
     * is reloading). A player leaves the set on reload completion, on switching
     * to a gun that is not reloading, and when going down.
     */
    private final Set<UUID> reloadingIndicatorPlayers = new HashSet<>();
    /** Session the reload-indicator bookkeeping belongs to; a new session resets it. */
    private GameSession reloadIndicatorSession;

    /** Live rules of the active map (same value as the former inherited currentMapRules()). */
    private MapRules currentMapRules() {
        return host.mapRules();
    }

    public void updateHud() {
        final GameSession session = host.session();
        final MapDefinition activeMap = host.activeMap();
        final int countdownLeft = host.countdownLeft();
        final boolean roundTransitionPending = host.roundTransitionPending();
        final int wavesSpawned = host.wavesSpawned();
        final int wavesTotal = host.wavesTotal();
        final WeaponItemFactory weaponItems = host.weaponItems();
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
            PlayerHud hud = host.hud(gp.getUuid());
            if (hud == null) {
                hud = new PlayerHud(player, currentMapRules().intro());
                host.putHud(gp.getUuid(), hud);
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
            final boolean introPhase = session.getPhase() == GamePhase.COUNTDOWN;
            sidebar.updateSidebar(player, gp, hud, session, activeMap, players,
                    countdownLeft, roundTransitionPending, wavesSpawned, wavesTotal, now);
            bossBars.updateIntroBar(player, introPhase);
            bossBars.updatePowerUpBar(player, session, now);
            playerStatus.updateXpBar(player, gp, now);
            // Transient actionbar feedback (reload, purchases, errors) is held
            // for actionBarUntil; once that expires clear the bar. The periodic
            // gun/ammo text was removed: magazine ammo and the shoot cooldown
            // now live on the vanilla XP bar (level = magazine, progress = cd),
            // and hit gold is a chat message.
            final Long until = host.actionBarUntil(gp.getUuid());
            if (until != null && now >= until) {
                host.clearActionBarUntil(gp.getUuid());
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
            final Long feedbackUntil = host.actionBarUntil(gp.getUuid());
            final boolean feedbackHold = feedbackUntil != null && feedbackUntil > now;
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
        tabNames.updateTabNames();
    }
    /**
     * Whether the map layer currently shows a persistent interaction prompt
     * (right-click / sneak hint) in this player's actionbar.
     */
    private boolean hasInteractionHint(final UUID playerId) {
        return host.hudInteractionHint(playerId);
    }

    // ------------------------------------------------ public facade (unchanged)

    /** Rewrites Tab rows for the current session; delegates to the Tab collaborator. */
    public void updateTabNames() {
        tabNames.updateTabNames();
    }

    /** Restores plain Tab names; delegates to the Tab collaborator. */
    public void restoreTabNames() {
        tabNames.restoreTabNames();
    }

    /** Vanilla XP bar ammo/cooldown display; delegates to the player-status collaborator. */
    public void updateXpBar(final Player player, final GamePlayer gp, final long now) {
        playerStatus.updateXpBar(player, gp, now);
    }

    /** Keeps passive perk effects in sync; delegates to the player-status collaborator. */
    public void syncPerkEffects(final Player player, final GamePlayer gp) {
        playerStatus.syncPerkEffects(player, gp);
    }

    /** Keeps hotbar placeholders/perk icons in sync; delegates to the player-status collaborator. */
    public void renderHotbarPlaceholders(final Player player, final GamePlayer gp) {
        playerStatus.renderHotbarPlaceholders(player, gp);
    }

    /** 2-tick power-up bossbar refresh; delegates to the bossbar collaborator. */
    public void tickPowerUpBars() {
        bossBars.tickPowerUpBars();
    }

    /** Hides all power-up and intro bossbars and cancels the refresh task. */
    public void clearPowerUpBars() {
        bossBars.clearPowerUpBars();
    }

    /** Hides one player's power-up and intro bossbars (quit). */
    public void clearPowerUpBars(final UUID playerId) {
        bossBars.clearPowerUpBars(playerId);
    }

    /** Hides every waiting-lobby intro bossbar. */
    public void clearIntroBars() {
        bossBars.clearIntroBars();
    }

    /** Starts the 2-tick merged power-up bossbar refresh. */
    public void startPowerUpBarTask() {
        bossBars.startPowerUpBarTask();
    }

    /** Cancels the 2-tick merged power-up bossbar refresh. */
    public void cancelPowerUpBarTask() {
        bossBars.cancelPowerUpBarTask();
    }
}
