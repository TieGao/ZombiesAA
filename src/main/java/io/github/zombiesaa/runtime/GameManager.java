package io.github.zombiesaa.runtime;

import io.github.arcadecore.api.ArcadeApi;
import io.github.arcadecore.api.JoinResult;
import io.github.arcadecore.api.PlayerLease;
import io.github.zombiesaa.arcade.ArcadeLeaseService;
import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.runtime.admin.AdminDebugHost;
import io.github.zombiesaa.runtime.admin.AdminDebugService;
import io.github.zombiesaa.runtime.lifecycle.GameLifecycleService;
import io.github.zombiesaa.runtime.combat.PlayerCombatService;
import io.github.zombiesaa.core.session.GameDifficulty;

import io.github.zombiesaa.platform.WorldView;
import io.github.zombiesaa.platform.M4Host;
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
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.ZombieKind;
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
import io.github.zombiesaa.runtime.hud.PlayerHud;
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
import io.github.zombiesaa.runtime.zombie.ZombieOperations;
import io.github.zombiesaa.runtime.zombie.ZombieUfoService;
import io.github.zombiesaa.zombie.ZombieManager;
import static io.github.zombiesaa.hud.HudManager.lockHunger;

/**
 * Coordinator for one Alien Arcadium session at a time.
 *
 * <p>Authority for economy, rounds, doors and windows lives in the pure
 * {@link GameSession}. The feature layers (HUD, map, monsters, weapons, debug)
 * are separate classes in their own packages; this class owns the lifecycle
 * (start/countdown/rounds/stop/cleanup), the public command API and the
 * Bukkit event entry points.</p>
 */
public final class GameManager implements GameContext, AdminDebugHost, HudHost, MapHost, WeaponHost, M4Host {

    private final ArcadeApi arcadeApi;
    private final ArcadeLeaseService arcadeLeases;

    /**
     * R4-07: the former superclass is now a plain composition object. It owns
     * the single runtime state container and low-level helpers; this facade
     * holds no second copy and delegates every legacy entry point below.
     */
    private final RuntimeSupport support;

    /** R4-05: former DebugCommands behaviour, wired once to this live runtime. */
    private final AdminDebugService adminDebugService;

    /** R4-06: session lifecycle, countdown/round transitions, rejoin and lobby helpers. */
    private final GameLifecycleService lifecycleService;

    /** Optional companion extension registration/invocation bridge (no AI here). */
    private final CompanionBridge companionBridge;

    /** P5: player combat/damage/death rules, loadout preparation and area queries. */
    private final PlayerCombatService combatService;

    // ------------------------------------------- R4-03e: zombie service glue
    //
    // R4-03e final chain cut: ZombieManager left the inheritance chain and is now
    // a static-only shim. Its remaining instance glue (ops references, shared
    // state/tasks, nested ops interfaces, installers and old-name delegators) is
    // merged into this class, which already owns the single live runtime. The 10
    // focused runtime.zombie services keep the only subsystem state and now take
    // this GameManager as their live host. No state was copied.
    private ZombieOperations.UfoOperations ufoOperations;
    private ZombieOperations.BossOperations bossOperations;
    private ZombieOperations.RangedOperations rangedOperations;
    private ZombieOperations.CubeOperations cubeOperations;
    private ZombieOperations.SpawnOperations spawnOperations;
    private ZombieOperations.LifecycleOperations lifecycleOperations;
    private ZombieOperations.AiOperations aiOperations;
    private ZombieOperations.CarrierOperations carrierOperations;
    private ZombieOperations.CleanupOperations cleanupOperations;
    private ZombieOperations.FxOperations fxOperations;

    /** Monotonic token of the round being spawned (delayed wave tasks are guarded by it). */
    private int waveGeneration;

    /** Player UUID -> epoch ms until which an otherwise unattributed fire-tick down is credited to Blaze. */
    private final Map<UUID, Long> blazeBurnAttributedUntil = new HashMap<>();

    /** Per-zombie spawn wave context (Iron Golem HP/speed/Strength rows are wave-sensitive; see StrengthRules). */
    private final Map<UUID, ZombieOperations.WaveContext> spawnWaveContext = new HashMap<>();

    /** PDC owner key (String UUID) on Blaze fireballs. */
    private final NamespacedKey blazeFireballKey;

    /** Giant-family zombie UUID -> epoch ms of its next manual melee hit (see tickHeavyChasers). */
    private final Map<UUID, Long> giantNextAttackAt = new HashMap<>();

    /** Pig Zombie UUID -> CSV base MOVEMENT_SPEED chosen at spawn (before the RIP-only half-health +0.05 base bump). */
    private final Map<UUID, Double> pigZombieBaseSpeed = new HashMap<>();

    public GameManager(final Plugin plugin, final WorldView worldManager,
                       final CompanionBridge companionBridge, final ArcadeApi arcadeApi) {
        this.arcadeApi = java.util.Objects.requireNonNull(arcadeApi, "arcadeApi");
        this.arcadeLeases = new ArcadeLeaseService(arcadeApi);
        this.support = new RuntimeSupport(plugin, worldManager, this);
        this.companionBridge = companionBridge;
        // R4-03e: the former ZombieManager constructor created the Blaze fireball
        // PDC key before any zombie service was installed. GameManager now owns it
        // directly; the key is still created before every service construction.
        this.blazeFireballKey = new NamespacedKey(plugin, "aa_blaze_fireball");
        support.hudService = new HudService(this);
        support.mapService = new MapService(this);
        support.weaponFxService = new WeaponFxService(this);
        support.weaponSkillService = new WeaponSkillService(this, support.weaponFxService);
        support.weaponCombatService = new WeaponCombatService(this, support.weaponFxService, support.weaponSkillService);
        installZombieServices(new ZombieUfoService(this), new ZombieBossService(this));
        installRangedService(new ZombieRangedService(this));
        installCubeService(new ZombieCubeService(this));
        installSpawnService(new ZombieSpawnService(this));
        installLifecycleService(new ZombieLifecycleService(this));
        installAiService(new ZombieAiService(this));
        installCarrierService(new ZombieCarrierService(this));
        installCleanupService(new ZombieCleanupService(this));
        installFxService(new ZombieFxService(this));
        this.adminDebugService = new AdminDebugService(this);
        this.lifecycleService = new GameLifecycleService(this, support);
        this.combatService = new PlayerCombatService(this);
    }


    // ------------------------------------------- P5: player combat/event service
    //
    // The damage/death/quit rules and loadout helpers now live in
    // runtime.combat.PlayerCombatService. These entry points keep their old
    // public signatures and forward one line; the service reads/writes the
    // single live state through the existing host accessors/callbacks.

    public void handleEntityDamageByEntity(final EntityDamageByEntityEvent event) {
        combatService.handleEntityDamageByEntity(event);
    }

    /** P7 R7-02 hook for DE profile melee/arrow effects after uncancelled, non-downing player damage. */
    public void handleDeadEndPlayerHit(final EntityDamageByEntityEvent event, final Player player) {
        if (lifecycleOperations instanceof ZombieLifecycleService zls) {
            zls.handleDeadEndPlayerHit(event, player);
        }
    }

    public void applyBurn(final LivingEntity target, final long now) {
        combatService.applyBurn(target, now);
    }

    /** Keeps the old public entry; the monster-vs-monster guard lives in the combat service. */
    public void handleEntityTarget(final EntityTargetEvent event) {
        if (combatService.cancelMonsterTarget(event)) {
            return;
        }
        aiOperations.handleEntityTarget(event);
    }

    public void handleEntityCollideWithEntity(
            final io.papermc.paper.event.entity.EntityCollideWithEntityEvent event) {
        aiOperations.handleEntityCollideWithEntity(event);
    }

    public void handleEntityDamage(final EntityDamageEvent event) {
        combatService.handleEntityDamage(event);
    }

    public void applySessionArmorRules(final EntityDamageEvent event) {
        combatService.applySessionArmorRules(event);
    }

    public void handlePlayerDeath(final PlayerDeathEvent event) {
        combatService.handlePlayerDeath(event);
    }

    public void handlePlayerRespawn(final PlayerRespawnEvent event) {
        combatService.handlePlayerRespawn(event);
    }

    public void handlePlayerQuit(final Player player) {
        if (player != null) {
            combatService.handlePlayerQuit(player.getUniqueId(), player);
            arcadeLeases.releasePlayer(player.getUniqueId());
            lifecycleService.enforceHumanPresence("last human player quit");
        }
    }

    /**
     * ArcadeCore's single leased-player quit callback. Core has already marked
     * the player as leaving and keeps the lease/snapshot until ZombiesAA
     * releases it here. ZombiesAA releases immediately: the existing /rejoin
     * flow restores the lobby baseline through Core on the next join and then
     * re-acquires a lease when the player chooses /rejoin.
     */
    public void handleArcadePlayerQuit(final UUID playerId, final PlayerLease lease) {
        final Player online = Bukkit.getPlayer(playerId);
        if (support.session != null && support.session.getPlayer(playerId) != null) {
            combatService.handlePlayerQuit(playerId, online);
        }
        arcadeLeases.releasePlayer(playerId);
        lifecycleService.enforceHumanPresence("last human player quit");
    }

    public void preparePlayer(final Player player, final Location spawn) {
        combatService.preparePlayer(player, spawn);
    }

    public void applyInGameLoadout(final Player player) {
        combatService.applyInGameLoadout(player);
    }

    public void applyPreGameLoadout(final Player player, final GamePlayer gp) {
        combatService.applyPreGameLoadout(player, gp);
    }

    public int countZombiesNear(final Location center, final double radius) {
        return combatService.countZombiesNear(center, radius);
    }

    public int killZombiesNear(final Location center, final double radius, final Player killer) {
        return combatService.killZombiesNear(center, radius, killer);
    }

    public void restoreAllBrokenWindows() {
        combatService.restoreAllBrokenWindows();
    }

    // Narrow callbacks used by PlayerCombatService; each forwards to the one live owner.
    public void handleBaseEntityDamageByEntity(final EntityDamageByEntityEvent event) {
        support.handleEntityDamageByEntity(event);
    }

    public void applyBaseBurn(final LivingEntity target, final long now) {
        support.applyBurn(target, now);
    }

    public void cancelLobbyReturnTask(final UUID id) {
        lifecycleService.cancelLobbyReturnTask(id);
    }

    public void saveRejoinState(final Player player, final GamePlayer gp) {
        lifecycleService.saveRejoinState(player, gp);
    }

    public boolean isGuideHidden(final UUID id) {
        return lifecycleService.isGuideHidden(id);
    }

    // ---------------------------------------------------------- R4-01 HUD host
    //
    // HudManager is no longer a superclass: all HUD state/behaviour lives in the
    // single runtime.hud.HudService assigned above (first statement after
    // super(...)). GameManager implements its narrow HudHost port; each method
    // below is a one-line read of the existing live state / existing runtime
    // method. No state is copied and no protected field is made public.

    @Override
    public int countdownLeft() {
        return support.countdownLeft();
    }

    @Override
    public boolean roundTransitionPending() {
        return support.roundTransitionPending();
    }

    @Override
    public int wavesSpawned() {
        return support.wavesSpawned;
    }

    @Override
    public int wavesTotal() {
        return support.wavesTotal;
    }

    @Override
    public PlayerHud hud(final UUID playerId) {
        return support.huds.get(playerId);
    }

    @Override
    public void putHud(final UUID playerId, final PlayerHud hud) {
        support.huds.put(playerId, hud);
    }

    @Override
    public Long actionBarUntil(final UUID playerId) {
        return support.actionBarUntil.get(playerId);
    }

    @Override
    public void clearActionBarUntil(final UUID playerId) {
        support.actionBarUntil.remove(playerId);
    }

    @Override
    public boolean hudInteractionHint(final UUID playerId) {
        // R4-02: the map-layer hint lives in MapService (formerly the MapRuntime
        // override). HudService -> HudHost.hudInteractionHint -> here ->
        // MapService.hasInteractionHint; no base hook, no recursion.
        return support.mapService.hasInteractionHint(playerId);
    }

    // ---------------------------------------------------------- R4-02 Map host
    //
    // MapRuntime is no longer a superclass: the map-layer instance state and
    // behaviour live in the single runtime.map.MapService assigned above
    // (after hudService). GameManager implements its MapHost port; every method
    // below returns the existing live container / delegates to the existing
    // super helper. No state is copied. The live containers (blockChanges,
    // windowRuntimes, ...) stay the single authority in RuntimeSupport.

    @Override
    public void feedback(final Player player, final LocalizedText.LocalizedLine line) {
        support.feedback(player, line);
    }

    @Override
    public void sendGoldChat(final Player player, final long gold, final boolean critical) {
        support.sendGoldChat(player, gold, critical);
    }

    @Override
    public void playWorldSound(final Location location, final Sound sound,
                               final float volume, final float pitch) {
        support.playWorldSound(location, sound, volume, pitch);
    }

    @Override
    public double windowBreakRadius() {
        return support.windowBreakRadius;
    }

    @Override
    public List<BlockChange> blockChanges() {
        return support.blockChanges;
    }

    @Override
    public Set<BlockPos> recordedChanges() {
        return support.recordedChanges;
    }

    /**
     * Live mutable window map for the map layer. Distinct from
     * {@link #windowRuntimes()} (the read-only admin-debug view returning
     * {@code Collections.unmodifiableMap(windowRuntimes)}).
     */
    @Override
    public Map<String, WindowRuntime> liveWindowRuntimes() {
        return support.windowRuntimes;
    }

    @Override
    public Map<String, UUID> doorHolograms() {
        return support.doorHolograms;
    }

    @Override
    public List<UUID> componentDisplays() {
        return support.componentDisplays;
    }

    @Override
    public List<ComponentLabel> componentLabels() {
        return support.componentLabels;
    }

    @Override
    public List<ArmorDisplay> armorDisplays() {
        return support.armorDisplays;
    }

    // --------------------------------------------------------- R4-04 Weapon host
    //
    // WeaponEffects/WeaponSkills/WeaponCombat are no longer superclasses: the
    // weapon FX/skill/combat services are created above (after the map service).
    // GameManager implements the narrow WeaponHost port; every method below is a
    // one-line super delegate or live-collection read of the existing runtime
    // helpers/fields. No state is copied; the field is never made public.

    @Override
    public void updateXpBar(final Player player, final GamePlayer gp, final long now) {
        support.updateXpBar(player, gp, now);
    }

    @Override
    public void handleDoorClick(final Player player, final GamePlayer gp, final DoorDefinition door) {
        support.handleDoorClick(player, gp, door);
    }

    @Override
    public Optional<DoorDefinition> doorForInteraction(final BlockPos pos) {
        return support.doorForInteraction(pos);
    }

    @Override
    public ComponentDefinition floatingShopLookingAt(final Player player, final double reach) {
        return support.floatingShopLookingAt(player, reach);
    }

    @Override
    public void applyKnockback(final Player attacker, final LivingEntity target, final double strength) {
        support.applyKnockback(attacker, target, strength);
    }

    @Override
    public boolean isZombieOrOwnedProjectile(final Entity damager) {
        return support.isZombieOrOwnedProjectile(damager);
    }

    @Override
    public void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount) {
        lifecycleOperations.damageZombieFromSession(target, attacker, amount);
    }

    @Override
    public void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount,
                                        final double armorBypassAmount) {
        lifecycleOperations.damageZombieFromSession(target, attacker, amount, armorBypassAmount);
    }

    @Override
    public boolean isInstaKillActiveFor(final LivingEntity target, final long now) {
        return support.isInstaKillActiveFor(target, now);
    }

    @Override
    public double withInstaKill(final LivingEntity target, final double baseDamage, final long now) {
        return support.withInstaKill(target, baseDamage, now);
    }

    @Override
    public long awardWeaponHitGoldFor(final Player player, final LivingEntity target,
                                      final long baseGold, final long now) {
        return support.awardWeaponHitGoldFor(player, target, baseGold, now);
    }

    @Override
    public void sendGoldChat(final Player player, final long gold, final boolean critical, final String sourceTag) {
        support.sendGoldChat(player, gold, critical, sourceTag);
    }

    @Override
    public void tickRainbowArmor() {
        fxOperations.tickRainbowArmor();
    }

    @Override
    public boolean isExtraWeaponTarget(final Entity entity) {
        return lifecycleService.practiceDummies() != null
                && lifecycleService.practiceDummies().isDummy(entity);
    }

    @Override
    public List<LivingEntity> extraWeaponTargets() {
        return lifecycleService.practiceDummies() == null
                ? List.of() : lifecycleService.practiceDummies().liveDummies();
    }

    @Override
    public Map<UUID, Long> burnUntil() {
        return support.burnUntil;
    }

    @Override
    public Set<UUID> internalDamageVictims() {
        return support.internalDamageVictims;
    }

    @Override
    public Set<UUID> activeBursts() {
        return support.activeBursts;
    }

    @Override
    public Set<BukkitTask> burstTasks() {
        return support.burstTasks;
    }

    // ------------------------------------------ R4-05 admin debug service / host
    //
    // The former DebugCommands base class is now runtime.admin.AdminDebugService.
    // GameManager no longer extends it: the 16 public debugX entry points used by
    // ZombiesCommand stay here as thin delegates to the one service instance.
    // Every extra runtime operation the service needs is an AdminDebugHost
    // method implemented below as a one-line delegate to the existing runtime
    // path; no state is copied and no protected field is made public.

    @Override
    public void feedback(final Player player, final String message,
                         final NamedTextColor color) {
        support.feedback(player, message, color);
    }

    @Override
    public List<Player> onlineParticipants() {
        return support.onlineParticipants();
    }

    @Override
    public boolean jumpToRound(final int roundNumber) {
        return lifecycleOperations.jumpToRound(roundNumber);
    }

    @Override
    public void downPlayer(final Player player) {
        lifecycleOperations.downPlayer(player);
    }

    @Override
    public boolean breakWindowBoardAt(final WindowRuntime runtime, final int index) {
        return support.breakWindowBoardAt(runtime, index);
    }

    /** Live unmodifiable view of the runtime's existing window map (never a copy). */
    @Override
    public Map<String, WindowRuntime> windowRuntimes() {
        return Collections.unmodifiableMap(support.windowRuntimes);
    }

    /** Admin-only M2 verification helper: adds gold directly (legacy overload). */
    public void debugGold(final CommandSender sender, final String playerName, final long amount) {
        adminDebugService.debugGold(sender, playerName, amount);
    }

    /** Reworked /zb debug gold and /gold: supports target selectors + set/add/remove. */
    public void debugGold(final CommandSender sender, final String targetArg,
                          final String actionOrAmount, final String maybeAmount) {
        adminDebugService.debugGold(sender, targetArg, actionOrAmount, maybeAmount);
    }

    /** Default /zb debug output: live RNG state (next chest roll, Luck, Power-Up pattern). */
    public void sendDebugRngInfo(final CommandSender sender) {
        adminDebugService.sendDebugRngInfo(sender);
    }

    /** Admin-only M3 verification helper: gives a specific weapon form into a weapon slot. */
    public void debugGiveWeapon(final CommandSender sender, final String playerName,
                                final String weaponId, final String slotArg) {
        adminDebugService.debugGiveWeapon(sender, playerName, weaponId, slotArg);
    }

    /** Admin-only M3 helper: runs the real Ultimate upgrade for the held weapon. */
    public void debugUpgradeWeapon(final CommandSender sender, final String playerName) {
        adminDebugService.debugUpgradeWeapon(sender, playerName);
    }

    /** Admin-only M3 helper: grant/equip a skill into hotbar slot 5 and clear its cooldown. */
    public void debugGiveSkill(final CommandSender sender, final String playerName, final String skillId) {
        adminDebugService.debugGiveSkill(sender, playerName, skillId);
    }

    /** Admin-only M3 helper: buys the next tier of a perk through the real purchase path. */
    public void debugBuyPerk(final CommandSender sender, final String playerName, final String perkId) {
        adminDebugService.debugBuyPerk(sender, playerName, perkId);
    }

    /** Admin-only M3 helper: free perk grant for isolated effect tests. */
    public void debugGrantPerk(final CommandSender sender, final String playerName, final String perkId) {
        adminDebugService.debugGrantPerk(sender, playerName, perkId);
    }

    /** Admin-only helper: refill every owned firearm state without paying. */
    public void debugRefill(final CommandSender sender, final String playerName) {
        adminDebugService.debugRefill(sender, playerName);
    }

    /** Admin-only helper: kills all spawned zombies through the normal death/credit path. */
    public void debugKillZombies(final CommandSender sender, final String playerName) {
        adminDebugService.debugKillZombies(sender, playerName);
    }

    /** Admin-only M5 helper: jump the running game to a round through the normal scheduler path. */
    public void debugSetRound(final CommandSender sender, final int roundNumber) {
        adminDebugService.debugSetRound(sender, roundNumber);
    }

    /** Admin-only M2 helper: downs a participant through the normal down path. */
    public void debugDown(final CommandSender sender, final String playerName) {
        adminDebugService.debugDown(sender, playerName);
    }

    /** Admin-only helper: force-revive a downed/dead participant through the debug revive path. */
    public void debugRevive(final CommandSender sender, final String playerName) {
        adminDebugService.debugRevive(sender, playerName);
    }

    /** Admin-only M2 helper: break one intact board of a window. */
    public void debugBreakWindow(final CommandSender sender, final String windowId) {
        adminDebugService.debugBreakWindow(sender, windowId);
    }

    /** Admin-only cube ground-walk probe helper. */
    public void debugCubeProbe(final CommandSender sender, final String kindArg) {
        adminDebugService.debugCubeProbe(sender, kindArg);
    }

    /** Admin-only hook: /zombies debug powerup <player> <id>. */
    public void debugPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        adminDebugService.debugPowerUp(sender, playerName, powerUpId);
    }

    /** Admin-only hook: /zombies debug machine <player> <componentId> [teamService]. */
    public void debugMachine(final CommandSender sender, final String playerName,
                             final String componentId, final String option) {
        adminDebugService.debugMachine(sender, playerName, componentId, option);
    }

    /** Admin-only hook: /zombies debug drop <player> <powerUpId>. */
    public void debugDropPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        adminDebugService.debugDropPowerUp(sender, playerName, powerUpId);
    }

    // ------------------------------------------------- task-49 i18n helpers

    /** Single-language reply for the sender's own locale (players: client locale, console: EN). */
    public static void reply(final CommandSender sender, final NamedTextColor color,
                              final String en, final String zh) {
        LocalizedText.send(sender, lang -> Component.text(TextLang.pick(lang, en, zh), color));
    }

    /** Formatted bilingual reply; placeholders are {@code {0}}, {@code {1}}, ... */
    public static void replyf(final CommandSender sender, final NamedTextColor color,
                               final String en, final String zh, final Object... args) {
        LocalizedText.send(sender, lang -> Component.text(TextLang.fmt(lang, en, zh, args), color));
    }


    /**
     * Package-visible override so M4Runtime/QuickMenu (same package) can sync
     * perk effects through the GameManager facade.
     */
    @Override
    public void syncPerkEffects(final Player player, final GamePlayer gp) {
        support.syncPerkEffects(player, gp);
    }

    /** Settings-item interaction runs before the normal COUNTDOWN right-click gate. */
    public void handleInteract(final PlayerInteractEvent event) {
        if (lifecycleService.tryUseLobbyBed(event)) {
            return;
        }
        if (lifecycleService.settingsMenu().handleInteract(event)) {
            return;
        }
        support.handleInteract(event);
    }

    /** Hitscan may hit tracked session zombies and the two COUNTDOWN practice dummies. */
    protected boolean isHitscanTarget(final org.bukkit.entity.Entity entity) {
        return support.isHitscanTarget(entity)
                || (lifecycleService.practiceDummies() != null && lifecycleService.practiceDummies().isDummy(entity));
    }

    /**
     * Loads the bundled maps listed by {@code maps:} in config.yml; called on
     * enable and by /zombies reload. A missing/empty list keeps the legacy
     * default {@code [aa]}. Each map is loaded independently through
     * {@link MapRegistry}: a missing/broken map is logged at WARNING and
     * skipped without aborting the others or the reload. If AA itself is not
     * among the loaded maps, AA gameplay is reported unavailable as before.
     */
    public void loadMaps() {
        support.maps.clear();
        List<String> configured = support.plugin.getConfig().getStringList("maps");
        if (configured == null || configured.isEmpty()) {
            configured = List.of("aa");
        }
        final MapRegistry registry = MapRegistry.loadAll(configured, support.plugin::getResource,
                warning -> support.plugin.getLogger().warning(warning));
        support.maps.putAll(registry.loaded());
        for (final MapDefinition definition : registry.loaded().values()) {
            support.plugin.getLogger().info("Loaded map '" + definition.id() + "': spawn="
                    + definition.spawn() + " (confirmed=" + definition.spawnConfirmed() + ")"
                    + ", doors=" + definition.doors().size()
                    + ", windows=" + definition.windows().size()
                    + ", spawn-points=" + definition.spawnPoints().size()
                    + ", rounds=" + definition.rounds(GameDifficulty.NORMAL).size());
        }
        if (!support.maps.containsKey("aa")) {
            support.plugin.getLogger().warning("map 'aa' is not loaded; AA gameplay is unavailable");
        }
    }

    public boolean isGameMap(final String rawKey) {
        return rawKey != null && support.maps.containsKey(rawKey.trim().toLowerCase(Locale.ROOT));
    }

    public boolean isArcadeAvailable() {
        final MapDefinition definition = support.maps.get("aa");
        return definition != null && Bukkit.getWorld(definition.world()) != null;
    }

    public ArcadeApi arcadeApi() {
        return arcadeApi;
    }

    public ArcadeLeaseService arcadeLeases() {
        return arcadeLeases;
    }

    public boolean hasActiveSession() {
        return support.session != null;
    }

    public boolean isParticipant(final UUID uuid) {
        return support.session != null && uuid != null && support.session.getPlayer(uuid) != null;
    }

    public Location activeSpawn() {
        return support.activeSpawn == null ? null : support.activeSpawn.clone();
    }

    /**
     * M4 power-up drop lifetime in seconds from
     * {@code game.power-up-drop-lifetime-seconds} (clamped 5..300). Used by the
     * AA fixed-round schedule in PowerUpService for its round-start drops.
     */
    public int powerUpDropLifetimeSeconds() {
        return support.powerUpDropLifetimeSeconds;
    }

    // Package-private accessors used by M4Runtime (same package, no Bukkit
    // public API surface added to the plugin's command-facing class).
    public GameSession currentSession() {
        return support.session;
    }

    public MapDefinition currentMap() {
        return support.activeMap;
    }

    public World activeWorld() {
        return support.activeWorld;
    }

    /**
     * The M4 component runtime, which is also a Bukkit {@link Listener} for its
     * own events (lucky-chest claim clicks, machine menu inventory clicks,
     * power-up pickups, revive armor-stand clicks). {@code Plugin}
     * registers it via this accessor.
     */
    public M4Runtime m4Runtime() {
        return support.m4Runtime;
    }

    /** Optional companion extension bridge (registration only; no AI lives here). */
    public CompanionBridge companionBridge() {
        return companionBridge;
    }
    /** The one live weapon combat service, shared with the normal player path. */
    public WeaponCombatService weaponCombat() {
        return support.weaponCombatService;
    }
    /** The one live weapon skill service, shared with the normal player path. */
    public WeaponSkillService weaponSkills() {
        return support.weaponSkillService;
    }

    public void refreshHud() {
        updateHud();
    }

    /**
     * Loadout guard hook: a blocked gun drop / off-hand swap triggers the
     * weapon's normal reload flow (reload time + reserve ammo) instead of an
     * instant full refill. Delegates to the same {@code handleReload} path a
     * left-click reload uses, so a full magazine stays silent and no ammo can
     * be created.
     */
    public void triggerLoadoutReload(final Player player, final GamePlayer gp, final WeaponType type) {
        if (player == null || gp == null || type == null || !type.isFirearm()) {
            return;
        }
        if (gp.getWeapon(type) == null) {
            return;
        }
        handleReload(player, gp, type);
    }

    /** P7 R7-02 live DE profile probe (16-entry legacy debug API intentionally untouched). */
    public void runDeProfileProbe(final CommandSender sender, final String profileId) {
        adminDebugService.runDeProfileProbe(sender, profileId);
    }

    // ------------------------------------ R4-03e: merged zombie service glue
    //
    // R4-03a..d moved the monster layer (UFO, World Ender, ranged, cube, spawn,
    // lifecycle, AI, carrier, cleanup, FX) into the ten focused runtime.zombie
    // services. R4-03e merged the remaining ZombieManager instance glue into
    // GameManager (the one live host) and left ZombieManager as a static-only
    // shim. These one-line delegators keep every old call site (and the
    // source-text wiring gates) unchanged. The services hold the only state; the merged
    // GameManager glue below keeps the live host accessors.

    /** Install the focused zombie services once from the GameManager constructor. */
    protected void installZombieServices(final ZombieOperations.UfoOperations ufo, final ZombieOperations.BossOperations boss) {
        if (ufo == null || boss == null) {
            throw new NullPointerException("zombie services");
        }
        this.ufoOperations = ufo;
        this.bossOperations = boss;
    }

    // ---- live host accessors/callbacks used by ZombieUfoService / ZombieBossService

    public void setSessionBlock(final Block block, final BlockData data) {
        support.setSessionBlock(block, data);
    }

    public void restoreSessionBlocks(final Set<BlockPos> positions) {
        support.restoreSessionBlocks(positions);
    }

    public void updateHud() {
        support.updateHud();
    }


    public void broadcastLocalized(final LocalizedText.LocalizedLine line) {
        broadcast(line);
    }

    public void showTitleAllLocalized(final LocalizedText.LocalizedLine title,
                                      final LocalizedText.LocalizedLine subtitle,
                                      final NamedTextColor titleColor, final NamedTextColor subtitleColor) {
        showTitleAll(title, subtitle, titleColor, subtitleColor);
    }

    public int waveGeneration() {
        return waveGeneration;
    }

    public int nextRoundSpawnIndex() {
        return spawnOperations.nextRoundSpawnIndex();
    }

    // ---- old UFO method names -> ZombieUfoService
    public void spawnUfoDropZombie(final ZombieKind kind) {
        ufoOperations.spawnUfoDropZombie(kind);
    }

    public void clearUfoRoundState() {
        ufoOperations.clearUfoRoundState();
    }

    public void setupUfoVisualsForRound() {
        ufoOperations.setupUfoVisualsForRound();
    }

    public void startUfoOpeningAnimation(final int roundNumber) {
        ufoOperations.startUfoOpeningAnimation(roundNumber);
    }

    public void onUfoWarningSoundPlayed(final int roundNumber) {
        ufoOperations.onUfoWarningSoundPlayed(roundNumber);
    }

    public void tickUfoDropStates() {
        ufoOperations.tickUfoDropStates();
    }

    public boolean isUfoDropEntity(final Entity entity) {
        return ufoOperations.isUfoDropEntity(entity);
    }

    public void clearUfoDropState(final Entity entity) {
        ufoOperations.clearUfoDropState(entity);
    }

    public void tickUfoVisuals() {
        ufoOperations.tickUfoVisuals();
    }

    // ---- old World Ender method names -> ZombieBossService
    public void resetWorldEnderState() {
        bossOperations.resetWorldEnderState();
    }

    public Location worldEnderSpawnLocation() {
        return bossOperations.worldEnderSpawnLocation();
    }

    public void onWorldEnderSpawned(final LivingEntity boss) {
        bossOperations.onWorldEnderSpawned(boss);
    }

    public void onHerobrineSpawned(final LivingEntity boss) {
        bossOperations.onHerobrineSpawned(boss);
    }

    public void tickWorldEnderWarning(final long now) {
        bossOperations.tickWorldEnderWarning(now);
    }

    public void onWorldEnderSlain() {
        bossOperations.onWorldEnderSlain();
    }

    public void onHerobrineSlain(final UUID entityId) {
        bossOperations.onHerobrineSlain(entityId);
    }

    /** Install the R4-03b ranged/special-mob service once from the GameManager constructor. */
    protected void installRangedService(final ZombieOperations.RangedOperations ranged) {
        if (ranged == null) {
            throw new NullPointerException("ranged operations");
        }
        this.rangedOperations = ranged;
    }

    // ---- live host wrappers used by ZombieRangedService (one-line super / live view)
    public WindowRuntime nearestWindowTo(final Location loc, final double radius) {
        return support.nearestWindowTo(loc, radius);
    }

    public boolean isInteriorSide(final WindowRuntime runtime, final Location loc) {
        return support.isInteriorSide(runtime, loc);
    }

    public Player nearestAlivePlayer(final Location from) {
        return support.nearestAlivePlayer(from);
    }


    public void removeSpawnWaveContext(final UUID id) {
        spawnWaveContext.remove(id);
    }

    public int rainbowArmorFrame() {
        return fxOperations.rainbowArmorFrame();
    }

    public NamespacedKey zombieKey() {
        return support.zombieKey;
    }

    public Set<UUID> megaChainCubes() {
        return cubeOperations.megaChainCubes();
    }

    public NamespacedKey blazeFireballKey() {
        return blazeFireballKey;
    }

    public Map<UUID, Long> blazeBurnAttributedUntil() {
        return blazeBurnAttributedUntil;
    }

    // ---- old ranged/special method names -> ZombieRangedService
    public boolean isManagedMobProjectile(final Projectile projectile) {
        return rangedOperations.isManagedMobProjectile(projectile);
    }

    public String blazeGroundFireKillerNear(final Player player) {
        return rangedOperations.blazeGroundFireKillerNear(player);
    }

    public void cancelMobRangedAttacks() {
        rangedOperations.cancelMobRangedAttacks();
    }

    public void clearMobRangedState(final UUID id, final ZombieKind kind) {
        rangedOperations.clearMobRangedState(id, kind);
    }

    public void clearRainbowVolleyState(final UUID id) {
        rangedOperations.clearRainbowVolleyState(id);
    }

    public int damagePlayersAround(final Location center, final java.util.function.DoubleUnaryOperator damageAt, final Entity damager) {
        return rangedOperations.damagePlayersAround(center, damageAt, damager);
    }

    public int damagePlayersAround(final Location center, final java.util.function.DoubleUnaryOperator damageAt, final Entity damager, final boolean resetHurtCooldown) {
        return rangedOperations.damagePlayersAround(center, damageAt, damager, resetHurtCooldown);
    }

    public void detonateBlazeFireball(final Fireball fireball) {
        rangedOperations.detonateBlazeFireball(fireball);
    }

    public void handleMobProjectileAttack(final EntityDamageByEntityEvent event, final Projectile projectile) {
        rangedOperations.handleMobProjectileAttack(event, projectile);
    }

    public void handleMobProjectileHit(final Projectile projectile) {
        rangedOperations.handleMobProjectileHit(projectile);
    }

    public boolean isCustomBowMob(final Entity entity) {
        return rangedOperations.isCustomBowMob(entity);
    }

    public boolean isInBlazeGroundFire(final Player player) {
        return rangedOperations.isInBlazeGroundFire(player);
    }

    public boolean isInsideBlazeGroundFire(final Entity entity) {
        return rangedOperations.isInsideBlazeGroundFire(entity);
    }

    public boolean isOutsideWindow(final Location where) {
        return rangedOperations.isOutsideWindow(where);
    }

    public void maintainRangedVolley(final TrackedZombie tracked, final LivingEntity entity, final long now) {
        rangedOperations.maintainRangedVolley(tracked, entity, now);
    }

    public Player nearestVolleyTarget(final LivingEntity shooter, final double maxDistance) {
        return rangedOperations.nearestVolleyTarget(shooter, maxDistance);
    }

    public boolean shouldCancelVanillaBlazeProjectile(final Projectile projectile) {
        return rangedOperations.shouldCancelVanillaBlazeProjectile(projectile);
    }

    public void tickSpecialMobs(final long now) {
        rangedOperations.tickSpecialMobs(now);
    }

    /** Install the R4-03b cube/slime service once from the GameManager constructor. */
    protected void installCubeService(final ZombieOperations.CubeOperations cube) {
        if (cube == null) {
            throw new NullPointerException("cube operations");
        }
        this.cubeOperations = cube;
    }

    // ---- old cube/slime method names -> ZombieCubeService
    public void growCube(final TrackedZombie tracked, final LivingEntity entity, final long now) {
        cubeOperations.growCube(tracked, entity, now);
    }

    public void handleSlimeSplit(final SlimeSplitEvent event) {
        cubeOperations.handleSlimeSplit(event);
    }

    public Location pickCubeSpawnLocation(final ZombieKind kind, final Location preferred, final List<SpawnPointDefinition> points, final int index) {
        return cubeOperations.pickCubeSpawnLocation(kind, preferred, points, index);
    }

    public Location pickMegaCubeSpawnLocation(final ZombieKind kind, final Location streetPreferred, final List<SpawnPointDefinition> points, final int index) {
        return cubeOperations.pickMegaCubeSpawnLocation(kind, streetPreferred, points, index);
    }

    public void spawnMoltenSplit(final ZombieKind kind, final LivingEntity dead) {
        cubeOperations.spawnMoltenSplit(kind, dead);
    }

    public void spawnWormVariant(final ZombieKind kind, final LivingEntity dead) {
        cubeOperations.spawnWormVariant(kind, dead);
    }

    public void splitCubeOnDeath(final ZombieKind kind, final LivingEntity dead) {
        cubeOperations.splitCubeOnDeath(kind, dead);
    }

    public void tickSlimeWalking() {
        cubeOperations.tickSlimeWalking();
    }

    /** Install the R4-03c spawn service once from the GameManager constructor. */
    protected void installSpawnService(final ZombieOperations.SpawnOperations spawn) {
        if (spawn == null) {
            throw new NullPointerException("spawn operations");
        }
        this.spawnOperations = spawn;
    }

    /** Install the R4-03c lifecycle service once from the GameManager constructor. */
    protected void installLifecycleService(final ZombieOperations.LifecycleOperations lifecycle) {
        if (lifecycle == null) {
            throw new NullPointerException("lifecycle operations");
        }
        this.lifecycleOperations = lifecycle;
    }

    // ---- live host wrappers for R4-03c services
    public void putSpawnWaveContext(final UUID id, final int waveIndex, final int atSeconds) {
        spawnWaveContext.put(id, new ZombieOperations.WaveContext(waveIndex, atSeconds));
    }

    public void clearSpawnWaveContext() {
        spawnWaveContext.clear();
    }

    public Map<UUID, Double> pigZombieBaseSpeed() {
        return pigZombieBaseSpeed;
    }

    public Map<UUID, Long> giantNextAttackAt() {
        return giantNextAttackAt;
    }

    public void incrementWaveGeneration() {
        waveGeneration++;
    }

    public NamespacedKey chaglugluCarrierKey() {
        return carrierOperations.chaglugluCarrierKey();
    }

    public void cancelGhastAndHeavyChaserTasks() {
        lifecycleService.cancelGhastAndHeavyChaserTasks();
    }

    public void scheduleFirstVolley(final UUID id, final ZombieKind kind) {
        rangedOperations.scheduleFirstVolley(id, kind);
    }

    public void clearSpecialMobNextAt() {
        rangedOperations.clearSpecialMobNextAt();
    }

    public Map<UUID, Long> nextWindowBreak() {
        return support.nextWindowBreak;
    }


    public Map<UUID, Long> zombieNavNext() {
        return support.zombieNavNext;
    }


    public Map<UUID, Double> pendingArmorBypass() {
        return support.pendingArmorBypass;
    }

    public BukkitTask roundTask() {
        return support.roundTask;
    }

    public void setRoundTask(final BukkitTask task) {
        support.roundTask = task;
    }

    public void clearRoundTask() {
        support.roundTask = null;
    }

    public void cancelRoundTask() {
        cancelTask(support.roundTask);
        support.roundTask = null;
    }

    public void cancelCountdownTask() {
        cancelTask(support.countdownTask);
        support.countdownTask = null;
    }

    public BukkitTask gameOverTask() {
        return support.gameOverTask;
    }

    public void setGameOverTask(final BukkitTask task) {
        support.gameOverTask = task;
    }


    public void setRoundTransitionPending(final boolean pending) {
        support.setRoundTransitionPending(pending);
    }

    public int gameOverDelaySeconds() {
        return support.gameOverDelaySeconds();
    }

    public void resetWaveState() {
        support.resetWaveState();
    }

    public boolean hasPendingWaves() {
        return support.hasPendingWaves();
    }

    public boolean[] wavesReleased() {
        return support.wavesReleased;
    }

    public void resetWavesReleased(final int count) {
        support.wavesReleased = new boolean[count];
    }

    public void incrementWavesSpawned() {
        support.wavesSpawned++;
    }

    public void resetWavesSpawned() {
        support.wavesSpawned = 0;
    }

    public void setNextWaveAtMillis(final long value) {
        support.nextWaveAtMillis = value;
    }

    public void setWavesTotal(final int total) {
        support.wavesTotal = total;
    }

    public void setRoundStartedAtMillis(final long value) {
        support.setRoundStartedAtMillis(value);
    }

    public long roundsClockStartedAtMillis() {
        return support.roundsClockStartedAtMillis();
    }

    public double powerUpDropChance() {
        return support.powerUpDropChance;
    }


    public String spawnAreaOf(final SpawnPointDefinition point) {
        return support.spawnAreaOf(point);
    }

    public boolean isSpawnAreaActive(final String area) {
        return support.isSpawnAreaActive(area);
    }

    public void setRoundsClockStartedAtMillis(final long value) {
        support.setRoundsClockStartedAtMillis(value);
    }

    public long roundStartedAtMillis() {
        return support.roundStartedAtMillis();
    }

    public List<BukkitTask> waveTasks() {
        return support.waveTasks;
    }

    public void cancelWaveTasks() {
        support.cancelWaveTasks();
    }



    public void superDamageZombieFromSession(final LivingEntity target, final Player attacker, final double amount) {
        support.damageZombieFromSession(target, attacker, amount);
    }

    public void superDamageZombieFromSession(final LivingEntity target, final Player attacker, final double amount,
                                             final double armorBypassAmount) {
        support.damageZombieFromSession(target, attacker, amount, armorBypassAmount);
    }

    public Map<UUID, Long> cubeNextGrowAt() {
        return cubeOperations.cubeNextGrowAt();
    }

    public Map<UUID, Integer> cubeGrowAttempts() {
        return cubeOperations.cubeGrowAttempts();
    }

    public Set<UUID> fixedMagmaCubes() {
        return cubeOperations.fixedMagmaCubes();
    }

    public Map<UUID, Long> slimeNextAttackAt() {
        return cubeOperations.slimeNextAttackAt();
    }

    public Map<UUID, UUID> chainLineageRoot() {
        return cubeOperations.chainLineageRoot();
    }

    public Map<UUID, Integer> chainLineageSpawned() {
        return cubeOperations.chainLineageSpawned();
    }

    // ---- old spawn method names -> ZombieSpawnService
    public void cancelGiantWarnings() {
        spawnOperations.cancelGiantWarnings();
    }

    public Location pickStreetSpawnLocation() {
        return spawnOperations.pickStreetSpawnLocation();
    }

    public void scheduleGiantWarnings(final RoundDefinition round) {
        spawnOperations.scheduleGiantWarnings(round);
    }

    public void spawnRound(final int roundNumber) {
        spawnOperations.spawnRound(roundNumber);
    }

    public void spawnWave(final int roundNumber, final int waveIndex, final int generation, final long roundStartMillis) {
        spawnOperations.spawnWave(roundNumber, waveIndex, generation, roundStartMillis);
    }

    public void onWaveZombieKilled(final UUID entityId) {
        spawnOperations.onWaveZombieKilled(entityId);
    }

    public LivingEntity spawnWaveZombieAt(final ZombieKind kind, final Location location) {
        return spawnOperations.spawnWaveZombieAt(kind, location);
    }

    public void spawnZombie(final ZombieKind kind, final int index) {
        spawnOperations.spawnZombie(kind, index);
    }

    public LivingEntity spawnZombieAt(final ZombieKind kind, final Location location, final int slimeSizeOverride, final double healthOverride, final double attackOverride) {
        return spawnOperations.spawnZombieAt(kind, location, slimeSizeOverride, healthOverride, attackOverride);
    }

    public LivingEntity spawnZombieAt(final ZombieKind kind, final Location location, final int slimeSizeOverride, final double healthOverride, final double attackOverride, final boolean growingBlob) {
        return spawnOperations.spawnZombieAt(kind, location, slimeSizeOverride, healthOverride, attackOverride, growingBlob);
    }

    // ---- old lifecycle method names -> ZombieLifecycleService
    public void clearZombies() {
        lifecycleOperations.clearZombies();
    }



    public boolean detonateChargedCreeperOnPlayerHit(final LivingEntity target) {
        return lifecycleOperations.detonateChargedCreeperOnPlayerHit(target);
    }

    public boolean detonateChargedCreeperOnPlayerHit(final Player attacker, final LivingEntity target) {
        return lifecycleOperations.detonateChargedCreeperOnPlayerHit(attacker, target);
    }


    public void downPlayer(final Player player, final String killerName) {
        lifecycleOperations.downPlayer(player, killerName);
    }

    public void fireLordAuraPulse(final LivingEntity fireLord) {
        lifecycleOperations.fireLordAuraPulse(fireLord);
    }

    public boolean guardianLaserPulse(final LivingEntity guardian) {
        return lifecycleOperations.guardianLaserPulse(guardian);
    }

    public void handleEntityDeath(final EntityDeathEvent event) {
        lifecycleOperations.handleEntityDeath(event);
    }

    public void handleEntityExplode(final EntityExplodeEvent event) {
        lifecycleOperations.handleEntityExplode(event);
    }

    public void handleExplosionPrime(final ExplosionPrimeEvent event) {
        lifecycleOperations.handleExplosionPrime(event);
    }

    public void handleGameOverAfterState(final boolean victory) {
        lifecycleOperations.handleGameOverAfterState(victory);
    }

    public void igniteChargedCreeper(final LivingEntity creeper) {
        lifecycleOperations.igniteChargedCreeper(creeper);
    }

    public boolean isBlazeFireball(final Projectile projectile) {
        return lifecycleOperations.isBlazeFireball(projectile);
    }

    public boolean isGhastFireball(final Projectile projectile) {
        return lifecycleOperations.isGhastFireball(projectile);
    }


    public String killerDisplayName(final Entity entity) {
        return lifecycleOperations.killerDisplayName(entity);
    }

    public void lookGhastAtPlayer(final org.bukkit.entity.Ghast ghast) {
        lifecycleOperations.lookGhastAtPlayer(ghast);
    }

    public void onRoundCleared() {
        lifecycleOperations.onRoundCleared();
    }

    public void showRoundBanner(final int roundNumber) {
        lifecycleOperations.showRoundBanner(roundNumber);
    }

    public void startNextRound() {
        lifecycleOperations.startNextRound();
    }

    public void tickGhastVolleys() {
        lifecycleOperations.tickGhastVolleys();
    }

    /** Install the R4-03d AI/maintenance service once from the GameManager constructor. */
    protected void installAiService(final ZombieOperations.AiOperations ai) {
        if (ai == null) {
            throw new NullPointerException("ai operations");
        }
        this.aiOperations = ai;
    }

    public Map<UUID, ZombieOperations.WaveContext> spawnWaveContext() {
        return spawnWaveContext;
    }

    public void setCleaningUp(final boolean value) {
        support.setCleaningUp(value);
    }

    public void clearSession() {
        support.session = null;
    }

    public void clearActiveWorld() {
        support.activeWorld = null;
    }

    public void clearActiveMap() {
        support.activeMap = null;
    }

    public void clearActiveSpawn() {
        support.activeSpawn = null;
    }

    public void resetCountdownLeft() {
        support.setCountdownLeft(0);
    }

    public Map<UUID, PlayerHud> huds() {
        return support.huds;
    }

    public Map<UUID, Long> sneakRepairNextAt() {
        return support.sneakRepairNextAt;
    }

    public Map<UUID, Long> actionBarUntil() {
        return support.actionBarUntil;
    }


    public void cancelHudTask() {
        cancelTask(support.hudTask);
        support.hudTask = null;
    }

    public void cancelReloadBarTask() {
        cancelTask(support.reloadBarTask);
        support.reloadBarTask = null;
    }

    public void cancelGameOverTask() {
        cancelTask(support.gameOverTask);
        support.gameOverTask = null;
    }

    public void cancelWindowRepairTask() {
        cancelTask(support.windowRepairTask);
        support.windowRepairTask = null;
    }

    public void cancelSlimeWalkTask() {
        cancelTask(support.slimeWalkTask);
        support.slimeWalkTask = null;
    }

    public void cancelPowerUpBarTask() {
        support.cancelPowerUpBarTask();
    }

    public void cancelBurstTasks() {
        if (support.weaponSkillService != null) {
            support.weaponSkillService.cancelEffects();
        }
        support.cancelBurstTasks();
    }

    public void clearPowerUpBars() {
        support.clearPowerUpBars();
    }

    public void clearDoorHolograms() {
        support.clearDoorHolograms();
    }

    public void clearComponentDisplays() {
        support.clearComponentDisplays();
    }

    public void restoreBlocks() {
        support.restoreBlocks();
    }

    public int spawningWaveIndex() {
        return spawnOperations.spawningWaveIndex();
    }

    public int spawningWaveAtSeconds() {
        return spawnOperations.spawningWaveAtSeconds();
    }



    public long windowBreakIntervalMillis() {
        return support.windowBreakIntervalMillis;
    }

    public Location interiorWindowSpot(final WindowRuntime runtime) {
        return support.interiorWindowSpot(runtime);
    }


    // ---- old AI/maintenance method names -> ZombieAiService
    public void handleCreatureSpawn(final CreatureSpawnEvent event) {
        aiOperations.handleCreatureSpawn(event);
    }

    public void handleEntityJump(final com.destroystokyo.paper.event.entity.EntityJumpEvent event) {
        aiOperations.handleEntityJump(event);
    }

    public void handleEntityMount(final EntityMountEvent event) {
        aiOperations.handleEntityMount(event);
    }


    public void handleEntityTransform(final EntityTransformEvent event) {
        aiOperations.handleEntityTransform(event);
    }

    public void maintainZombies(final long now) {
        aiOperations.maintainZombies(now);
    }

    public void retargetToPlayer(final Mob mob, final Location loc) {
        aiOperations.retargetToPlayer(mob, loc);
    }

    public void tickHeavyChasers() {
        aiOperations.tickHeavyChasers();
    }

    /** Install the R4-03d Chagluglu carrier service once from the GameManager constructor. */
    protected void installCarrierService(final ZombieOperations.CarrierOperations carrier) {
        if (carrier == null) {
            throw new NullPointerException("carrier operations");
        }
        this.carrierOperations = carrier;
    }

    // ---- old carrier method names -> ZombieCarrierService
    public boolean attachChaglugluCarrier(final org.bukkit.entity.Squid squid, final ZombieKind kind, final Location location) {
        return carrierOperations.attachChaglugluCarrier(squid, kind, location);
    }

    public Entity chaglugluCarrierEntity(final UUID squidId) {
        return carrierOperations.chaglugluCarrierEntity(squidId);
    }

    public void handleChaglugluCarrierDeath(final Entity dead) {
        carrierOperations.handleChaglugluCarrierDeath(dead);
    }

    public boolean hasValidChaglugluCarrier(final UUID squidId) {
        return carrierOperations.hasValidChaglugluCarrier(squidId);
    }

    public boolean isChaglugluCarrier(final Entity entity) {
        return carrierOperations.isChaglugluCarrier(entity);
    }

    public void removeAllChaglugluCarriers() {
        carrierOperations.removeAllChaglugluCarriers();
    }

    public void removeChaglugluCarrier(final UUID squidId) {
        carrierOperations.removeChaglugluCarrier(squidId);
    }

    /** Install the R4-03d cleanup service once from the GameManager constructor. */
    protected void installCleanupService(final ZombieOperations.CleanupOperations cleanup) {
        if (cleanup == null) {
            throw new NullPointerException("cleanup operations");
        }
        this.cleanupOperations = cleanup;
    }

    // ---- old cleanup names: abortSetup / cleanupSession are the existing
    // GameManager session-end overrides above (they forward to cleanupOperations).

    /** Install the R4-03d FX service once from the GameManager constructor. */
    protected void installFxService(final ZombieOperations.FxOperations fx) {
        if (fx == null) {
            throw new NullPointerException("fx operations");
        }
        this.fxOperations = fx;
    }


    // ------------------------------------------------- R4-07 composition compatibility
    //
    // RuntimeSupport is no longer a superclass. These one-line wrappers keep the
    // historical GameManager/GameContext surface for existing callers and tests;
    // they hold no state and forward to the single RuntimeSupport instance.
    public MapRules currentMapRules() {
        return support.currentMapRules();
    }

    public Plugin plugin() {
        return support.plugin();
    }

    public WorldView worldManager() {
        return support.worldManager();
    }

    public Map<String, MapDefinition> maps() {
        return support.maps();
    }

    public GameSession session() {
        return support.session();
    }

    public MapDefinition activeMap() {
        return support.activeMap();
    }

    public Map<UUID, TrackedZombie> zombies() {
        return support.zombies();
    }

    public MapRules mapRules() {
        return support.mapRules();
    }

    public WeaponItemFactory weaponItems() {
        return support.weaponItems();
    }

    public SkillItemFactory skillItems() {
        return support.skillItems();
    }

    public boolean cleaningUp() {
        return support.cleaningUp();
    }

    protected void updateTabNames() {
        support.updateTabNames();
    }

    public void restoreTabNames() {
        support.restoreTabNames();
    }

    protected void renderHotbarPlaceholders(final Player player, final GamePlayer gp) {
        support.renderHotbarPlaceholders(player, gp);
    }

    protected void tickPowerUpBars() {
        support.tickPowerUpBars();
    }

    public void clearPowerUpBars(final UUID playerId) {
        support.clearPowerUpBars(playerId);
    }

    public void clearIntroBars() {
        support.clearIntroBars();
    }

    public void startPowerUpBarTask() {
        support.startPowerUpBarTask();
    }

    public void initWindowRuntimes() {
        support.initWindowRuntimes();
    }

    public void tickSneakRepairs() {
        support.tickSneakRepairs();
    }

    public void spawnDoorHolograms() {
        support.spawnDoorHolograms();
    }

    public void spawnComponentDisplays() {
        support.spawnComponentDisplays();
    }

    public boolean isComponentDisplayEntity(final UUID entityId) {
        return support.isComponentDisplayEntity(entityId);
    }

    public ComponentDefinition armorShopForEntity(final UUID entityId) {
        return support.armorShopForEntity(entityId);
    }

    public ComponentDefinition floatingShopForEntity(final UUID entityId) {
        return support.floatingShopForEntity(entityId);
    }

    public void updateArmorDisplays() {
        support.updateArmorDisplays();
    }

    public void updateComponentLabelVisibility() {
        support.updateComponentLabelVisibility();
    }

    public void tickInteractionHints() {
        support.tickInteractionHints();
    }

    public void restoreDoorBlocks() {
        support.restoreDoorBlocks();
    }

    public void cleanupArenaDecor() {
        support.cleanupArenaDecor();
    }

    public void handleItemHeld(final PlayerItemHeldEvent event) {
        support.handleItemHeld(event);
    }

    public void handlePlayerItemConsume(final PlayerItemConsumeEvent event) {
        support.handlePlayerItemConsume(event);
    }

    public void handlePlayerItemDamage(final PlayerItemDamageEvent event) {
        support.handlePlayerItemDamage(event);
    }

    public void tickWeaponItems() {
        support.tickWeaponItems();
    }

    protected void handleReload(final Player player, final GamePlayer gp, final WeaponType type) {
        support.handleReload(player, gp, type);
    }

    public float reloadPitch(final WeaponType type) {
        return support.reloadPitch(type);
    }

    public static String perkSummary(final GamePlayer gp) {
        return RuntimeSupport.perkSummary(gp);
    }

    protected static int clampInt(final int value, final int min, final int max) {
        return RuntimeSupport.clampInt(value, min, max);
    }

    protected static long ceilSeconds(final long millis) {
        return RuntimeSupport.ceilSeconds(millis);
    }

    public static String formatDamage(final double damage) {
        return RuntimeSupport.formatDamage(damage);
    }

    protected boolean isGunKnockbackImmune(final Entity entity) {
        return support.isGunKnockbackImmune(entity);
    }

    public boolean isSessionMonster(final Entity entity) {
        return support.isSessionMonster(entity);
    }

    public Entity sessionMonsterDamager(final EntityDamageEvent event) {
        return support.sessionMonsterDamager(event);
    }

    protected double withInstaKill(final LivingEntity target, final double baseDamage) {
        return support.withInstaKill(target, baseDamage);
    }

    public void send(final CommandSender sender, final String message, final NamedTextColor color) {
        support.send(sender, message, color);
    }

    public void send(final CommandSender sender, final LocalizedText.LocalizedLine line) {
        support.send(sender, line);
    }

    public void broadcast(final String message, final NamedTextColor color) {
        support.broadcast(message, color);
    }

    public void broadcast(final LocalizedText.LocalizedLine line) {
        support.broadcast(line);
    }

    public static void broadcast(final List<Player> players, final String message, final NamedTextColor color) {
        RuntimeSupport.broadcast(players, message, color);
    }

    public static void broadcast(final List<Player> players, final LocalizedText.LocalizedLine line) {
        RuntimeSupport.broadcast(players, line);
    }

    protected static void actionBar(final Player player, final String message, final NamedTextColor color) {
        RuntimeSupport.actionBar(player, message, color);
    }

    protected static void actionBar(final Player player, final LocalizedText.LocalizedLine line) {
        RuntimeSupport.actionBar(player, line);
    }

    protected void feedback(final Player player, final String message,
                          final NamedTextColor color, final long holdMillis) {
        support.feedback(player, message, color, holdMillis);
    }

    protected void showTitleAll(final String title, final String subtitle,
                              final NamedTextColor titleColor, final NamedTextColor subtitleColor) {
        support.showTitleAll(title, subtitle, titleColor, subtitleColor);
    }

    protected void showTitleAll(final LocalizedText.LocalizedLine title,
                                final LocalizedText.LocalizedLine subtitle,
                                final NamedTextColor titleColor, final NamedTextColor subtitleColor) {
        support.showTitleAll(title, subtitle, titleColor, subtitleColor);
    }

    protected void showTitleAll(final LocalizedText.LocalizedLine title,
                                final LocalizedText.LocalizedLine subtitle,
                                final Title.Times times) {
        support.showTitleAll(title, subtitle, times);
    }

    protected static void cancelTask(final BukkitTask task) {
        RuntimeSupport.cancelTask(task);
    }


    // ------------------------------------------- R4-06 lifecycle facade delegates

    public void applySessionWorldDifficulty() {
        lifecycleService.applySessionWorldDifficulty();
    }

    public boolean canChooseDifficulty(final Player player, final GameDifficulty target) {
        return lifecycleService.canChooseDifficulty(player, target);
    }

    public boolean toggleGuideHidden(final Player player) {
        return lifecycleService.toggleGuideHidden(player);
    }

    public JoinResult startGame(final CommandSender sender, final String rawKey, final List<UUID> requested) {
        return lifecycleService.startGame(sender, rawKey, requested);
    }

    public void stopGame(final CommandSender sender) {
        lifecycleService.stopGame(sender);
    }

    public boolean pauseGame(final CommandSender sender) {
        return lifecycleService.pauseGame(sender, null);
    }

    public boolean pauseGame(final CommandSender sender, final String saveName) {
        return lifecycleService.pauseGame(sender, saveName);
    }

    public boolean continueGame(final CommandSender sender) {
        return lifecycleService.continueGame(sender, null);
    }

    public boolean continueGame(final CommandSender sender, final String saveName) {
        return lifecycleService.continueGame(sender, saveName);
    }

    public boolean purgeSaves(final CommandSender sender, final String targetArg) {
        return lifecycleService.purgeSaves(sender, targetArg);
    }

    public List<String> listSaveNames() {
        return lifecycleService.listSaveNames();
    }

    public void shutdown() {
        lifecycleService.shutdown();
    }

    public void cleanupSession(final String reason) {
        lifecycleService.cleanupSession(reason);
    }

    public void abortSetup() {
        lifecycleService.abortSetup();
    }

    public void sendStatus(final CommandSender sender) {
        lifecycleService.sendStatus(sender);
    }

    public List<String> statusLines() {
        return lifecycleService.statusLines();
    }

    public boolean forceStart(final CommandSender sender) {
        return lifecycleService.forceStart(sender);
    }

    public boolean isCountdownPaused() {
        return lifecycleService.isCountdownPaused();
    }

    public boolean toggleCountdownPause(final Player actor) {
        return lifecycleService.toggleCountdownPause(actor);
    }

    public boolean extendCountdown(final Player actor, final int extraSeconds) {
        return lifecycleService.extendCountdown(actor, extraSeconds);
    }

    public boolean rejoin(final CommandSender sender) {
        return lifecycleService.rejoin(sender);
    }

    public boolean forceJoin(final CommandSender sender, final String rawTarget) {
        return lifecycleService.forceJoin(sender, rawTarget);
    }

    public boolean leaveGame(final CommandSender sender, final String rawTarget) {
        return lifecycleService.leaveGame(sender, rawTarget);
    }

    public boolean enforceHumanPresence(final String reason) {
        return lifecycleService.enforceHumanPresence(reason);
    }

    public void skipRound(final CommandSender sender, final Integer targetRound) {
        lifecycleService.skipRound(sender, targetRound);
    }

    public GameSettingsMenu settingsMenu() {
        return lifecycleService.settingsMenu();
    }

    public LoadoutProtectionListener loadoutProtection() {
        return lifecycleService.loadoutProtection();
    }

    public PracticeDummyManager practiceDummies() {
        return lifecycleService.practiceDummies();
    }

    public UUID difficultyLeaderId() {
        return lifecycleService.difficultyLeaderId();
    }

    public int initialPartySize() {
        return lifecycleService.initialPartySize();
    }

    /** Low-level cleanup callback invoked by GameLifecycleService after its pre-cleanup steps. */
    public void performSessionCleanup(final String reason) {
        cleanupOperations.cleanupSession(reason);
    }

    /** Low-level rollback callback invoked by GameLifecycleService after its pre-rollback steps. */
    public void performAbortSetup() {
        cleanupOperations.abortSetup();
    }

}
