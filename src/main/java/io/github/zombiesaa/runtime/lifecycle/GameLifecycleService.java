package io.github.zombiesaa.runtime.lifecycle;
import io.github.zombiesaa.runtime.PracticeDummyManager;
import io.github.zombiesaa.runtime.LoadoutProtectionListener;
import io.github.zombiesaa.runtime.GameSettingsMenu;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.core.session.GameplayPreset;
import io.github.zombiesaa.core.session.GameplayOption;

import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.runtime.admin.AdminDebugHost;
import io.github.zombiesaa.runtime.admin.AdminDebugService;
import io.github.zombiesaa.core.session.GameDifficulty;
import org.bukkit.plugin.Plugin;
import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.core.content.SkillType;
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
 * R4-06 session lifecycle facade (slimmed in P5/R5-04): the single public
 * entry point for start/stop/shutdown, countdown and round transitions,
 * /rejoin and /forcejoin, lobby helpers and status. Rendering/timing work is
 * delegated to three package-private collaborators:
 * {@link GameJoinService}, {@link GameRoundService} and {@link GameSessionService}.
 * The facade still owns the three menu/listener resources and reads/writes
 * shared runtime state only through the single {@link GameLifecycleState}.
 */
public final class GameLifecycleService {

    private final GameManager host;
    private final GameLifecycleState state;

    private final GameSettingsMenu settingsMenu;
    private final LoadoutProtectionListener loadoutProtection;
    private final PracticeDummyManager practiceDummies;
    private final GameJoinService joins;
    private final GameRoundService rounds;
    private final GameSessionService sessionService;
    private final GameSaveService saveService;

    public GameLifecycleService(final GameManager host, final GameLifecycleState state) {
        this.host = java.util.Objects.requireNonNull(host, "host");
        this.state = java.util.Objects.requireNonNull(state, "state");
        this.settingsMenu = new GameSettingsMenu(host, host.plugin());
        this.loadoutProtection = new LoadoutProtectionListener(host, host.weaponItems(), host.skillItems(), settingsMenu);
        this.practiceDummies = new PracticeDummyManager(host, host.plugin());
        this.joins = new GameJoinService(host, state, settingsMenu, this::cleanupSession);
        this.rounds = new GameRoundService(host, state, settingsMenu, practiceDummies,
                joins::cancelLobbyReturnTasks, host::applySessionWorldDifficulty);
        this.sessionService = new GameSessionService(host, state, settingsMenu, practiceDummies, joins, rounds);
        this.saveService = new GameSaveService(host, state, joins, rounds, sessionService);
    }

    public GameSettingsMenu settingsMenu() { return settingsMenu; }
    public LoadoutProtectionListener loadoutProtection() { return loadoutProtection; }
    public PracticeDummyManager practiceDummies() { return practiceDummies; }
    public UUID difficultyLeaderId() { return joins.difficultyLeaderId(); }
    public int initialPartySize() { return joins.initialPartySize(); }

    public void applySessionWorldDifficulty() { sessionService.applySessionWorldDifficulty(); }
    public boolean canChooseDifficulty(final Player player, final GameDifficulty target) { return joins.canChooseDifficulty(player, target); }
    public boolean toggleGuideHidden(final Player player) { return joins.toggleGuideHidden(player); }
    public boolean tryUseLobbyBed(final PlayerInteractEvent event) { return joins.tryUseLobbyBed(event); }
    public void cancelLobbyReturnTask(final UUID id) { joins.cancelLobbyReturnTask(id); }
    public io.github.arcadecore.api.JoinResult startGame(final CommandSender sender, final String rawKey,
                                                         final List<UUID> requested) {
        return sessionService.startGame(sender, rawKey, requested);
    }
    public void stopGame(final CommandSender sender) { sessionService.stopGame(sender); }
    public boolean pauseGame(final CommandSender sender, final String saveName) { return saveService.pauseGame(sender, saveName); }
    public boolean continueGame(final CommandSender sender, final String saveName) { return saveService.continueGame(sender, saveName); }
    public boolean purgeSaves(final CommandSender sender, final String targetArg) { return saveService.purgeSaves(sender, targetArg); }
    public List<String> listSaveNames() { return saveService.listSaveNames(); }
    public void shutdown() { sessionService.shutdown(); }
    public void cleanupSession(final String reason) { sessionService.cleanupSession(reason); }
    public void abortSetup() { sessionService.abortSetup(); }
    public boolean forceStart(final CommandSender sender) { return rounds.forceStart(sender); }
    public boolean isCountdownPaused() { return rounds.isCountdownPaused(); }
    public boolean toggleCountdownPause(final Player actor) { return rounds.toggleCountdownPause(actor); }
    public boolean extendCountdown(final Player actor, final int extraSeconds) { return rounds.extendCountdown(actor, extraSeconds); }
    public boolean rejoin(final CommandSender sender) { return joins.rejoin(sender); }
    public boolean forceJoin(final CommandSender sender, final String rawTarget) { return joins.forceJoin(sender, rawTarget); }
    public boolean leaveGame(final CommandSender sender, final String rawTarget) { return joins.leaveGame(sender, rawTarget); }
    public boolean enforceHumanPresence(final String reason) { return joins.enforceHumanPresence(reason); }
    public void saveRejoinState(final Player player, final GamePlayer gp) { joins.saveRejoinState(player, gp); }
    public void skipRound(final CommandSender sender, final Integer targetRound) { rounds.skipRound(sender, targetRound); }
    public void cancelGhastAndHeavyChaserTasks() { rounds.cancelGhastAndHeavyChaserTasks(); }
    public boolean isGuideHidden(final UUID playerId) { return joins.isGuideHidden(playerId); }

    public void sendStatus(final CommandSender sender) {
        for (final String line : statusLines()) {
            host.send(sender, line, NamedTextColor.GRAY);
        }
    }

    public List<String> statusLines() {
        final List<String> lines = new ArrayList<>();
        if (state.session() == null) {
            lines.add("GAME_STATUS=IDLE");
            return lines;
        }
        lines.add("GAME_STATUS=" + state.session().getPhase() + " MAP=" + state.session().getMapId()
                + " ROUND=" + state.session().getDisplayRound()
                + " ROUND_TABLE=" + state.session().getRound()
                + " ZOMBIES_LEFT=" + state.session().getRemainingZombies()
                + " VICTORY=" + state.session().isVictory());
        lines.add("GAME_TIMING countdown=" + state.countdownSeconds() + " round_gap=" + state.roundGapSeconds()
                + " game_over_delay=" + state.gameOverDelaySeconds()
                + " round_transition_pending=" + state.roundTransitionPending());
        final GameplayPreset preset = state.session().getRuleSet().preset();
        final StringBuilder enabledOptions = new StringBuilder();
        for (final GameplayOption option : GameplayOption.values()) {
            if (!option.appliesTo(state.session().getMapId())
                    || !state.session().getGameplayOptions().isEnabled(option)) {
                continue;
            }
            if (enabledOptions.length() > 0) {
                enabledOptions.append(',');
            }
            enabledOptions.append(option.getId());
        }
        lines.add("GAME_RULES preset=" + (preset == null ? "custom" : preset.getId())
                + " difficulty=" + state.session().getDifficulty().getId()
                + " enabled=" + enabledOptions);
        for (final GamePlayer gp : state.session().getPlayers()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            final long now = System.currentTimeMillis();
            final WeaponState pistol = gp.getPistol();
            final WeaponState rifle = gp.getRifle();
            final WeaponState shotgun = gp.getShotgun();
            lines.add("GAME_PLAYER " + gp.getName() + " uuid=" + gp.getUuid()
                    + " online=" + (online != null) + " downed=" + gp.isDowned()
                    + " gold=" + gp.getGold() + " kills=" + gp.getKills()
                    + " pistol=" + pistol.getAmmoInMagazine() + "/" + pistol.getReserveAmmo()
                    + " pistol_reloading=" + pistol.isReloading(now)
                    + " rifle=" + rifle.getAmmoInMagazine() + "/" + rifle.getReserveAmmo()
                    + " rifle_reloading=" + rifle.isReloading(now)
                    + " shotgun=" + shotgun.getAmmoInMagazine() + "/" + shotgun.getReserveAmmo()
                    + " shotgun_reloading=" + shotgun.isReloading(now));
            lines.add("GAME_PROGRESSION " + gp.getName()
                    + " perks=" + host.perkSummary(gp)
                    + " armor=" + (gp.getArmorTier() == null ? "none" : gp.getArmorTier().getId())
                    + " extra_health_tier=" + gp.getExtraHealthTier()
                    + " ultimate_perk_tier=" + gp.getUltimatePerkTier()
                    + " max_health=" + host.formatDamage(gp.getMaxHealth())
                    + " skill=" + (gp.getSkill() == null ? "none" : gp.getSkill().getId())
                    + " skill_cooldown_ms=" + gp.getSkillCooldownRemainingMillis(now));
            if (online != null) {
                final StringBuilder loadout = new StringBuilder();
                for (int slot = 0; slot < 9; slot++) {
                    final ItemStack item = online.getInventory().getItem(slot);
                    if (item == null || item.getType().isAir()) {
                        continue;
                    }
                    final WeaponType weapon = state.weaponItems().weaponOf(item);
                    final SkillType skill = weapon == null ? state.skillItems().skillOf(item) : null;
                    if (weapon == null && skill == null) {
                        continue;
                    }
                    if (loadout.length() > 0) {
                        loadout.append(',');
                    }
                    loadout.append(slot + 1).append(':')
                            .append(weapon != null ? weapon.getId() : skill.getId());
                }
                lines.add("GAME_LOADOUT " + gp.getName() + " hotbar=" + loadout
                        + " held_slot=" + (online.getInventory().getHeldItemSlot() + 1));
            }
        }
        final StringBuilder powerUps = new StringBuilder();
        for (final PowerUpType type : PowerUpType.values()) {
            if (!type.isTimed()) {
                continue;
            }
            final long remaining = state.session().getPowerUpRemainingMillis(type, System.currentTimeMillis());
            if (remaining > 0L) {
                if (powerUps.length() > 0) {
                    powerUps.append(',');
                }
                powerUps.append(type.getId()).append(':').append(remaining).append("ms");
            }
        }
        lines.add("GAME_COMPONENTS power=" + state.session().isPowerOn()
                + " active_powerups=" + (powerUps.length() == 0 ? "none" : powerUps)
                + " dragons_wrath_uses=" + state.session().getDragonsWrathUses()
                + " dragons_wrath_next_cost=" + state.session().getDragonsWrathCost()
                + " bonus_gold_used=" + state.session().hasUsedBonusGold()
                + " pending_powerup_drops=" + state.m4Runtime().pendingPowerUpDrops());
        for (final ComponentDefinition component : state.activeMap().components()) {
            lines.add("GAME_COMPONENT " + component.id() + " type=" + component.type().getId()
                    + " trigger=" + component.trigger()
                    + (component.type() == io.github.zombiesaa.core.content.ComponentType.LUCKY_CHEST
                    ? " uses=" + state.session().getLuckyChestUses(component.id()) + "/" + component.uses()
                    + " cost=" + state.session().getLuckyChestCost(component.cost(), System.currentTimeMillis())
                    : ""));
        }
        for (final DoorDefinition door : state.activeMap().doors()) {
            lines.add("GAME_DOOR " + door.id() + " open=" + state.session().isDoorOpen(door.id())
                    + " cost=" + door.cost() + " trigger=" + door.trigger());
        }
        for (final WindowDefinition window : state.activeMap().windows()) {
            final WindowRuntime rt = state.liveWindowRuntimes().get(window.id());
            lines.add("GAME_WINDOW " + window.id() + " broken=" + state.session().getBrokenBoards(window.id())
                    + " intact_boards=" + (rt == null ? 0 : rt.remainingIntact())
                    + "/" + (rt == null ? 0 : rt.totalBoards()));
        }
        lines.add("GAME_RUNTIME zombies=" + state.zombies().size() + " block_changes=" + state.blockChanges().size()
                + " leased_players=" + host.arcadeLeases().leasedPlayerCount()
                + " burning=" + state.burnUntil().size());
        return lines;
    }
}
