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
 * P5 (R5-03): merged power-up bossbars and the waiting-lobby intro bossbar,
 * extracted from {@code HudService}. Package-private; HudService delegates the
 * public API and keeps the HUD tick ordering.
 */
final class BossBarService {

    private final HudHost host;

    BossBarService(final HudHost host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }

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
    private BukkitTask powerUpBarTask;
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

    private MapRules currentMapRules() {
        return host.mapRules();
    }

    void updatePowerUpBar(final Player player, final GameSession session, final long now) {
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
     * Shows / hides one player's PINK waiting-lobby bossbar. The bar is created
     * once when the COUNTDOWN intro starts and reused for the whole countdown;
     * leaving COUNTDOWN (RUNNING / cleanup / quit) hides and forgets it. The
     * title follows the player's own client language ({@link Player#locale()}),
     * and is re-rendered only if that language changes mid-countdown.
     */
    void updateIntroBar(final Player player, final boolean show) {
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
    public void clearIntroBars() {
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
    public void tickPowerUpBars() {
        final GameSession session = host.session();
        if (session == null || host.cleaningUp()) {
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
    public void clearPowerUpBars() {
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
    public void clearPowerUpBars(final UUID playerId) {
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

    /**
     * Starts the 2-tick merged power-up bossbar refresh. Replaces the former
     * {@code GameManager.startHudTask()} direct assignment of the inherited
     * {@code powerUpBarTask} field.
     */
    public void startPowerUpBarTask() {
        cancelTask(powerUpBarTask);
        powerUpBarTask = Bukkit.getScheduler().runTaskTimer(host.plugin(), this::tickPowerUpBars, 2L, 2L);
    }

    /**
     * Cancels the 2-tick merged power-up bossbar refresh. Replaces the former
     * {@code ZombieManager} cleanup direct field reset.
     */
    public void cancelPowerUpBarTask() {
        cancelTask(powerUpBarTask);
        powerUpBarTask = null;
    }

    private static void cancelTask(final BukkitTask task) {
        if (task != null) {
            try {
                task.cancel();
            } catch (final RuntimeException ignored) {
                // already cancelled
            }
        }
    }
}
