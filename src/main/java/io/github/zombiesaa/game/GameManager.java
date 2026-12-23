package io.github.zombiesaa.game;

import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.dev.RuntimeSelfTestBridge;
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
import io.github.zombiesaa.game.GameRuntimeBase;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.runtime.hud.HudHost;
import io.github.zombiesaa.runtime.hud.HudService;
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

/**
 * Coordinator for one Alien Arcadium session at a time.
 *
 * <p>Authority for economy, rounds, doors and windows lives in the pure
 * {@link GameSession}. The feature layers (HUD, map, monsters, weapons, debug)
 * are separate classes in their own packages; this class owns the lifecycle
 * (start/countdown/rounds/stop/cleanup), the public command API and the
 * Bukkit event entry points.</p>
 */
public final class GameManager extends GameRuntimeBase implements AdminDebugHost, HudHost, MapHost, WeaponHost {

    /** R4-05: former DebugCommands behaviour, wired once to this live runtime. */
    private final AdminDebugService adminDebugService;

    /**
     * Index (0..2) of the subtitle quote picked for the current game's intro
     * ({@code GameIntroText.QUOTES_EN/QUOTES_ZH} hold three strictly paired
     * quotes).
     * One index per game, so every player gets the matching quote in their own
     * language; re-rolled each time {@link #beginCountdown()} runs.
     */
    private int introQuoteIndex;
    /** Preparation-phase rules menu; also owns the transient centre-slot entry item. */
    private final GameSettingsMenu settingsMenu;
    /** Inventory move/drop/offhand protection for the session loadout. */
    private final LoadoutProtectionListener loadoutProtection;
    /** Two waiting-hall target zombies + prompt holograms (COUNTDOWN only). */
    private final PracticeDummyManager practiceDummies;
    /** Pending 3-second "Return to Lobby" bed actions, keyed by participant. */
    private final Map<UUID, BukkitTask> lobbyReturnTasks = new HashMap<>();
    /** Players who used the Guide's captured "/hidetutorials" link (in-memory preference). */
    private final Set<UUID> hiddenGuides = new HashSet<>();
    /** Party leader/host allowed to change map difficulty (official rule). */
    private UUID difficultyLeaderId;
    /** Starting group size; Normal/RIP require at least three. */
    private int initialPartySize = 1;
    /**
     * World difficulty before this session applied its game difficulty. The
     * EZ/Normal/RIP mapping sets the active game world to EASY/NORMAL/HARD
     * (vanilla then supplies the 1.5x HARD monster damage); cleanup restores
     * this original value.
     */
    private Difficulty worldDifficultyBeforeSession;

    /**
     * In-game state of a participant who quit during RUNNING, keyed by UUID,
     * so {@code /rejoin} (or {@code /forcejoin} for a quitter) can put the
     * exact loadout back. Captured in {@link #handlePlayerQuit} BEFORE the
     * lobby snapshot overwrites the inventory; consumed on rejoin; cleared when
     * the session ends ({@link #cleanupSession} / {@link #abortSetup}) and at
     * the start of every new game.
     */
    private final Map<UUID, RejoinState> rejoinInventories = new LinkedHashMap<>();

    /**
     * What a RUNNING quitter takes out of the game: the deep-cloned inventory
     * (armor pieces and off-hand included, since they are part of
     * {@code PlayerInventory.getContents()}), the held hotbar slot, and the
     * perk state at the moment of quitting (task-41 keeps perks on the
     * downed/dead state, so the saved copy is simply restored exactly).
     */
    private record RejoinState(ItemStack[] contents, int heldSlot, Set<PerkType> perks,
                               int extraHealthTier, int ultimatePerkTier) {
    }

    // ------------------------------------------- R4-03e: zombie service glue
    //
    // R4-03e final chain cut: ZombieManager left the inheritance chain and is now
    // a static-only shim. Its remaining instance glue (ops references, shared
    // state/tasks, nested ops interfaces, installers and old-name delegators) is
    // merged into this class, which already owns the single live runtime. The 10
    // focused runtime.zombie services keep the only subsystem state and now take
    // this GameManager as their live host. No state was copied.
    private UfoOperations ufoOperations;
    private BossOperations bossOperations;
    private RangedOperations rangedOperations;
    private CubeOperations cubeOperations;
    private SpawnOperations spawnOperations;
    private LifecycleOperations lifecycleOperations;
    private AiOperations aiOperations;
    private CarrierOperations carrierOperations;
    private CleanupOperations cleanupOperations;
    private FxOperations fxOperations;

    /** Monotonic token of the round being spawned (delayed wave tasks are guarded by it). */
    private int waveGeneration;

    /** Player UUID -> epoch ms until which an otherwise unattributed fire-tick down is credited to Blaze. */
    private final Map<UUID, Long> blazeBurnAttributedUntil = new HashMap<>();

    /** Per-zombie spawn wave context (Iron Golem HP/speed/Strength rows are wave-sensitive; see StrengthRules). */
    private final Map<UUID, WaveContext> spawnWaveContext = new HashMap<>();

    /** Wave context captured at spawn for wave-sensitive Iron Golem rows (HP / speed / melee Strength). */
    public record WaveContext(int waveIndex, int waveAtSeconds) {
    }

    /** PDC owner key (String UUID) on Blaze fireballs. */
    private final NamespacedKey blazeFireballKey;

    /** Giant-family zombie UUID -> epoch ms of its next manual melee hit (see tickHeavyChasers). */
    private final Map<UUID, Long> giantNextAttackAt = new HashMap<>();

    /** Pig Zombie UUID -> CSV base MOVEMENT_SPEED chosen at spawn (before the RIP-only half-health +0.05 base bump). */
    private final Map<UUID, Double> pigZombieBaseSpeed = new HashMap<>();

    /** 1-tick task driving tickGhastVolleys(); started with the session HUD tasks and cancelled on cleanup. */
    private BukkitTask ghastVolleyTask;

    /** 1-tick task driving tickHeavyChasers() (4 Giant kinds + Iron Golem targeting / Giant walk + melee). */
    private BukkitTask heavyChaserTask;

    public GameManager(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
        // R4-03e: the former ZombieManager constructor created the Blaze fireball
        // PDC key before any zombie service was installed. GameManager now owns it
        // directly; the key is still created before every service construction.
        this.blazeFireballKey = new NamespacedKey(plugin, "aa_blaze_fireball");
        this.hudService = new HudService(this);
        this.mapService = new MapService(this);
        this.weaponFxService = new WeaponFxService(this);
        this.weaponSkillService = new WeaponSkillService(this, weaponFxService);
        this.weaponCombatService = new WeaponCombatService(this, weaponFxService, weaponSkillService);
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
        this.settingsMenu = new GameSettingsMenu(this, plugin);
        this.loadoutProtection = new LoadoutProtectionListener(this, weaponItems, skillItems, settingsMenu);
        this.practiceDummies = new PracticeDummyManager(this, plugin);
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
        return countdownLeft;
    }

    @Override
    public boolean roundTransitionPending() {
        return roundTransitionPending;
    }

    @Override
    public int wavesSpawned() {
        return wavesSpawned;
    }

    @Override
    public int wavesTotal() {
        return wavesTotal;
    }

    @Override
    public PlayerHud hud(final UUID playerId) {
        return huds.get(playerId);
    }

    @Override
    public void putHud(final UUID playerId, final PlayerHud hud) {
        huds.put(playerId, hud);
    }

    @Override
    public Long actionBarUntil(final UUID playerId) {
        return actionBarUntil.get(playerId);
    }

    @Override
    public void clearActionBarUntil(final UUID playerId) {
        actionBarUntil.remove(playerId);
    }

    @Override
    public boolean hudInteractionHint(final UUID playerId) {
        // R4-02: the map-layer hint lives in MapService (formerly the MapRuntime
        // override). HudService -> HudHost.hudInteractionHint -> here ->
        // MapService.hasInteractionHint; no base hook, no recursion.
        return mapService.hasInteractionHint(playerId);
    }

    // ---------------------------------------------------------- R4-02 Map host
    //
    // MapRuntime is no longer a superclass: the map-layer instance state and
    // behaviour live in the single runtime.map.MapService assigned above
    // (after hudService). GameManager implements its MapHost port; every method
    // below returns the existing live container / delegates to the existing
    // super helper. No state is copied. The live containers (blockChanges,
    // windowRuntimes, ...) stay the single authority in GameRuntimeBase.

    @Override
    public void feedback(final Player player, final LocalizedText.LocalizedLine line) {
        super.feedback(player, line);
    }

    @Override
    public void sendGoldChat(final Player player, final long gold, final boolean critical) {
        super.sendGoldChat(player, gold, critical);
    }

    @Override
    public void playWorldSound(final Location location, final Sound sound,
                               final float volume, final float pitch) {
        super.playWorldSound(location, sound, volume, pitch);
    }

    @Override
    public double windowBreakRadius() {
        return windowBreakRadius;
    }

    @Override
    public List<BlockChange> blockChanges() {
        return blockChanges;
    }

    @Override
    public Set<BlockPos> recordedChanges() {
        return recordedChanges;
    }

    /**
     * Live mutable window map for the map layer. Distinct from
     * {@link #windowRuntimes()} (the read-only admin-debug view returning
     * {@code Collections.unmodifiableMap(windowRuntimes)}).
     */
    @Override
    public Map<String, WindowRuntime> liveWindowRuntimes() {
        return windowRuntimes;
    }

    @Override
    public Map<String, UUID> doorHolograms() {
        return doorHolograms;
    }

    @Override
    public List<UUID> componentDisplays() {
        return componentDisplays;
    }

    @Override
    public List<ComponentLabel> componentLabels() {
        return componentLabels;
    }

    @Override
    public List<ArmorDisplay> armorDisplays() {
        return armorDisplays;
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
        super.updateXpBar(player, gp, now);
    }

    @Override
    public void handleDoorClick(final Player player, final GamePlayer gp, final DoorDefinition door) {
        super.handleDoorClick(player, gp, door);
    }

    @Override
    public Optional<DoorDefinition> doorForInteraction(final BlockPos pos) {
        return super.doorForInteraction(pos);
    }

    @Override
    public ComponentDefinition floatingShopLookingAt(final Player player, final double reach) {
        return super.floatingShopLookingAt(player, reach);
    }

    @Override
    public void applyKnockback(final Player attacker, final LivingEntity target, final double strength) {
        super.applyKnockback(attacker, target, strength);
    }

    @Override
    public boolean isZombieOrOwnedProjectile(final Entity damager) {
        return super.isZombieOrOwnedProjectile(damager);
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
        return super.isInstaKillActiveFor(target, now);
    }

    @Override
    public double withInstaKill(final LivingEntity target, final double baseDamage, final long now) {
        return super.withInstaKill(target, baseDamage, now);
    }

    @Override
    public long awardWeaponHitGoldFor(final Player player, final LivingEntity target,
                                      final long baseGold, final long now) {
        return super.awardWeaponHitGoldFor(player, target, baseGold, now);
    }

    @Override
    public void sendGoldChat(final Player player, final long gold, final boolean critical, final String sourceTag) {
        super.sendGoldChat(player, gold, critical, sourceTag);
    }

    @Override
    public void tickRainbowArmor() {
        fxOperations.tickRainbowArmor();
    }

    @Override
    public Map<UUID, Long> burnUntil() {
        return burnUntil;
    }

    @Override
    public Set<UUID> internalDamageVictims() {
        return internalDamageVictims;
    }

    @Override
    public Set<UUID> activeBursts() {
        return activeBursts;
    }

    @Override
    public Set<BukkitTask> burstTasks() {
        return burstTasks;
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
        super.feedback(player, message, color);
    }

    @Override
    public List<Player> onlineParticipants() {
        return super.onlineParticipants();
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
        return super.breakWindowBoardAt(runtime, index);
    }

    /** Live unmodifiable view of the runtime's existing window map (never a copy). */
    @Override
    public Map<String, WindowRuntime> windowRuntimes() {
        return Collections.unmodifiableMap(windowRuntimes);
    }

    /** Admin-only M2 verification helper: adds gold directly. */
    public void debugGold(final CommandSender sender, final String playerName, final long amount) {
        adminDebugService.debugGold(sender, playerName, amount);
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
    private static void reply(final CommandSender sender, final NamedTextColor color,
                              final String en, final String zh) {
        LocalizedText.send(sender, lang -> Component.text(TextLang.pick(lang, en, zh), color));
    }

    /** Formatted bilingual reply; placeholders are {@code {0}}, {@code {1}}, ... */
    private static void replyf(final CommandSender sender, final NamedTextColor color,
                               final String en, final String zh, final Object... args) {
        LocalizedText.send(sender, lang -> Component.text(TextLang.fmt(lang, en, zh, args), color));
    }


    /**
     * Package-visible override so M4Runtime/QuickMenu (same package) can sync
     * perk effects through the GameManager facade.
     */
    @Override
    public void syncPerkEffects(final Player player, final GamePlayer gp) {
        super.syncPerkEffects(player, gp);
    }

    /** Settings-item interaction runs before the normal COUNTDOWN right-click gate. */
    @Override
    public void handleInteract(final PlayerInteractEvent event) {
        if (tryUseLobbyBed(event)) {
            return;
        }
        if (settingsMenu.handleInteract(event)) {
            return;
        }
        super.handleInteract(event);
    }

    public GameSettingsMenu settingsMenu() {
        return settingsMenu;
    }

    public LoadoutProtectionListener loadoutProtection() {
        return loadoutProtection;
    }

    public PracticeDummyManager practiceDummies() {
        return practiceDummies;
    }

    public UUID difficultyLeaderId() {
        return difficultyLeaderId;
    }

    public int initialPartySize() {
        return initialPartySize;
    }

    /**
     * Applies the session's EZ/Normal/RIP world difficulty to the active game
     * world. The vanilla HARD difficulty supplies the requested 1.5x monster
     * damage for non-player mob attacks/projectiles; no additional global
     * player-damage multiplier is layered on top.
     */
    public void applySessionWorldDifficulty() {
        if (activeWorld == null || session == null) {
            return;
        }
        activeWorld.setDifficulty(switch (session.getDifficulty()) {
            case EZ -> Difficulty.EASY;
            case NORMAL -> Difficulty.NORMAL;
            case RIP -> Difficulty.HARD;
        });
    }

    /** Restores the difficulty captured before the session (if we changed it). */
    private void restoreWorldDifficulty() {
        if (activeWorld != null && worldDifficultyBeforeSession != null) {
            activeWorld.setDifficulty(worldDifficultyBeforeSession);
        }
        worldDifficultyBeforeSession = null;
    }

    /** Map-specific difficulty gate shared by the settings menu and click handler. */
    public boolean canChooseDifficulty(final Player player, final GameDifficulty target) {
        return player != null && session != null && MapDifficultyRules.canSelect(
                session.getMapId(), target, player.getUniqueId(), difficultyLeaderId,
                initialPartySize, session.getPlayers().size(), session.getDifficulty(),
                session.isDifficultyLocked());
    }

    /** Hitscan may hit tracked session zombies and the two COUNTDOWN practice dummies. */
    @Override
    protected boolean isHitscanTarget(final org.bukkit.entity.Entity entity) {
        return super.isHitscanTarget(entity)
                || (practiceDummies != null && practiceDummies.isDummy(entity));
    }

    /**
     * Implements the captured Guide link {@code /hidetutorials}: toggles the
     * preparation Guide in slot 1 and remembers the choice for this server run.
     */
    public boolean toggleGuideHidden(final Player player) {
        if (player == null) {
            return false;
        }
        final UUID id = player.getUniqueId();
        if (hiddenGuides.remove(id)) {
            if (session != null && session.getPhase() == GamePhase.COUNTDOWN
                    && session.getPlayer(id) != null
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
        if (session != null && session.getPhase() == GamePhase.COUNTDOWN
                && session.getPlayer(id) != null
                && HotbarPlaceholders.tagOf(player.getInventory().getItem(HotbarLayout.MELEE_SLOT))
                        == HotbarPlaceholders.Tag.GUIDE) {
            player.getInventory().setItem(HotbarLayout.MELEE_SLOT, null);
        }
        player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                "The Guide book is hidden.",
                "已隐藏指南书。"), NamedTextColor.YELLOW));
        return true;
    }

    // ------------------------------------------------- pre-game return bed

    /** Intercepts right-click on the COUNTDOWN-only "Return to Lobby" bed. */
    private boolean tryUseLobbyBed(final PlayerInteractEvent event) {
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
        if (session == null || session.getPhase() != GamePhase.COUNTDOWN
                || session.getPlayer(player.getUniqueId()) == null) {
            return true;
        }
        requestReturnToLobby(player);
        return true;
    }

    /** Starts the fixed 3-second countdown before the player is sent to the lobby. */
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
        lobbyReturnTasks.put(id, Bukkit.getScheduler().runTaskLater(plugin,
                () -> finishReturnToLobby(player), PreGameRules.RETURN_TO_LOBBY_DELAY_TICKS));
    }

    private void finishReturnToLobby(final Player player) {
        final UUID id = player.getUniqueId();
        lobbyReturnTasks.remove(id);
        if (session == null || session.getPhase() != GamePhase.COUNTDOWN
                || session.getPlayer(id) == null) {
            return;
        }
        leaveCountdownToLobby(player);
    }

    /**
     * Removes one COUNTDOWN participant from the active session, restores their
     * pre-join snapshot (inventory/stats/scoreboard) and sends them to the
     * configured lobby spawn. Remaining participants keep their preparation
     * countdown; if nobody is left, the whole session is cleaned up.
     */
    private void leaveCountdownToLobby(final Player player) {
        final UUID id = player.getUniqueId();
        if (session == null || session.getPhase() != GamePhase.COUNTDOWN) {
            return;
        }
        settingsMenu.releaseFor(player);
        if (session.removePlayer(id) == null) {
            return;
        }
        settingsMenu.refreshOpenMenus();
        final PlayerSnapshot snapshot = snapshots.remove(id);
        huds.remove(id);
        clearPowerUpBars(id);
        restoreTabNames();
        final Location lobby = worldManager.getSpawn("lobby");
        if (snapshot != null) {
            snapshot.restore(player, lobby);
        } else if (lobby != null) {
            player.teleport(lobby);
        }
        player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                "Returned to the lobby.", "已返回大厅。"), NamedTextColor.GREEN));
        if (session.getPlayers().isEmpty()) {
            cleanupSession("all players returned to lobby during preparation");
            return;
        }
        broadcast(lang -> Component.text(TextLang.fmt(lang,
                "{0} returned to the lobby during preparation.",
                "{0} 在准备阶段返回了大厅。", player.getName()), NamedTextColor.YELLOW));
        updateHud();
    }

    private void cancelLobbyReturnTasks() {
        for (final BukkitTask task : lobbyReturnTasks.values()) {
            cancelTask(task);
        }
        lobbyReturnTasks.clear();
    }

    private void cancelLobbyReturnTask(final UUID id) {
        final BukkitTask task = lobbyReturnTasks.remove(id);
        if (task != null) {
            cancelTask(task);
        }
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
        maps.clear();
        List<String> configured = plugin.getConfig().getStringList("maps");
        if (configured == null || configured.isEmpty()) {
            configured = List.of("aa");
        }
        final MapRegistry registry = MapRegistry.loadAll(configured, plugin::getResource,
                warning -> plugin.getLogger().warning(warning));
        maps.putAll(registry.loaded());
        for (final MapDefinition definition : registry.loaded().values()) {
            plugin.getLogger().info("Loaded map '" + definition.id() + "': spawn="
                    + definition.spawn() + " (confirmed=" + definition.spawnConfirmed() + ")"
                    + ", doors=" + definition.doors().size()
                    + ", windows=" + definition.windows().size()
                    + ", spawn-points=" + definition.spawnPoints().size()
                    + ", rounds=" + definition.rounds(GameDifficulty.NORMAL).size());
        }
        if (!maps.containsKey("aa")) {
            plugin.getLogger().warning("map 'aa' is not loaded; AA gameplay is unavailable");
        }
    }

    public boolean isGameMap(final String rawKey) {
        return rawKey != null && maps.containsKey(rawKey.trim().toLowerCase(Locale.ROOT));
    }

    public boolean hasActiveSession() {
        return session != null;
    }

    public boolean isParticipant(final UUID uuid) {
        return session != null && uuid != null && session.getPlayer(uuid) != null;
    }

    public Location activeSpawn() {
        return activeSpawn == null ? null : activeSpawn.clone();
    }

    /**
     * M4 power-up drop lifetime in seconds from
     * {@code game.power-up-drop-lifetime-seconds} (clamped 5..300). Used by the
     * AA fixed-round schedule in PowerUpService for its round-start drops.
     */
    public int powerUpDropLifetimeSeconds() {
        return powerUpDropLifetimeSeconds;
    }

    // Package-private accessors used by M4Runtime (same package, no Bukkit
    // public API surface added to the plugin's command-facing class).
    public GameSession currentSession() {
        return session;
    }

    public MapDefinition currentMap() {
        return activeMap;
    }

    public World activeWorld() {
        return activeWorld;
    }

    /**
     * The M4 component runtime, which is also a Bukkit {@link Listener} for its
     * own events (lucky-chest claim clicks, machine menu inventory clicks,
     * power-up pickups, revive armor-stand clicks). {@code ZombiesAAPlugin}
     * registers it via this accessor.
     */
    public M4Runtime m4Runtime() {
        return m4Runtime;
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

    // ----------------------------------------------------------- start/stop

    /**
     * Starts an AA session for the given players. All validation is done before
     * any player is changed, so failure leaves the server untouched.
     */
    public boolean startGame(final CommandSender sender, final String rawKey, final List<UUID> requested) {
        if (session != null) {
            replyf(sender, NamedTextColor.RED,
                    "A game is already running ({0}, round {1}). Use /zombies stop first.",
                    "已有对局正在进行（{0}，第 {1} 回合）。请先使用 /zombies stop。",
                    session.getMapId(), session.getDisplayRound());
            return false;
        }
        final String key = rawKey == null ? "" : rawKey.trim().toLowerCase(Locale.ROOT);
        final MapDefinition definition = maps.get(key);
        if (definition == null) {
            replyf(sender, NamedTextColor.RED,
                    "Unknown game map '{0}' (AA gameplay config is not loaded).",
                    "未知游戏地图“{0}”（AA 玩法配置未加载）。", rawKey);
            return false;
        }
        if (requested == null || requested.isEmpty()) {
            reply(sender, NamedTextColor.RED,
                    "No players to start the game with.", "没有可用于开局的玩家。");
            return false;
        }
        final List<Player> players = new ArrayList<>();
        final Set<UUID> seen = new LinkedHashSet<>();
        for (final UUID id : requested) {
            if (id == null || !seen.add(id)) {
                continue;
            }
            final Player online = Bukkit.getPlayer(id);
            if (online == null || !online.isOnline()) {
                replyf(sender, NamedTextColor.RED,
                        "Player is not online: {0}", "玩家不在线：{0}", id);
                return false;
            }
            players.add(online);
        }
        if (players.isEmpty()) {
            reply(sender, NamedTextColor.RED,
                    "No players to start the game with.", "没有可用于开局的玩家。");
            return false;
        }
        if (players.size() > definition.maxPlayers()) {
            replyf(sender, NamedTextColor.RED,
                    "Too many players: {0} > max {1}.",
                    "玩家过多：{0} > 上限 {1}。", players.size(), definition.maxPlayers());
            return false;
        }
        initialPartySize = players.size();
        difficultyLeaderId = sender instanceof Player host
                && players.stream().anyMatch(candidate ->
                        candidate.getUniqueId().equals(host.getUniqueId()))
                ? host.getUniqueId() : null;
        if (definition.spawnPoints().isEmpty()) {
            replyf(sender, NamedTextColor.RED,
                    "Map '{0}' has no zombie spawn points configured; refusing to start.",
                    "地图“{0}”没有配置僵尸出生点，拒绝开局。", key);
            return false;
        }
        final World world = Bukkit.getWorld(definition.world());
        if (world == null) {
            replyf(sender, NamedTextColor.RED,
                    "Map '{0}' world is not loaded: {1}",
                    "地图“{0}”的世界未加载：{1}", key, definition.world());
            return false;
        }
        final Difficulty previousWorldDifficulty = world.getDifficulty();
        final SpawnPos spawnPos = definition.spawn();
        final Location spawn = new Location(world, spawnPos.x(), spawnPos.y(), spawnPos.z(),
                spawnPos.yaw(), spawnPos.pitch());

        readTimingConfig();
        // A brand-new game never inherits a previous game's /rejoin loadouts.
        rejoinInventories.clear();
        try {
            // Load the chunks synchronously so the first spawn/teleport is deterministic.
            world.getChunkAt(spawn);
            for (final SpawnPointDefinition point : definition.spawnPoints()) {
                world.getChunkAt(new Location(world, point.x(), point.y(), point.z()));
            }
            for (final Player player : players) {
                snapshots.put(player.getUniqueId(), PlayerSnapshot.capture(player));
            }
            final List<GamePlayer> corePlayers = new ArrayList<>();
            for (final Player player : players) {
                preparePlayer(player, spawn);
                corePlayers.add(new GamePlayer(player.getUniqueId(), player.getName()));
            }
            activeMap = definition;
            activeWorld = world;
            restoreDoorBlocks();
            activeSpawn = spawn.clone();
            session = new GameSession(key, corePlayers);
            worldDifficultyBeforeSession = previousWorldDifficulty;
            applySessionWorldDifficulty();
            if (countdownSeconds > 0) {
                // Preparation uses its own loadout, not the in-game preset:
                // slot 1 Guide (blank), slot 2 Pistol (10/999, usable), centre
                // slot Settings (added by beginCountdown below).
                for (final Player player : players) {
                    applyPreGameLoadout(player, session.getPlayer(player.getUniqueId()));
                }
            }
            windowRuntimes.clear();
            nextWindowBreak.clear();
            burnUntil.clear();
            internalDamageVictims.clear();
            pendingArmorBypass.clear();
            actionBarUntil.clear();
            roundTransitionPending = false;
            initWindowRuntimes();
            cleanupArenaDecor();
            startHudTask();
            final MapIntroProfile startIntro = currentMapRules().intro();
            broadcast(players, lang -> Component.text(TextLang.fmt(lang,
                    "{0}: {1} player(s) starting at {2}.",
                    "{0}：{1} 名玩家正在开始游戏（地图：{2}）。",
                    startIntro.mapName(lang),
                    corePlayers.size(),
                    startIntro.mapName(lang)),
                    NamedTextColor.GOLD));
            if (countdownSeconds <= 0) {
                beginRunningRoundOne();
            } else {
                beginCountdown();
            }
            return true;
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.SEVERE, "Failed to start AA session; rolling back", ex);
            abortSetup();
            reply(sender, NamedTextColor.RED,
                    "Failed to start the game (see server log).",
                    "游戏启动失败（请查看服务器日志）。");
            return false;
        }
    }

    /** Admin stop: cleanup immediately. */
    public void stopGame(final CommandSender sender) {
        if (session == null) {
            reply(sender, NamedTextColor.YELLOW,
                    "No active game to stop.", "当前没有可停止的对局。");
            return;
        }
        final List<Player> online = onlineParticipants();
        broadcast(online, lang -> Component.text(TextLang.pick(lang,
                "Game stopped by an admin. Returning everyone to the lobby.",
                "管理员已停止游戏。正在将所有人送回大厅。"), NamedTextColor.YELLOW));
        cleanupSession("admin stop");
        reply(sender, NamedTextColor.GREEN,
                "Stopped the active game and cleaned up.", "已停止当前对局并完成清理。");
    }

    /** Called from onDisable: restore blocks/inventories, cancel tasks, remove zombies. */
    public void shutdown() {
        cancelLobbyReturnTasks();
        practiceDummies.removeAll();
        if (session != null) {
            cleanupSession("plugin disable");
        } else {
            cancelTask(countdownTask);
            countdownTask = null;
            cancelTask(hudTask);
            hudTask = null;
            cancelTask(reloadBarTask);
            reloadBarTask = null;
            // 2026-12-20: cancels the 2-tick merged power-up bossbar refresh too.
            clearPowerUpBars();
            cancelBurstTasks();
            cancelTask(roundTask);
            roundTask = null;
            cancelTask(gameOverTask);
            gameOverTask = null;
            cancelTask(windowRepairTask);
            windowRepairTask = null;
            cancelTask(ghastVolleyTask);
            ghastVolleyTask = null;
            cancelTask(heavyChaserTask);
            heavyChaserTask = null;
            resetWaveState();
        }
    }

    /**
     * Session end: drop every saved /rejoin loadout before the normal cleanup
     * runs (the snapshots of the players still in the game are restored by the
     * superclass as usual).
     */
    public void cleanupSession(final String reason) {
        restoreWorldDifficulty();
        rejoinInventories.clear();
        difficultyLeaderId = null;
        initialPartySize = 1;
        cancelLobbyReturnTasks();
        practiceDummies.removeAll();
        settingsMenu.closeAll();
        // task-42: give every participant their plain Tab name back before the
        // superclass restores snapshots and drops the session (covers game
        // over end, /zombies stop, plugin disable, last-player quit and the
        // countdown-cancel path).
        restoreTabNames();
        cleanupOperations.cleanupSession(reason);
    }

    /** Failed start rollback: nothing saved for /rejoin may outlive the attempt. */
    public void abortSetup() {
        restoreWorldDifficulty();
        rejoinInventories.clear();
        difficultyLeaderId = null;
        initialPartySize = 1;
        cancelLobbyReturnTasks();
        practiceDummies.removeAll();
        settingsMenu.closeAll();
        // task-42: also undo any Tab names written before the rollback.
        restoreTabNames();
        cleanupOperations.abortSetup();
    }

    /** Prints a deterministic, RCON-friendly status snapshot. */
    public void sendStatus(final CommandSender sender) {
        for (final String line : statusLines()) {
            send(sender, line, NamedTextColor.GRAY);
        }
    }

    public List<String> statusLines() {
        final List<String> lines = new ArrayList<>();
        if (session == null) {
            lines.add("GAME_STATUS=IDLE");
            return lines;
        }
        lines.add("GAME_STATUS=" + session.getPhase() + " MAP=" + session.getMapId()
                + " ROUND=" + session.getDisplayRound()
                + " ROUND_TABLE=" + session.getRound()
                + " ZOMBIES_LEFT=" + session.getRemainingZombies()
                + " VICTORY=" + session.isVictory());
        lines.add("GAME_TIMING countdown=" + countdownSeconds + " round_gap=" + roundGapSeconds
                + " game_over_delay=" + gameOverDelaySeconds
                + " round_transition_pending=" + roundTransitionPending);
        final GameplayPreset preset = session.getRuleSet().preset();
        final StringBuilder enabledOptions = new StringBuilder();
        for (final GameplayOption option : GameplayOption.values()) {
            if (!session.getGameplayOptions().isEnabled(option)) {
                continue;
            }
            if (enabledOptions.length() > 0) {
                enabledOptions.append(',');
            }
            enabledOptions.append(option.getId());
        }
        lines.add("GAME_RULES preset=" + (preset == null ? "custom" : preset.getId())
                + " difficulty=" + session.getDifficulty().getId()
                + " enabled=" + enabledOptions);
        for (final GamePlayer gp : session.getPlayers()) {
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
                    + " perks=" + perkSummary(gp)
                    + " armor=" + (gp.getArmorTier() == null ? "none" : gp.getArmorTier().getId())
                    + " extra_health_tier=" + gp.getExtraHealthTier()
                    + " ultimate_perk_tier=" + gp.getUltimatePerkTier()
                    + " max_health=" + formatDamage(gp.getMaxHealth())
                    + " skill=" + (gp.getSkill() == null ? "none" : gp.getSkill().getId())
                    + " skill_cooldown_ms=" + gp.getSkillCooldownRemainingMillis(now));
            if (online != null) {
                final StringBuilder loadout = new StringBuilder();
                for (int slot = 0; slot < 9; slot++) {
                    final ItemStack item = online.getInventory().getItem(slot);
                    if (item == null || item.getType().isAir()) {
                        continue;
                    }
                    final WeaponType weapon = weaponItems.weaponOf(item);
                    final SkillType skill = weapon == null ? skillItems.skillOf(item) : null;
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
            final long remaining = session.getPowerUpRemainingMillis(type, System.currentTimeMillis());
            if (remaining > 0L) {
                if (powerUps.length() > 0) {
                    powerUps.append(',');
                }
                powerUps.append(type.getId()).append(':').append(remaining).append("ms");
            }
        }
        lines.add("GAME_COMPONENTS power=" + session.isPowerOn()
                + " active_powerups=" + (powerUps.length() == 0 ? "none" : powerUps)
                + " dragons_wrath_uses=" + session.getDragonsWrathUses()
                + " dragons_wrath_next_cost=" + session.getDragonsWrathCost()
                + " bonus_gold_used=" + session.hasUsedBonusGold()
                + " pending_powerup_drops=" + m4Runtime.pendingPowerUpDrops());
        for (final ComponentDefinition component : activeMap.components()) {
            lines.add("GAME_COMPONENT " + component.id() + " type=" + component.type().getId()
                    + " trigger=" + component.trigger()
                    + (component.type() == io.github.zombiesaa.components.ComponentType.LUCKY_CHEST
                    ? " uses=" + session.getLuckyChestUses(component.id()) + "/" + component.uses()
                    + " cost=" + session.getLuckyChestCost(component.cost(), System.currentTimeMillis())
                    : ""));
        }
        for (final DoorDefinition door : activeMap.doors()) {
            lines.add("GAME_DOOR " + door.id() + " open=" + session.isDoorOpen(door.id())
                    + " cost=" + door.cost() + " trigger=" + door.trigger());
        }
        for (final WindowDefinition window : activeMap.windows()) {
            final WindowRuntime rt = windowRuntimes.get(window.id());
            lines.add("GAME_WINDOW " + window.id() + " broken=" + session.getBrokenBoards(window.id())
                    + " intact_boards=" + (rt == null ? 0 : rt.remainingIntact())
                    + "/" + (rt == null ? 0 : rt.totalBoards()));
        }
        lines.add("GAME_RUNTIME zombies=" + zombies.size() + " block_changes=" + blockChanges.size()
                + " snapped_players=" + snapshots.size() + " burning=" + burnUntil.size());
        return lines;
    }

    /**
     * Player-free runtime self-test (admin command). Only allowed while no
     * session is active so its temporary block/entity checks cannot collide
     * with live gameplay.
     */
    public boolean runRuntimeSelfTest(final CommandSender sender) {
        if (session != null) {
            reply(sender, NamedTextColor.RED,
                    "Stop the active game before running /zombies selftest.",
                    "请先停止当前对局，再运行 /zombies selftest。");
            return false;
        }
        final MapDefinition definition = maps.get("aa");
        if (definition == null) {
            reply(sender, NamedTextColor.RED,
                    "AA map config is not loaded.", "AA 地图配置未加载。");
            return false;
        }
        final World world = Bukkit.getWorld(definition.world());
        if (world == null) {
            replyf(sender, NamedTextColor.RED,
                    "AA world is not loaded: {0}", "AA 世界未加载：{0}", definition.world());
            return false;
        }
        final List<String> lines;
        try {
            lines = RuntimeSelfTestBridge.run(definition, world, weaponItems, zombieKey);
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "Runtime self-test aborted unexpectedly", ex);
            send(sender, "RUNTIME_SELFTEST_ABORTED " + ex, NamedTextColor.RED);
            return false;
        }
        boolean allPass = true;
        for (final String line : lines) {
            plugin.getLogger().info(line);
            send(sender, line, line.contains("=FAIL") ? NamedTextColor.RED : NamedTextColor.GRAY);
            if (line.contains("=FAIL") || line.contains("FAIL=") && !line.endsWith("FAIL=0")) {
                allPass = false;
            }
        }
        return allPass;
    }

    // -------------------------------------------------------------- countdown

    private void readTimingConfig() {
        // 2026-12-20 feedback ("游戏开始 intro 准备阶段(30s)"): the default
        // countdown is now the 30 s opening intro/preparation phase; allowed
        // range 0..120, where 0 skips the intro and starts round 1 at once.
        countdownSeconds = clampInt(plugin.getConfig().getInt("game.countdown-seconds", 30), 0, 120);
        roundGapSeconds = clampInt(plugin.getConfig().getInt("game.round-gap-seconds", 3), 0, 60);
        gameOverDelaySeconds = clampInt(plugin.getConfig().getInt("game.game-over-delay-seconds", 3), 0, 60);
        windowBreakIntervalMillis = (long) (Math.max(0.25,
                plugin.getConfig().getDouble("game.window-break-interval-seconds", 1.5)) * 1000.0);
        windowBreakRadius = Math.max(0.5,
                plugin.getConfig().getDouble("game.window-break-radius", WINDOW_BREAK_RADIUS_DEFAULT));
        // 2026-12-20 15:0x user ruling: the three core power-ups (Insta Kill /
        // Max Ammo / Shopping Spree) follow the fixed-round schedule
        // (PowerUpScheduleRules, three independently locked patterns); the
        // per-kill random drop only produces Double Gold / Carpenter / Bonus
        // Gold and is enabled by default at 0.10. See config.yml.
        powerUpDropChance = Math.max(0.0, Math.min(1.0,
                plugin.getConfig().getDouble("game.power-up-drop-chance", 0.10)));
        powerUpDropLifetimeSeconds = clampInt(
                plugin.getConfig().getInt("game.power-up-drop-lifetime-seconds", 30), 5, 300);
    }

    private void beginCountdown() {
        countdownLeft = countdownSeconds;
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
        introQuoteIndex = ThreadLocalRandom.current().nextInt(currentMapRules().intro().quoteCount());
        showIntroTitle();
        // 2026-12-20 09:34 feedback ("剩余5s时 左下角会进行倒计时 20s 15s 10s 会各自
        // 发一次"; 10:04 correction "将15s的挡位删掉"): chat countdown only at
        // countdownLeft = 20, 10, then 5..1 every second (15 is silent). The
        // initial value announces only if it is itself one of those seconds
        // (e.g. a 10 s countdown); 30/60 s starts stay silent until 20 s.
        if (GameIntroText.isCountdownAnnouncementSecond(countdownLeft)) {
            broadcastIntroStart();
        }
        // Initial tick only inside the final 5 seconds (a short countdown <= 5 s
        // still starts ticking right away; a 30 s intro is silent until 5 s).
        if (GameIntroText.isCountdownTickSoundSecond(countdownLeft)) {
            playCountdownTick();
        }
        updateHud();
        countdownTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (session == null || cleaningUp) {
                cancelTask(countdownTask);
                countdownTask = null;
                return;
            }
            countdownLeft--;
            if (countdownLeft > 0) {
                // 2026-12-20 09:23 feedback ("最后5s才会有打板的音效"):
                // BLOCK_NOTE_BLOCK_HAT only for countdownLeft = 5,4,3,2,1.
                if (GameIntroText.isCountdownTickSoundSecond(countdownLeft)) {
                    playCountdownTick();
                }
                // 2026-12-20 09:34: chat countdown at 20/10 once (15 s slot removed
                // 10:04), then 5/4/3/2/1 every second (same sentence for 5..1, [remake]).
                if (GameIntroText.isCountdownAnnouncementSecond(countdownLeft)) {
                    broadcastIntroStart();
                }
                updateHud();
            } else {
                cancelTask(countdownTask);
                countdownTask = null;
                beginRunningRoundOne();
            }
        }, 20L, 20L);
    }

    /**
     * Sends the ONE countdown title: red {@code Zombies} (en) / {@code 僵尸末日}
     * (zh) over a gray subtitle quote picked for this game
     * ({@link #introQuoteIndex}), each player in their own client language.
     * 2026-12-20 09:xx user feedback ("intro text 大约只会存在 4s 左右"): the
     * title exists for about 4.0 s only — 500 ms fade-in / 3000 ms stay /
     * 500 ms fade-out ({@link GameIntroText#introTitleTiming(int)}); a
     * countdown shorter than 4 s caps the total to the remaining countdown.
     * It is never re-sent; the sidebar and PINK bossbar stay for the whole
     * countdown.
     */
    private void showIntroTitle() {
        final GameIntroText.TitleTiming timing = GameIntroText.introTitleTiming(countdownLeft);
        final MapIntroProfile intro = currentMapRules().intro();
        final Title.Times times = Title.Times.times(
                Duration.ofMillis(timing.fadeInMillis()),
                Duration.ofMillis(timing.stayMillis()),
                Duration.ofMillis(timing.fadeOutMillis()));
        for (final Player player : onlineParticipants()) {
            final String lang = GameIntroText.languageFor(player.locale());
            final Title shown = Title.title(
                    Component.text(intro.title(lang), NamedTextColor.RED),
                    Component.text(intro.quoteFor(lang, introQuoteIndex), NamedTextColor.GRAY),
                    times);
            player.showTitle(shown);
        }
    }

    /**
     * One chat countdown line per online participant in their own language:
     * {@code The game starts in N seconds!} (en) / {@code 游戏将在N秒后开始！} (zh),
     * N = the current {@code countdownLeft}. Called only when
     * {@link GameIntroText#isCountdownAnnouncementSecond(int)} holds (20, 10
     * once each, then 5, 4, 3, 2, 1 every second; the 15 s slot was removed on
     * 2026-12-20 10:04), both at the initial value and after each one-second
     * decrement.
     */
    private void broadcastIntroStart() {
        final MapIntroProfile intro = currentMapRules().intro();
        for (final Player player : onlineParticipants()) {
            final String lang = GameIntroText.languageFor(player.locale());
            player.sendMessage(Component.text(intro.startBroadcast(lang, countdownLeft),
                    NamedTextColor.YELLOW));
        }
    }

    /**
     * One BLOCK_NOTE_BLOCK_HAT countdown tick (volume 1.0, pitch 1.0, [remake])
     * for every online participant; called only for the final 5 seconds
     * ({@link GameIntroText#isCountdownTickSoundSecond(int)}).
     */
    private void playCountdownTick() {
        for (final Player player : onlineParticipants()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1.0f, 1.0f);
        }
    }

    private void beginRunningRoundOne() {
        if (session == null || session.getPhase() != GamePhase.COUNTDOWN) {
            return;
        }
        if (!session.markRunning()) {
            return;
        }
        cancelLobbyReturnTasks();
        practiceDummies.removeAll();
        settingsMenu.closeAll();
        // The preparation phase uses a separate Guide + Pistol(10/999) hotbar.
        // Round 1 swaps in the real AA loadout and resets any pre-game shot
        // cooldown/reload so the temporary ammo cannot leak into the match.
        for (final GamePlayer gp : session.getPlayers()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online != null && online.isOnline()) {
                gp.resetPistolForGameStart();
                applyInGameLoadout(online);
            }
        }
        updateHud();
        roundTransitionPending = false;
        applySessionWorldDifficulty();
        // 2026-12-20: the PINK waiting-lobby intro bossbar belongs to COUNTDOWN
        // only; hide it immediately. The red "ROUND 1" title is now shown by
        // ZombieManager.spawnRound for every round (including round 1), so the
        // old duplicate "Alien + Eye Hunter are incoming" subtitle is gone.
        clearIntroBars();
        spawnRound(session.getRound());
    }

    /**
     * 2026-12-20 feedback ("forcestart命令"): ends the COUNTDOWN intro phase
     * immediately and starts round 1. Usable by console or any op — the sender
     * does not have to be a participant; only online participants are
     * broadcast to. Returns {@code false} with a reason when there is no active
     * game or the game is not in COUNTDOWN.
     */
    public boolean forceStart(final CommandSender sender) {
        final String name = sender == null ? "Server" : sender.getName();
        if (session == null) {
            reply(sender, NamedTextColor.RED,
                    "No active game to force start.", "当前没有可强制开始的对局。");
            return false;
        }
        if (session.getPhase() != GamePhase.COUNTDOWN) {
            reply(sender, NamedTextColor.RED,
                    "The game is not in the intro/countdown phase.",
                    "当前对局不在开场倒计时阶段。");
            return false;
        }
        // Cancel the countdown task FIRST so none of its remaining ticks can
        // call beginRunningRoundOne() again; beginRunningRoundOne() itself
        // keeps its phase/markRunning guards for repeated calls.
        cancelTask(countdownTask);
        countdownTask = null;
        countdownLeft = 0;
        plugin.getLogger().info("[game] forcestart by " + name);
        broadcast(lang -> Component.text(name, NamedTextColor.AQUA)
                .append(Component.text(TextLang.pick(lang,
                        " force-started the game!", " 强制开始了游戏！"), NamedTextColor.YELLOW)));
        reply(sender, NamedTextColor.GREEN,
                "Force-started the game.", "已强制开始游戏。");
        beginRunningRoundOne();
        return true;
    }

    // -------------------------------------------------------- rejoin / forcejoin

    /**
     * {@code /rejoin}: puts a participant who quit during RUNNING back into the
     * current game.
     *
     * <p>Allowed only when the sender is a player, an active session exists,
     * the sender is one of its participants ({@code session.getPlayer(uuid) !=
     * null}), the sender is not currently in the game (no snapshot) and the
     * session is RUNNING. COUNTDOWN quits cancel the session and GAME_OVER
     * refuses rejoin. On success the player's session state (gold, kills,
     * weapons/ammo, armor, skill, saved inventory + held slot, perks) is back,
     * the downed/dead flag left by the quit is cleared, and
     * {@code <name> rejoined the game!} is broadcast in gold.</p>
     */
    public boolean rejoin(final CommandSender sender) {
        if (!(sender instanceof final Player player)) {
            reply(sender, NamedTextColor.RED,
                    "Only players can use /rejoin.", "只有玩家可以使用 /rejoin。");
            return false;
        }
        if (session == null) {
            reply(sender, NamedTextColor.RED,
                    "There is no active game to rejoin.", "当前没有可重新加入的对局。");
            return false;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null) {
            reply(sender, NamedTextColor.RED,
                    "You are not a player in the current game.",
                    "你不是当前对局中的玩家。");
            return false;
        }
        if (snapshots.containsKey(player.getUniqueId())) {
            reply(sender, NamedTextColor.YELLOW,
                    "You are already in the game.", "你已经在游戏中了。");
            return false;
        }
        if (session.getPhase() != GamePhase.RUNNING) {
            if (session.getPhase() == GamePhase.GAME_OVER) {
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
        if (activeSpawn == null) {
            reply(sender, NamedTextColor.RED,
                    "The game arena is not ready yet.", "游戏场地尚未就绪。");
            return false;
        }
        restoreRejoiningPlayer(player, gp);
        broadcast(lang -> Component.text(TextLang.fmt(lang,
                "{0} rejoined the game!", "{0} 重新加入了游戏！", gp.getName()),
                NamedTextColor.GOLD));
        return true;
    }

    /**
     * {@code /forcejoin [player]}: joins the active session mid-game.
     *
     * <p>With no argument a player joins as themselves; with an argument (or
     * from the console, which must pass a name) the named online player is
     * used — a non-admin player may only target themselves. COUNTDOWN and
     * RUNNING accept new participants (a COUNTDOWN joiner simply starts with
     * the team); GAME_OVER refuses. A participant who quit earlier goes
     * through the same restore path as {@link #rejoin} (only while RUNNING,
     * restoring their saved inventory), while a brand-new participant is added
     * through {@link GameSession#addPlayer(GamePlayer)} with the default
     * starting loadout. New joiners are refused with "The game is full." once
     * {@code session.getPlayers().size() >= activeMap.maxPlayers()}. A join
     * broadcasts {@code <name> joined the game!} in gold.</p>
     */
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
        if (session == null) {
            reply(sender, NamedTextColor.RED,
                    "There is no active game to join.", "当前没有可加入的对局。");
            return false;
        }
        final UUID id = target.getUniqueId();
        final GamePlayer gp = session.getPlayer(id);
        if (gp != null) {
            if (snapshots.containsKey(id)) {
                replyf(sender, NamedTextColor.YELLOW,
                        "{0} is already in the game.", "{0} 已经在游戏中了。", target.getName());
                return false;
            }
            // Quit earlier in this session: same restore path as /rejoin.
            if (session.getPhase() != GamePhase.RUNNING) {
                if (session.getPhase() == GamePhase.GAME_OVER) {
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
            if (activeSpawn == null) {
                reply(sender, NamedTextColor.RED,
                        "The game arena is not ready yet.", "游戏场地尚未就绪。");
                return false;
            }
            restoreRejoiningPlayer(target, gp);
            broadcast(lang -> Component.text(TextLang.fmt(lang,
                    "{0} rejoined the game!", "{0} 重新加入了游戏！", gp.getName()),
                    NamedTextColor.GOLD));
            if (sender != target) {
                replyf(sender, NamedTextColor.GREEN,
                        "{0} rejoined the game.", "{0} 重新加入了游戏。", gp.getName());
            }
            return true;
        }
        // A brand-new participant.
        if (session.getPhase() == GamePhase.GAME_OVER) {
            reply(sender, NamedTextColor.RED,
                    "The game is over; you can no longer join.",
                    "游戏已经结束，你无法再加入。");
            return false;
        }
        if (activeMap == null || activeSpawn == null) {
            reply(sender, NamedTextColor.RED,
                    "The game arena is not ready yet.", "游戏场地尚未就绪。");
            return false;
        }
        if (session.getPlayers().size() >= activeMap.maxPlayers()) {
            reply(sender, NamedTextColor.RED, "The game is full.", "游戏人数已满。");
            return false;
        }
        snapshots.put(id, PlayerSnapshot.capture(target));
        preparePlayer(target, activeSpawn);
        final GamePlayer joined = new GamePlayer(id, target.getName());
        if (!session.addPlayer(joined)) {
            // Practically unreachable (gp == null was checked above): undo.
            final PlayerSnapshot rollback = snapshots.remove(id);
            if (rollback != null) {
                rollback.restore(target, null);
            }
            replyf(sender, NamedTextColor.RED,
                    "{0} could not be added to the game.",
                    "无法将 {0} 加入游戏。", target.getName());
            return false;
        }
        syncPerkEffects(target, joined);
        if (session.getPhase() == GamePhase.COUNTDOWN) {
            applyPreGameLoadout(target, joined);
            settingsMenu.giveHotbarItem(target);
        }
        updateHud();
        broadcast(lang -> Component.text(TextLang.fmt(lang,
                "{0} joined the game!", "{0} 加入了游戏！", joined.getName()), NamedTextColor.GOLD));
        if (sender != target) {
            replyf(sender, NamedTextColor.GREEN,
                    "{0} joined the game.", "{0} 加入了游戏。", joined.getName());
        }
        return true;
    }

    /**
     * Saves the RUNNING quitter's in-game loadout + perk state before the lobby
     * snapshot restore overwrites the inventory. Only a player who is actually
     * in the game (has a snapshot) is saved: a player who already quit, then
     * logged back into the lobby and quits again, keeps the earlier game
     * save. Quitting again after a rejoin saves the new state.
     */
    private void saveRejoinState(final Player player, final GamePlayer gp) {
        final UUID id = gp.getUuid();
        if (!snapshots.containsKey(id)) {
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

    /**
     * Shared by {@link #rejoin} and {@link #forceJoin} for a participant who
     * quit earlier: captures the player's current lobby state as the new
     * snapshot, clears the downed/dead flag left by the quit, restores the
     * saved perk state and loadout (or keeps preparePlayer's default
     * Knife + Pistol loadout when nothing was saved), re-applies armor/perk
     * effects + max health and rebuilds the HUD.
     */
    private void restoreRejoiningPlayer(final Player player, final GamePlayer gp) {
        final UUID id = gp.getUuid();
        snapshots.put(id, PlayerSnapshot.capture(player));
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
        preparePlayer(player, activeSpawn);
        if (saved != null) {
            final ItemStack[] raw = saved.contents();
            final ItemStack[] copy = new ItemStack[raw.length];
            for (int i = 0; i < raw.length; i++) {
                copy[i] = raw[i] == null ? null : raw[i].clone();
            }
            player.getInventory().setContents(copy);
            player.getInventory().setHeldItemSlot(Math.max(0, Math.min(8, saved.heldSlot())));
        }
        syncPerkEffects(player, gp);
        player.setHealth(gp.getMaxHealth());
        m4Runtime.applyArmor(player, gp);
        if (gp.isDead()) {
            player.setGameMode(GameMode.SPECTATOR);
        }
        // task-43: /rejoin and /forcejoin (existing participant) re-pin hunger
        // after preparePlayer + inventory restore, before the HUD refresh.
        lockHunger(player);
        updateHud();
    }

    // -------------------------------------------------------------- skip round

    /**
     * {@code /skipround [round]} and {@code /zombies skip [round]}: jump the
     * running game to another round through {@link #jumpToRound(int)}, the same
     * wave-scheduler path used by {@code /zombies debug round}.
     *
     * <p>With {@code targetRound == null} the current round is skipped and the
     * next displayed one starts. In EZ/Alien Arcadium the displayed range is
     * 1..75 and displayed 71-75 map to source rounds 101-105 (source 71-100
     * are removed). A displayed round number in the current mode's valid range
     * jumps straight to that round, forward or backward;
     * naming the round the game is already on is a no-op with a yellow hint.
     * Only a RUNNING session can be skipped. A player sender must be a
     * participant of the current game ({@code session.getPlayer(uuid) != null}),
     * unless they hold {@code zombies.admin} (ops); the console is always
     * allowed. Any participant may start a skip without a vote.</p>
     *
     * <p>{@code jumpToRound} cancels pending wave/round tasks (including a
     * {@code startNextRound} queued in the round-clear gap), clears every live
     * zombie and spawns the target round through {@code spawnRound}, so no
     * gold or kill is credited, the cumulative round clock keeps running and
     * the normal red ROUND banner + Wither sound still appear. This method
     * deliberately does not call {@code showTitleAll}, so that banner is not
     * overwritten. On success the team receives a gold chat line in their own
     * client language: {@code Skipped to round N!} / {@code 已跳过至第 N 回合！}.</p>
     */
    public void skipRound(final CommandSender sender, final Integer targetRound) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            reply(sender, NamedTextColor.RED,
                    "There is no running game to skip a round in.",
                    "当前没有进行中的对局，无法跳过回合。");
            return;
        }
        if (sender instanceof final Player player
                && session.getPlayer(player.getUniqueId()) == null
                && !sender.hasPermission("zombies.admin")) {
            reply(sender, NamedTextColor.RED,
                    "Only players in the current game can skip rounds.",
                    "只有当前对局中的玩家可以跳过回合。");
            return;
        }
        final int currentSource = session.getRound();
        final int current = session.getDisplayRound();
        final int max = activeMap == null ? 0 : activeMap.maxRound(session.getDifficulty());
        final int maxDisplay = DifficultyRoundRules.maxDisplayRound(
                session.getMapId(), session.getDifficulty(), max);
        final int targetSource;
        final int targetDisplay;
        if (targetRound == null) {
            // No argument: skip the current round -> the next displayed round.
            // EZ/Alien Arcadium jumps from source 70 to source 101 (display 71).
            targetSource = activeMap == null ? -1
                    : DifficultyRoundRules.nextSourceRound(session.getMapId(),
                            session.getDifficulty(), currentSource, max);
            if (targetSource < 0 || activeMap == null
                    || activeMap.round(targetSource, session.getDifficulty()).isEmpty()) {
                if (activeMap != null && currentSource >= max) {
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
            targetDisplay = DifficultyRoundRules.displayRound(session.getMapId(),
                    session.getDifficulty(), targetSource);
        } else {
            targetDisplay = targetRound;
            targetSource = DifficultyRoundRules.sourceRoundForDisplay(session.getMapId(),
                    session.getDifficulty(), targetRound, max);
            if (targetSource < 0 || activeMap == null
                    || activeMap.round(targetSource, session.getDifficulty()).isEmpty()) {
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
        if (!jumpToRound(targetSource)) {
            replyf(sender, NamedTextColor.RED,
                    "Could not skip to round {0}.", "无法跳过至第 {0} 回合。", targetDisplay);
            return;
        }
        // spawnRound inside jumpToRound has already shown the normal red ROUND
        // banner; only a gold chat line is added here, localised per client.
        for (final Player player : onlineParticipants()) {
            final String language = GameIntroText.languageFor(player.locale());
            final String message = GameIntroText.isChinese(language)
                    ? "已跳过至第 " + targetDisplay + " 回合！"
                    : "Skipped to round " + targetDisplay + "!";
            player.sendMessage(Component.text(message, NamedTextColor.GOLD));
        }
        // Participants already got the broadcast above; console / non-playing
        // admins get a separate green confirmation.
        final boolean senderIsParticipant = sender instanceof final Player player
                && session.getPlayer(player.getUniqueId()) != null;
        if (!senderIsParticipant) {
            replyf(sender, NamedTextColor.GREEN,
                    "Skipped from round {0} to round {1}.",
                    "已从第 {0} 回合跳过至第 {1} 回合。", current, targetDisplay);
        }
    }

    // ------------------------------------------------------------------- HUD

    private void startHudTask() {
        cancelTask(hudTask);
        hudTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSession, HUD_PERIOD_TICKS, HUD_PERIOD_TICKS);
        cancelTask(reloadBarTask);
        reloadBarTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickWeaponItems, 1L, 1L);
        // 2026-12-20 feedback (merged power-up bossbar "Double Gold, Insta Kill - 6.6s"):
        // refresh the single merged bar every 2 ticks so its countdown shows 0.1 s
        // precision; the 10-tick HUD task above alone would only update it every 0.5 s.
        startPowerUpBarTask();
        cancelTask(windowRepairTask);
        windowRepairTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSneakRepairs, 10L, 10L);
        // 2026-12-22: Slime / MagmaCube walking is the ordinary ground
        // MoveControl + PathNavigation lane (installed at spawn by
        // CubeGroundMovement, driven from maintainZombies every 500 ms). This
        // 1-tick task now only runs their manual melee.
        cancelTask(slimeWalkTask);
        slimeWalkTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSlimeWalking, 1L, 1L);
        // 2026-12-20 gap G-05: Ghast triple-fireball volleys. Vanilla AI is off on
        // the stationary Ghasts, so a 1-tick plugin scheduler drives the attack
        // (cadence/damage = FireballRules [remake]); cancelled on every cleanup.
        cancelTask(ghastVolleyTask);
        ghastVolleyTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickGhastVolleys, 1L, 1L);
        // 2026-12-20 15:5x "检查巨人 铁傀儡是否做好了索敌": 1-tick driver for the
        // street-only heavy chasers (4 Giant kinds + Iron Golem). Pins the target
        // to the nearest living participant every tick, direct-drives a pathless
        // Giant and lands the Giant's manual melee (vanilla Giant has no goals).
        cancelTask(heavyChaserTask);
        heavyChaserTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickHeavyChasers, 1L, 1L);
        spawnDoorHolograms();
        spawnComponentDisplays();
    }

    private void tickSession() {
        if (session == null || cleaningUp) {
            return;
        }
        final long now = System.currentTimeMillis();
        if (session.getPhase() == GamePhase.RUNNING) {
            updateComponentLabelVisibility();
            updateArmorDisplays();
            tickInteractionHints();
            for (final GamePlayer gp : session.getPlayers()) {
                if (gp.isDowned()) {
                    continue;
                }
                final Player player = Bukkit.getPlayer(gp.getUuid());
                if (player == null) {
                    continue;
                }
                syncPerkEffects(player, gp);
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
                            0.55f, reloadPitch(type));
                }
            }
            maintainZombies(now);
        }
        m4Runtime.tick(now);
        updateHud();
    }

    /**
     * 2026-12-20 gap G-05: a tagged Ghast fireball (see
     * {@code ZombieManager#isGhastFireball}) must never hurt another session
     * monster (tracked zombie or hidden Chagluglu carrier) — neither by direct
     * hit nor by its explosion — even after its Ghast died, because the generic
     * zombie-owned-projectile guard in
     * {@code WeaponCombat.handleEntityDamageByEntity} requires the shooter to
     * still be a tracked zombie. Player hits fall through to the normal
     * damage -> {@link #handleEntityDamage} / vanilla direct-hit handling.
     */
    @Override
    public void handleEntityDamageByEntity(final EntityDamageByEntityEvent event) {
        if (session != null && !cleaningUp && event.getDamager() instanceof final Fireball fireball
                && isGhastFireball(fireball) && isSessionMonster(event.getEntity())) {
            event.setCancelled(true);
            return;
        }
        super.handleEntityDamageByEntity(event);
        // Task-36: direct Knife / Puncher primary melee never enters
        // damageZombieFromSession. After WeaponCombat has resolved its hit
        // rewards, a player-caused hit on a live tracked Charged Creeper
        // cancels the ordinary damage and self-detonates immediately (the
        // chain is settled inside detonateChargedCreeper).
        if (event != null && !event.isCancelled() && session != null && !cleaningUp
                && session.getPhase() == GamePhase.RUNNING
                && event.getEntity() instanceof LivingEntity living
                && isPlayerCausedDamage(event)
                && isTrackedChargedCreeper(living)) {
            event.setCancelled(true);
            if (event.getDamager() instanceof Player attacker) {
                detonateChargedCreeperOnPlayerHit(attacker, living);
            } else {
                detonateChargedCreeperOnPlayerHit(living);
            }
        }
    }

    /**
     * Task-36 fire immunity: Flamethrower / flame attacks ignite through this
     * hook ({@code WeaponCombat.applyBurn}, called both by FlameStreamBehavior
     * and {@code applyBulletEffects}). Pig Zombie and ordinary Magma Blob
     * (incl. fixed Magma Cubes and chain children sharing kind MAGMA_BLOB)
     * refuse ignition and shed any pre-existing fire immediately; direct
     * non-fire hit damage in damageZombieFromSession is unaffected. Does not
     * alter Mega Magma defence values owned by task-40.
     */
    @Override
    public void applyBurn(final LivingEntity target, final long now) {
        if (target == null) {
            return;
        }
        if (isFireImmuneTarget(target)) {
            if (target.getFireTicks() > 0) {
                target.setFireTicks(0);
            }
            burnUntil.remove(target.getUniqueId());
            return;
        }
        super.applyBurn(target, now);
    }

    /**
     * 2026-12-20 user feedback "还要做好防止怪物内讧": the target layer.
     *
     * <p>Every session monster (all tracked zombies, including the tracked
     * Chagluglu squid, and the hidden Chagluglu carrier zombie) must never
     * acquire another session monster as its mob target. A null target
     * (forget) and a Player / non-session target pass through; the old
     * {@code ZombieAiService.handleEntityTarget} Giant / Iron Golem player-only
     * rule still runs afterwards via the AI service.</p>
     *
     * <p>This covers every vanilla target goal, not just the heavy chasers:
     * the Iron Golem's {@code NearestAttackableTargetGoal<Mob>}, the Zombie /
     * Wither Skeleton {@code NearestAttackableTargetGoal<IronGolem>} and the
     * {@code HurtByTargetGoal} retaliation after a stray projectile hit that
     * caused the historical "Skeleton arrow -> Alien -> Eye Hunter" chain.</p>
     */
    public void handleEntityTarget(final EntityTargetEvent event) {
        if (event == null) {
            return;
        }
        if (session != null && !cleaningUp && isSessionMonster(event.getEntity())) {
            final Entity target = event.getTarget();
            if (target != null && isSessionMonster(target)) {
                event.setCancelled(true);
                return;
            }
        }
        aiOperations.handleEntityTarget(event);
    }

    /** Called at HIGHEST priority for all damage: intercept lethal damage before death. */
    public void handleEntityDamage(final EntityDamageEvent event) {
        if (event == null || event.isCancelled() || session == null || cleaningUp) {
            return;
        }
        // Task-36 fallback for any player-caused damage that does not settle
        // through damageZombieFromSession / the direct-melee hook above
        // (e.g. a player-owned arrow): immediate Charged Creeper detonation.
        if (session.getPhase() == GamePhase.RUNNING
                && event.getEntity() instanceof LivingEntity living
                && isPlayerCausedDamage(event)
                && isTrackedChargedCreeper(living)) {
            event.setCancelled(true);
            final Entity causing = event.getDamageSource().getCausingEntity();
            final Entity direct = event.getDamageSource().getDirectEntity();
            final Player sourcePlayer = causing instanceof Player p ? p
                    : (direct instanceof Player d ? d : null);
            if (sourcePlayer != null) {
                detonateChargedCreeperOnPlayerHit(sourcePlayer, living);
            } else {
                detonateChargedCreeperOnPlayerHit(living);
            }
            return;
        }
        if (handleSessionMonsterDamage(event)) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null) {
            return;
        }
        if (session.getPhase() != GamePhase.RUNNING || gp.isDowned()) {
            event.setCancelled(true);
            return;
        }
        // Task-21: the Blaze ground fire is a real placed Fire block; its vanilla
        // fire tick is replaced by the authoritative 1.0 HP / 0.5 s pulse
        // (2.0 HP/s) applied by ZombieManager so no extra fire damage stacks.
        if ((event.getCause() == EntityDamageEvent.DamageCause.FIRE
                || event.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK)
                && isInBlazeGroundFire(player)) {
            event.setCancelled(true);
            return;
        }
        if (event.getFinalDamage() >= player.getHealth()) {
            event.setCancelled(true);
            // 2026-12-20 chat restore: attribute the down to the actual
            // attacker for "X was knocked down by <killer> in <Area>!" — a
            // tracked zombie uses its kind display name (Sentinel / Blob /
            // Alien ...), projectile damage resolves to its shooter through
            // getCausingEntity(), any other entity uses its name.
            final Entity causing = event.getDamageSource().getCausingEntity();
            final Entity direct = event.getDamageSource().getDirectEntity();
            downPlayer(player, killerDisplayName(causing != null ? causing : direct));
        }
    }

    /**
     * 2026-12-20 user feedback "还要做好防止怪物内讧": one belt-and-braces
     * guard for every damage event, called at HIGHEST from
     * {@link #handleEntityDamage}. Cancels damage to a session monster when
     * another session monster caused it.
     *
     * <p>Covered victims: every tracked zombie of any kind (the tracked
     * Chagluglu squid included), the hidden Chagluglu carrier zombie and any
     * orphan zombie still carrying this session's PDC tag. Covered attackers:
     * a tracked zombie / carrier melee hit, a projectile shot by either, a TNT
     * they primed, and any explosion whose {@link org.bukkit.damage.DamageSource}
     * resolves to one of those (belt and braces: the plugin's own Ghast
     * fireball / Charged Creeper / Da Bomb blasts already damage players
     * only).</p>
     *
     * <p>Player damage is never touched — a {@link Player} as the direct or
     * causing entity is not a session monster, so guns, skills, Puncher,
     * Chain Lightning, Lightning Rod, Dragon's Wrath and player-caused
     * explosions keep damaging zombies normally. Monster -> player damage is
     * untouched too because the victim is a player. Environmental damage
     * (fall, suffocation, lava, drowning, ...) keeps its original behaviour;
     * only FIRE / FIRE_TICK are special-cased because a Blaze fireball can
     * ignite a zombie without leaving an attributable entity on the fire-tick
     * event. A fire tick covered by the player Flamethrower's
     * {@link #burnUntil} window is still allowed (and the legacy 500 ms fire
     * clear in {@code maintainZombies} would otherwise extinguish it anyway).</p>
     */
    private boolean handleSessionMonsterDamage(final EntityDamageEvent event) {
        if (event == null || event.isCancelled() || session == null || cleaningUp) {
            return false;
        }
        final Entity victim = event.getEntity();
        if (!isSessionMonster(victim)) {
            return false;
        }
        if (sessionMonsterDamager(event) != null) {
            event.setCancelled(true);
            return true;
        }
        // Task-21: the Blaze ground fire places a real Fire block so players
        // burn at the authoritative 2.0 HP/s; session monsters standing in it
        // must not take that fire damage (only players are damaged).
        if ((event.getCause() == EntityDamageEvent.DamageCause.FIRE
                || event.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK)
                && isInsideBlazeGroundFire(victim)) {
            if (victim instanceof LivingEntity livingInFire && livingInFire.getFireTicks() > 0) {
                livingInFire.setFireTicks(0);
            }
            burnUntil.remove(victim.getUniqueId());
            event.setCancelled(true);
            return true;
        }
        // Task-36 permanent fire immunity: Pig Zombie and ordinary Magma Blob
        // (incl. fixed Magma Cubes / chain children of kind MAGMA_BLOB) take
        // no fire-type damage even if a stale burnUntil window exists; clear
        // any ignited state immediately instead of letting it tick.
        if (victim instanceof LivingEntity livingVictim) {
            final TrackedZombie trackedVictim = zombies.get(livingVictim.getUniqueId());
            if (trackedVictim != null && ZombieRoundStats.isFireImmune(trackedVictim.kind())
                    && isFireDamageCause(event.getCause())) {
                if (livingVictim.getFireTicks() > 0) {
                    livingVictim.setFireTicks(0);
                }
                burnUntil.remove(livingVictim.getUniqueId());
                event.setCancelled(true);
                return true;
            }
        }
        if ((event.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK
                || event.getCause() == EntityDamageEvent.DamageCause.FIRE)
                && !burnUntil.containsKey(victim.getUniqueId())) {
            event.setCancelled(true);
            return true;
        }
        return false;
    }

    /** True when {@code entity} is a currently tracked Charged Creeper. */
    private boolean isTrackedChargedCreeper(final Entity entity) {
        if (entity == null) {
            return false;
        }
        final TrackedZombie tracked = zombies.get(entity.getUniqueId());
        return tracked != null && tracked.kind() == ZombieKind.CHARGED_CREEPER;
    }

    /** True when {@code entity} is a tracked zombie kind with task-36 fire immunity. */
    private boolean isFireImmuneTarget(final Entity entity) {
        if (entity == null) {
            return false;
        }
        final TrackedZombie tracked = zombies.get(entity.getUniqueId());
        return tracked != null && ZombieRoundStats.isFireImmune(tracked.kind());
    }

    /**
     * True when the event originates from a participant player: direct player
     * melee/projectile damager or a player as the damage source's causing /
     * direct entity. Environmental and other-monster damage returns false.
     */
    private static boolean isPlayerCausedDamage(final EntityDamageEvent event) {
        if (event == null) {
            return false;
        }
        if (event instanceof EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() instanceof Player) {
            return true;
        }
        final org.bukkit.damage.DamageSource source = event.getDamageSource();
        if (source == null) {
            return false;
        }
        return source.getCausingEntity() instanceof Player
                || source.getDirectEntity() instanceof Player;
    }

    /**
     * Fire-family damage causes refused by fire-immune zombies: direct burning,
     * fire ticks, lava, magma blocks (hot floor), campfires and melting.
     */
    private static boolean isFireDamageCause(final EntityDamageEvent.DamageCause cause) {
        if (cause == null) {
            return false;
        }
        switch (cause) {
            case FIRE:
            case FIRE_TICK:
            case LAVA:
            case HOT_FLOOR:
            case CAMPFIRE:
            case MELTING:
                return true;
            default:
                return false;
        }
    }

    /**
     * Session armor rules at EntityDamageEvent MONITOR (2026-12-20; task-40
     * flat Minecraft-1.8 armor for session players and tracked session zombies,
     * plus the 10:42 critical rule: 1.5x damage that ignores armor).
     *
     * <h2>1. Flat 1.8 armor rule (user 2026-12-20 10:16; task-40)</h2>
     * <p>The original ran the Minecraft-1.8 armor mechanism: 1 armor point = 4%
     * reduction, cap 80%, independent of damage and toughness:
     * {@code factor = min(20, max(0, armorPoints)) / 25}
     * ({@link DamageReductionRules}). Paper 26.2's server-side modern formula
     * (toughness + damage attenuation) is deliberately replaced here for both
     * sides:</p>
     * <ul>
     *   <li><b>Session players</b> — the server's negative modern
     *       {@code ARMOR} modifier is overwritten with {@code -base * factor}
     *       from the player's ARMOR attribute (equipment included): leather 7
     *       → 28%, gold 11 → 44%, chain 12 → 48%, iron 15 → 60%, diamond 20 →
     *       80%; AA ladder boots 16 → 64%, helmet 17 → 68%, leggings 18 → 72%,
     *       chestplate 20 → 80%.</li>
     *   <li><b>Tracked session zombies (non Mega Magma)</b> — the modern ARMOR
     *       value is not used either; the ARMOR attribute (innate 2 defense +
     *       equipment; World Ender base 20 + diamond gear) gives the flat
     *       factor and {@code ARMOR} becomes {@code -(base - bypass) * factor}.
     *       Ordinary pistol 6: leather 8 → 32% → 4.08, chain 14 → 56% → 2.64,
     *       iron 17 → 68% → 1.92; World Ender 20+ → 80% cap.</li>
     *   <li><b>Giants (gold / iron / diamond / rainbow; task-29, 2026-12-20)</b>
     *       — the authoritative defence points come from
     *       {@link ZombieRoundStats#defensePoints(ZombieKind)} instead of the
     *       ARMOR attribute: gold 9 → 36%, iron 15 → 60%, diamond 20 → 80%,
     *       rainbow leather 7 → 28% (the vanilla innate + equipment sums
     *       11/15/19/8 are not the original defence points). The ARMOR
     *       modifier is still {@code -(base - bypass) * factor}, so the
     *       critical 1.5x share keeps ignoring armor. No other tracked zombie
     *       is affected.</li>
     *   <li><b>Mega Magma family</b> (kind {@code MEGA_MAGMA} or a flagged
     *       {@code MAGMA_BLOB} in {@code megaChainCubes}, {@code AbstractCubeMob})
     *       — the custom G-07 layer uses {@code CubeSplitRules.megaMagmaArmor(size)}
     *       (king 90; child (Size+1)×3): 90 → capped 80% (6 → 1.2), 48/36/24 →
     *       80%, 12 → 48%, 6 → 24%, 3 → 12%. The ARMOR attribute stays 0 on
     *       these cubes so no double reduction happens.</li>
     * </ul>
     *
     * <h2>2. Critical hits = 1.5x damage that ignores armor (10:42 correction)</h2>
     * <p>A critical hit deals {@code base × 1.5} damage and that full 1.5x
     * amount ignores armor. {@link #pendingArmorBypass} carries the critical
     * share recorded by {@code GameRuntimeBase.damageZombieFromSession}; here
     * {@code bypass = min(base, max(0, pendingArmorBypass.get(uuid)))}. Only
     * {@code base - bypass} is reduced by the flat factor (or by the Mega
     * Magma layer via {@link DamageReductionRules#applyArmorWithBypass}): a
     * fully critical hit keeps its whole 1.5x damage — pistol 6 → 9.0 on
     * leather, chain, iron, Mega Magma king and World Ender alike — and a
     * mixed hit keeps armor only on its non-critical share (e.g. Shotgun 3
     * critical + 3 normal pellets, 33.75 base / 20.25 bypass, on armor 8:
     * 20.25 + 13.5 × 0.68 = 29.43). Ordinary hits ({@code bypass == 0}) simply
     * use the flat armor.</p>
     *
     * <p>Called from {@code GameListener.onEntityDamageMonitor} at
     * {@link org.bukkit.event.EventPriority#MONITOR} with
     * {@code ignoreCancelled = true}, so every HIGHEST handler has already
     * produced the base damage of this event (the melee override, the
     * {@code damageZombieFromSession} base damage of every gun/skill/chain/
     * flame hit, and the Insta Kill boost — which never applies to Mega Magma,
     * Insta-Kill-immune G-06). Session players who are not participants,
     * non-tracked entities and damage types where the ARMOR modifier is not
     * applicable (fire ticks, magic, fall, ...) are left untouched; the Mega
     * Magma branch keeps its old all-causes behaviour. Other modifiers
     * (RESISTANCE etc.) are zero for session zombies and left alone.</p>
     */
    public void applySessionArmorRules(final EntityDamageEvent event) {
        if (event == null || event.isCancelled() || session == null || cleaningUp) {
            return;
        }
        final double base = event.getDamage();
        if (base <= 0.0 || Double.isNaN(base)) {
            return;
        }
        // ---- 1) Session players: overwrite the modern ARMOR modifier with the
        // flat 1.8 rule (min(20, armor) / 25). handleEntityDamage at HIGHEST has
        // already cancelled damage to non-RUNNING / downed players, so MONITOR
        // (ignoreCancelled) only sees damage that will actually apply.
        if (event.getEntity() instanceof Player player) {
            if (session.getPlayer(player.getUniqueId()) == null) {
                return;
            }
            if (!event.isApplicable(EntityDamageEvent.DamageModifier.ARMOR)) {
                // Armor-bypassing damage type (fire tick, magic, fall, ...):
                // keep the server's classification, no flat armor layer.
                return;
            }
            final AttributeInstance armorAttr = player.getAttribute(Attribute.ARMOR);
            final double armorPoints = armorAttr == null ? 0.0 : Math.max(0.0, armorAttr.getValue());
            final AttributeInstance toughnessAttr = player.getAttribute(Attribute.ARMOR_TOUGHNESS);
            final double toughness = toughnessAttr == null ? 0.0 : Math.max(0.0, toughnessAttr.getValue());
            // Official blocking reduces damage before armor. The previous
            // local behavior (Enhanced) intentionally kept applying the armor
            // modifier to the full pre-block base, which stacks with 0.5
            // blocking to effective full immunity at high armor.
            final double blockingModifier = event.isApplicable(
                    EntityDamageEvent.DamageModifier.BLOCKING)
                    ? event.getDamage(EntityDamageEvent.DamageModifier.BLOCKING) : 0.0;
            final double armorBase = CombatRules.playerArmorDamageBase(base, blockingModifier,
                    session.getGameplayOptions().enhancedSwordBlock());
            // Flat rule: damage and toughness do not change the factor.
            final double factor = DamageReductionRules.armorReductionFactor(armorPoints, armorBase, toughness);
            event.setDamage(EntityDamageEvent.DamageModifier.ARMOR, -armorBase * factor);
            return;
        }
        // ---- 2) Tracked session zombies.
        if (!(event.getEntity() instanceof LivingEntity living)) {
            return;
        }
        final UUID victimId = living.getUniqueId();
        final TrackedZombie tracked = zombies.get(victimId);
        if (tracked == null) {
            return;
        }
        // Critical share of this hit (the ×1.5 crit damage), never more than the
        // base damage the event is about to apply.
        final double bypass = Math.min(base, Math.max(0.0, pendingArmorBypass.getOrDefault(victimId, 0.0)));
        final ZombieKind kind = tracked.kind();
        final boolean magmaChain = kind == ZombieKind.MEGA_MAGMA
                || (kind == ZombieKind.MAGMA_BLOB && megaChainCubes().contains(victimId));
        if (magmaChain) {
            if (!CubeMobCompat.isCube(living)) {
                return;
            }
            // CubeSplitRules tables use NBT Size; cube getSize() returns
            // internal size (NBT Size + 1, minimum 1) on 26.2+ and on 26.1.x
            // too (Slime#getSize); CubeMobCompat hides the API difference.
            final double armor = CubeSplitRules.megaMagmaArmor(
                    CubeSplitRules.nbtSize(CubeMobCompat.getApiSize(living)));
            if (armor <= 0.0) {
                return;
            }
            final AttributeInstance toughnessAttr = living.getAttribute(Attribute.ARMOR_TOUGHNESS);
            final double toughness = toughnessAttr == null ? 0.0 : Math.max(0.0, toughnessAttr.getValue());
            // G-07 custom 90-armor layer under the flat 1.8 formula: the
            // critical 1.5x share lands in full, the rest takes flat armor
            // (90 -> capped 80%: 6 dmg normal -> 1.2, crit 9 -> 9.0).
            final double reduced = DamageReductionRules.applyArmorWithBypass(armor, base, toughness, bypass);
            event.setDamage(Math.max(0.0, reduced));
            return;
        }
        // Ordinary tracked zombie (incl. World Ender, base ARMOR=20 + diamond
        // gear): do NOT scale the server's modern ARMOR modifier. Compute the
        // flat 1.8 factor from the ARMOR attribute (innate 2 + equipment) and
        // overwrite ARMOR with -(base - bypass) * factor. bypass == 0 covers
        // all ordinary hits (flat armor); bypass > 0 leaves the critical 1.5x
        // share at full damage and applies flat armor only to base - bypass.
        if (!event.isApplicable(EntityDamageEvent.DamageModifier.ARMOR)) {
            return;
        }
        // 2026-12-20 task-29: Giant forms use the authoritative defence table
        // (gold 9 / iron 15 / diamond 20 / rainbow leather 7 → 36% / 60% /
        // 80% / 28% under min(20, defence) / 25) instead of the ARMOR
        // attribute: the vanilla innate + equipment sums (gold 11 / iron 15 /
        // diamond 19 / leather 8 with innate 2) are NOT the original defence
        // points. Only the four Giant kinds are affected; every other tracked
        // zombie (World Ender included), the Mega Magma branch above and
        // players are unchanged.
        final double giantDefense = ZombieRoundStats.defensePoints(kind);
        final double armorPoints;
        if (giantDefense >= 0.0) {
            armorPoints = giantDefense;
        } else {
            final AttributeInstance armorAttr = living.getAttribute(Attribute.ARMOR);
            armorPoints = armorAttr == null ? 0.0 : Math.max(0.0, armorAttr.getValue());
        }
        final double factor = DamageReductionRules.armorReductionFactor(armorPoints, base, 0.0);
        event.setDamage(EntityDamageEvent.DamageModifier.ARMOR,
                -Math.max(0.0, base - bypass) * factor);
    }

    /** Fallback if something bypasses EntityDamageEvent and fires PlayerDeathEvent. */
    public void handlePlayerDeath(final PlayerDeathEvent event) {
        final Player player = event.getEntity();
        if (session == null || cleaningUp || session.getPlayer(player.getUniqueId()) == null) {
            return;
        }
        event.setCancelled(true);
        event.setKeepInventory(true);
        event.setKeepLevel(true);
        event.setDroppedExp(0);
        event.getDrops().clear();
        if (session.getPhase() == GamePhase.RUNNING && !session.getPlayer(player.getUniqueId()).isDowned()) {
            player.setHealth(1.0);
            downPlayer(player, deathKillerName(player));
        } else {
            final AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
            player.setHealth(Math.min(1.0, maxHealth == null ? 20.0 : maxHealth.getValue()));
        }
    }

    /**
     * Killer display name for the PlayerDeathEvent fallback: the vanilla
     * player killer when present, otherwise the causing/direct entity of the
     * last damage (tracked zombies map to their kind display name), otherwise
     * "Unknown".
     */
    private String deathKillerName(final Player player) {
        final Entity killer = player.getKiller();
        if (killer != null) {
            return killerDisplayName(killer);
        }
        final EntityDamageEvent last = player.getLastDamageCause();
        if (last != null) {
            final Entity causing = last.getDamageSource().getCausingEntity();
            if (causing != null) {
                return killerDisplayName(causing);
            }
            final Entity direct = last.getDamageSource().getDirectEntity();
            if (direct != null) {
                return killerDisplayName(direct);
            }
        }
        return "Unknown";
    }

    public void handlePlayerRespawn(final PlayerRespawnEvent event) {
        if (session == null || activeSpawn == null || session.getPlayer(event.getPlayer().getUniqueId()) == null) {
            return;
        }
        event.setRespawnLocation(activeSpawn.clone());
        final UUID id = event.getPlayer().getUniqueId();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (session == null || !snapshots.containsKey(id)) {
                return;
            }
            final Player online = Bukkit.getPlayer(id);
            final GamePlayer gp = session.getPlayer(id);
            if (online == null || gp == null) {
                return;
            }
            if (session.getPhase() == GamePhase.RUNNING) {
                if (!gp.isDowned()) {
                    online.setHealth(1.0);
                    downPlayer(online);
                } else {
                    online.setGameMode(GameMode.SPECTATOR);
                }
            }
        });
    }

    // ------------------------------------------------------------------ quit

    public void handlePlayerQuit(final Player player) {
        if (session == null || cleaningUp) {
            return;
        }
        final UUID id = player.getUniqueId();
        cancelLobbyReturnTask(id);
        final GamePlayer gp = session.getPlayer(id);
        if (gp == null) {
            return;
        }
        // RUNNING quitters keep their in-game loadout + perks so /rejoin (or
        // /forcejoin) can restore them. Must happen before the lobby snapshot
        // overwrites the inventory.
        if (session.getPhase() == GamePhase.RUNNING) {
            saveRejoinState(player, gp);
        }
        m4Runtime.onPlayerQuit(id);
        final PlayerSnapshot snapshot = snapshots.remove(id);
        if (snapshot != null) {
            try {
                snapshot.restore(player, null);
            } catch (final RuntimeException ex) {
                plugin.getLogger().warning("Could not restore quitting player " + player.getName() + ": " + ex);
            }
        }
        huds.remove(id);
        clearPowerUpBars(id);
        if (session.getPhase() == GamePhase.COUNTDOWN) {
            broadcast(lang -> Component.text(TextLang.fmt(lang,
                    "{0} disconnected during countdown; session cancelled.",
                    "{0} 在倒计时期间断开连接，对局已取消。", gp.getName()),
                    NamedTextColor.YELLOW));
            cleanupSession("player quit during countdown");
            return;
        }
        if (session.getPhase() == GamePhase.RUNNING) {
            if (!gp.isDowned()) {
                final GameSession.DownResult result = session.markPlayerDowned(id);
                if (result.justDowned()) {
                    broadcast(lang -> Component.text(TextLang.fmt(lang,
                            "{0} disconnected and is out of the game.",
                            "{0} 已断开连接并退出游戏。", gp.getName()),
                            NamedTextColor.YELLOW));
                }
                if (result.allDown()) {
                    handleGameOverAfterState(false);
                }
            }
            // 2026-12-22 user rule: quitting is its own sidebar state ("已退出")
            // and the next-round auto-revive must skip this participant even if
            // the session continues.
            gp.markQuit();
            return;
        }
        if (session.getPhase() == GamePhase.GAME_OVER && snapshots.isEmpty()) {
            cleanupSession("last player quit");
        }
    }

    private void preparePlayer(final Player player, final Location spawn) {
        player.getInventory().clear();
        for (final PotionEffect effect : new ArrayList<>(player.getActivePotionEffects())) {
            player.removePotionEffect(effect.getType());
        }
        // Never let lobby comfort buffs (invulnerability/flight/Speed) leak
        // into a game session: the lobby manager also strips them on world
        // change, but this makes preparePlayer safe on its own.
        player.setInvulnerable(false);
        player.setGameMode(GameMode.ADVENTURE);
        player.setAllowFlight(false);
        player.setFlying(false);
        player.teleport(spawn.clone());
        final AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(20.0);
        }
        player.setHealth(20.0);
        // task-43: same hunger lock as the per-HUD-tick enforcement (the
        // constants live in HungerLock); preparePlayer runs for start, new
        // forcejoin and rejoin.
        lockHunger(player);
        player.setExp(0.0f);
        player.setLevel(0);
        player.setFireTicks(0);
        player.setFallDistance(0.0f);
        applyInGameLoadout(player);
    }

    /**
     * In-game AA hotbar: Knife in slot 1, Pistol in slot 2, two gun-slot
     * placeholders, the skill placeholder in the centre slot and three perk
     * display placeholders. The HUD later replaces placeholders/icons as items
     * are bought.
     */
    private void applyInGameLoadout(final Player player) {
        final String language = LocalizedText.lang(player);
        // R2-04: the active map's HotbarPolicy owns the gun-slot count. AA = 3
        // (unchanged); Standard30 = 2 until the Extra Weapon perk exists, so
        // slot index 3 stays empty and the skill stays fixed at index 4.
        final MapRules rules = currentMapRules();
        final int gunSlotCount = HotbarLayout.gunSlotCount(rules, false);
        player.getInventory().clear();
        player.getInventory().setItem(HotbarLayout.MELEE_SLOT,
                weaponItems.create(WeaponType.KNIFE, language));
        player.getInventory().setItem(HotbarLayout.FIRST_GUN_SLOT,
                weaponItems.create(WeaponType.PISTOL, language));
        for (int gunSlot = 2; gunSlot <= gunSlotCount; gunSlot++) {
            player.getInventory().setItem(HotbarLayout.FIRST_GUN_SLOT + gunSlot - 1,
                    HotbarPlaceholders.gunSlot(gunSlot, language));
        }
        player.getInventory().setItem(HotbarLayout.SKILL_SLOT,
                HotbarPlaceholders.skillSlot(language));
        for (int i = 0; i < HotbarLayout.PERK_DISPLAY_SLOT_COUNT; i++) {
            player.getInventory().setItem(HotbarLayout.FIRST_PERK_SLOT + i,
                    HotbarPlaceholders.perkSlot(i + 1, language));
        }
        player.getInventory().setHeldItemSlot(HotbarLayout.FIRST_GUN_SLOT);
    }

    /**
     * Preparation-phase hotbar: blank Guide in slot 1, usable Pistol in the
     * normal gun slot with 10 in the magazine and 999 reserve, and no in-game
     * placeholders. Settings is added at the centre slot by GameSettingsMenu.
     */
    private void applyPreGameLoadout(final Player player, final GamePlayer gp) {
        if (player == null || gp == null) {
            return;
        }
        final String language = LocalizedText.lang(player);
        player.getInventory().clear();
        gp.prepareForCountdown();
        if (!hiddenGuides.contains(player.getUniqueId())) {
            player.getInventory().setItem(HotbarLayout.MELEE_SLOT, HotbarPlaceholders.guide(language));
        }
        player.getInventory().setItem(HotbarLayout.FIRST_GUN_SLOT,
                weaponItems.create(WeaponType.PISTOL, language));
        player.getInventory().setItem(HotbarLayout.LAST_PERK_SLOT,
                HotbarPlaceholders.lobbyBed(language));
        player.getInventory().setHeldItemSlot(HotbarLayout.FIRST_GUN_SLOT);
    }

    /** Number of live tracked zombies within {@code radius} of {@code center}. */
    public int countZombiesNear(final Location center, final double radius) {
        if (center == null || center.getWorld() == null || radius < 0.0) {
            return 0;
        }
        final double radiusSquared = radius * radius;
        int count = 0;
        for (final TrackedZombie tracked : zombies.values()) {
            final LivingEntity entity = tracked.entity();
            if (entity.isValid() && !entity.isDead() && entity.getHealth() > 0.0
                    && entity.getWorld() == center.getWorld()
                    && entity.getLocation().distanceSquared(center) <= radiusSquared) {
                count++;
            }
        }
        return count;
    }

    /**
     * Kills every live tracked zombie within {@code radius} of {@code center}
     * through the normal damage/death path, crediting {@code killer}. Used by
     * the Team Machine's Dragon's Wrath (15-block radius around the machine).
     */
    public int killZombiesNear(final Location center, final double radius, final Player killer) {
        if (center == null || center.getWorld() == null || killer == null || radius < 0.0) {
            return 0;
        }
        final double radiusSquared = radius * radius;
        final List<LivingEntity> targets = new ArrayList<>();
        for (final TrackedZombie tracked : zombies.values()) {
            final LivingEntity entity = tracked.entity();
            if (entity.isValid() && !entity.isDead() && entity.getHealth() > 0.0
                    && entity.getWorld() == center.getWorld()
                    && entity.getLocation().distanceSquared(center) <= radiusSquared) {
                targets.add(entity);
            }
        }
        int killed = 0;
        for (final LivingEntity target : targets) {
            if (target.isValid() && !target.isDead()) {
                damageZombieFromSession(target, killer,
                        Math.max(1_000.0, target.getHealth() + 100.0));
                killed++;
            }
        }
        return killed;
    }

    /**
     * Restores every runtime-broken window board to its pre-session BlockData
     * after the Carpenter power-up clears the pure session damage map.
     */
    public void restoreAllBrokenWindows() {
        if (activeWorld == null) {
            return;
        }
        for (final WindowRuntime runtime : windowRuntimes.values()) {
            for (int i = 0; i < runtime.positions.size(); i++) {
                if (!runtime.broken[i]) {
                    continue;
                }
                runtime.broken[i] = false;
                final BlockPos pos = runtime.positions.get(i);
                final Block block = activeWorld.getBlockAt(pos.x(), pos.y(), pos.z());
                setSessionBlock(block, runtime.originalData.get(i).clone());
            }
        }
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
    protected void installZombieServices(final UfoOperations ufo, final BossOperations boss) {
        if (ufo == null || boss == null) {
            throw new NullPointerException("zombie services");
        }
        this.ufoOperations = ufo;
        this.bossOperations = boss;
    }

    // ---- live host accessors/callbacks used by ZombieUfoService / ZombieBossService

    @Override
    public void setSessionBlock(final Block block, final BlockData data) {
        super.setSessionBlock(block, data);
    }

    @Override
    public void restoreSessionBlocks(final Set<BlockPos> positions) {
        super.restoreSessionBlocks(positions);
    }

    @Override
    public void updateHud() {
        super.updateHud();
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

    public void tickWorldEnderWarning(final long now) {
        bossOperations.tickWorldEnderWarning(now);
    }

    public void onWorldEnderSlain() {
        bossOperations.onWorldEnderSlain();
    }

    /** Operations that GameManager calls on the focused UFO service (no runtime import needed here). */
    public interface UfoOperations {
        void spawnUfoDropZombie(ZombieKind kind);

        void clearUfoRoundState();

        void setupUfoVisualsForRound();

        void startUfoOpeningAnimation(int roundNumber);

        void tickUfoDropStates();

        boolean isUfoDropEntity(Entity entity);

        void clearUfoDropState(Entity entity);

        void tickUfoVisuals();
    }

    /** Operations that GameManager calls on the focused World Ender boss service. */
    public interface BossOperations {
        void resetWorldEnderState();

        Location worldEnderSpawnLocation();

        void onWorldEnderSpawned(LivingEntity boss);

        void tickWorldEnderWarning(long now);

        void onWorldEnderSlain();
    }

    /** Install the R4-03b ranged/special-mob service once from the GameManager constructor. */
    protected void installRangedService(final RangedOperations ranged) {
        if (ranged == null) {
            throw new NullPointerException("ranged operations");
        }
        this.rangedOperations = ranged;
    }

    // ---- live host wrappers used by ZombieRangedService (one-line super / live view)
    public WindowRuntime nearestWindowTo(final Location loc, final double radius) {
        return super.nearestWindowTo(loc, radius);
    }

    public boolean isInteriorSide(final WindowRuntime runtime, final Location loc) {
        return super.isInteriorSide(runtime, loc);
    }

    public Player nearestAlivePlayer(final Location from) {
        return super.nearestAlivePlayer(from);
    }


    public void removeSpawnWaveContext(final UUID id) {
        spawnWaveContext.remove(id);
    }

    public int rainbowArmorFrame() {
        return fxOperations.rainbowArmorFrame();
    }

    public NamespacedKey zombieKey() {
        return zombieKey;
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

    /** Operations that GameManager calls on the focused ranged/special-mob service. */
    public interface RangedOperations {
        boolean isManagedMobProjectile(Projectile projectile);

        String blazeGroundFireKillerNear(final Player player);

        void cancelMobRangedAttacks();

        void clearMobRangedState(final UUID id, final ZombieKind kind);

        void clearRainbowVolleyState(final UUID id);

        int damagePlayersAround(final Location center, final java.util.function.DoubleUnaryOperator damageAt, final Entity damager);

        int damagePlayersAround(final Location center, final java.util.function.DoubleUnaryOperator damageAt, final Entity damager, final boolean resetHurtCooldown);

        void detonateBlazeFireball(final Fireball fireball);

        void handleMobProjectileAttack(final EntityDamageByEntityEvent event, final Projectile projectile);

        void handleMobProjectileHit(final Projectile projectile);

        boolean isCustomBowMob(final Entity entity);

        boolean isInBlazeGroundFire(final Player player);

        boolean isInsideBlazeGroundFire(final Entity entity);

        boolean isOutsideWindow(final Location where);

        void maintainRangedVolley(final TrackedZombie tracked, final LivingEntity entity, final long now);

        Player nearestVolleyTarget(final LivingEntity shooter, final double maxDistance);

        boolean shouldCancelVanillaBlazeProjectile(final Projectile projectile);

        void tickSpecialMobs(final long now);

        void scheduleFirstVolley(final UUID id, final ZombieKind kind);

        void clearSpecialMobNextAt();
    }

    /** Install the R4-03b cube/slime service once from the GameManager constructor. */
    protected void installCubeService(final CubeOperations cube) {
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

    /** Operations that GameManager calls on the focused cube/slime service. */
    public interface CubeOperations {
        void growCube(final TrackedZombie tracked, final LivingEntity entity, final long now);

        void handleSlimeSplit(final SlimeSplitEvent event);

        Location pickCubeSpawnLocation(final ZombieKind kind, final Location preferred, final List<SpawnPointDefinition> points, final int index);

        Location pickMegaCubeSpawnLocation(final ZombieKind kind, final Location streetPreferred, final List<SpawnPointDefinition> points, final int index);

        void spawnMoltenSplit(final ZombieKind kind, final LivingEntity dead);

        void spawnWormVariant(final ZombieKind kind, final LivingEntity dead);

        void splitCubeOnDeath(final ZombieKind kind, final LivingEntity dead);

        void tickSlimeWalking();

        Map<UUID, Long> cubeNextGrowAt();

        Map<UUID, Integer> cubeGrowAttempts();

        Set<UUID> megaChainCubes();

        Set<UUID> fixedMagmaCubes();

        Map<UUID, Long> slimeNextAttackAt();

        Map<UUID, UUID> chainLineageRoot();

        Map<UUID, Integer> chainLineageSpawned();
    }

    /** Install the R4-03c spawn service once from the GameManager constructor. */
    protected void installSpawnService(final SpawnOperations spawn) {
        if (spawn == null) {
            throw new NullPointerException("spawn operations");
        }
        this.spawnOperations = spawn;
    }

    /** Install the R4-03c lifecycle service once from the GameManager constructor. */
    protected void installLifecycleService(final LifecycleOperations lifecycle) {
        if (lifecycle == null) {
            throw new NullPointerException("lifecycle operations");
        }
        this.lifecycleOperations = lifecycle;
    }

    // ---- live host wrappers for R4-03c services
    public void putSpawnWaveContext(final UUID id, final int waveIndex, final int atSeconds) {
        spawnWaveContext.put(id, new WaveContext(waveIndex, atSeconds));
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
        cancelTask(ghastVolleyTask);
        ghastVolleyTask = null;
        cancelTask(heavyChaserTask);
        heavyChaserTask = null;
    }

    public void scheduleFirstVolley(final UUID id, final ZombieKind kind) {
        rangedOperations.scheduleFirstVolley(id, kind);
    }

    public void clearSpecialMobNextAt() {
        rangedOperations.clearSpecialMobNextAt();
    }

    public Map<UUID, Long> nextWindowBreak() {
        return nextWindowBreak;
    }


    public Map<UUID, Long> zombieNavNext() {
        return zombieNavNext;
    }


    public Map<UUID, Double> pendingArmorBypass() {
        return pendingArmorBypass;
    }

    public BukkitTask roundTask() {
        return roundTask;
    }

    public void setRoundTask(final BukkitTask task) {
        this.roundTask = task;
    }

    public void clearRoundTask() {
        roundTask = null;
    }

    public void cancelRoundTask() {
        cancelTask(roundTask);
        roundTask = null;
    }

    public void cancelCountdownTask() {
        cancelTask(countdownTask);
        countdownTask = null;
    }

    public BukkitTask gameOverTask() {
        return gameOverTask;
    }

    public void setGameOverTask(final BukkitTask task) {
        this.gameOverTask = task;
    }


    public void setRoundTransitionPending(final boolean pending) {
        roundTransitionPending = pending;
    }

    public int gameOverDelaySeconds() {
        return gameOverDelaySeconds;
    }

    public void resetWaveState() {
        super.resetWaveState();
    }

    public boolean hasPendingWaves() {
        return super.hasPendingWaves();
    }

    public boolean[] wavesReleased() {
        return wavesReleased;
    }

    public void resetWavesReleased(final int count) {
        wavesReleased = new boolean[count];
    }

    public void incrementWavesSpawned() {
        wavesSpawned++;
    }

    public void resetWavesSpawned() {
        wavesSpawned = 0;
    }

    public void setNextWaveAtMillis(final long value) {
        nextWaveAtMillis = value;
    }

    public void setWavesTotal(final int total) {
        wavesTotal = total;
    }

    public void setRoundStartedAtMillis(final long value) {
        roundStartedAtMillis = value;
    }

    public long roundsClockStartedAtMillis() {
        return roundsClockStartedAtMillis;
    }

    public double powerUpDropChance() {
        return powerUpDropChance;
    }


    public String spawnAreaOf(final SpawnPointDefinition point) {
        return super.spawnAreaOf(point);
    }

    public boolean isSpawnAreaActive(final String area) {
        return super.isSpawnAreaActive(area);
    }

    public void setRoundsClockStartedAtMillis(final long value) {
        roundsClockStartedAtMillis = value;
    }

    public long roundStartedAtMillis() {
        return roundStartedAtMillis;
    }

    public List<BukkitTask> waveTasks() {
        return waveTasks;
    }

    public void cancelWaveTasks() {
        super.cancelWaveTasks();
    }



    public void superDamageZombieFromSession(final LivingEntity target, final Player attacker, final double amount) {
        super.damageZombieFromSession(target, attacker, amount);
    }

    public void superDamageZombieFromSession(final LivingEntity target, final Player attacker, final double amount,
                                             final double armorBypassAmount) {
        super.damageZombieFromSession(target, attacker, amount, armorBypassAmount);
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

    /** Operations that GameManager calls on the focused spawn service. */
    public interface SpawnOperations {
        void cancelGiantWarnings();

        Location pickStreetSpawnLocation();

        void scheduleGiantWarnings(final RoundDefinition round);

        void spawnRound(final int roundNumber);

        void spawnWave(final int roundNumber, final int waveIndex, final int generation, final long roundStartMillis);

        LivingEntity spawnWaveZombieAt(final ZombieKind kind, final Location location);

        void spawnZombie(final ZombieKind kind, final int index);

        LivingEntity spawnZombieAt(final ZombieKind kind, final Location location, final int slimeSizeOverride, final double healthOverride, final double attackOverride);

        LivingEntity spawnZombieAt(final ZombieKind kind, final Location location, final int slimeSizeOverride, final double healthOverride, final double attackOverride, final boolean growingBlob);

        int nextRoundSpawnIndex();

        int spawningWaveIndex();

        int spawningWaveAtSeconds();
    }

    /** Operations that GameManager calls on the focused lifecycle service. */
    public interface LifecycleOperations {
        void clearZombies();

        void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount);

        void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount, final double armorBypassAmount);

        boolean detonateChargedCreeperOnPlayerHit(final LivingEntity target);

        boolean detonateChargedCreeperOnPlayerHit(final Player attacker, final LivingEntity target);

        void downPlayer(final Player player);

        void downPlayer(final Player player, final String killerName);

        void fireLordAuraPulse(final LivingEntity fireLord);

        boolean guardianLaserPulse(final LivingEntity guardian);

        void handleEntityDeath(final EntityDeathEvent event);

        void handleEntityExplode(final EntityExplodeEvent event);

        void handleExplosionPrime(final ExplosionPrimeEvent event);

        void handleGameOverAfterState(final boolean victory);

        void igniteChargedCreeper(final LivingEntity creeper);

        boolean isBlazeFireball(final Projectile projectile);

        boolean isGhastFireball(final Projectile projectile);

        boolean jumpToRound(final int roundNumber);

        String killerDisplayName(final Entity entity);

        void lookGhastAtPlayer(final org.bukkit.entity.Ghast ghast);

        void onRoundCleared();

        void showRoundBanner(final int roundNumber);

        void startNextRound();

        void tickGhastVolleys();
    }

    /** Install the R4-03d AI/maintenance service once from the GameManager constructor. */
    protected void installAiService(final AiOperations ai) {
        if (ai == null) {
            throw new NullPointerException("ai operations");
        }
        this.aiOperations = ai;
    }

    public Map<UUID, WaveContext> spawnWaveContext() {
        return spawnWaveContext;
    }

    public void setCleaningUp(final boolean value) {
        cleaningUp = value;
    }

    public void clearSession() {
        session = null;
    }

    public void clearActiveWorld() {
        activeWorld = null;
    }

    public void clearActiveMap() {
        activeMap = null;
    }

    public void clearActiveSpawn() {
        activeSpawn = null;
    }

    public void resetCountdownLeft() {
        countdownLeft = 0;
    }

    public Map<UUID, PlayerHud> huds() {
        return huds;
    }

    public Map<UUID, PlayerSnapshot> snapshots() {
        return snapshots;
    }

    public Map<UUID, Long> sneakRepairNextAt() {
        return sneakRepairNextAt;
    }

    public Map<UUID, Long> actionBarUntil() {
        return actionBarUntil;
    }


    public void cancelHudTask() {
        cancelTask(hudTask);
        hudTask = null;
    }

    public void cancelReloadBarTask() {
        cancelTask(reloadBarTask);
        reloadBarTask = null;
    }

    public void cancelGameOverTask() {
        cancelTask(gameOverTask);
        gameOverTask = null;
    }

    public void cancelWindowRepairTask() {
        cancelTask(windowRepairTask);
        windowRepairTask = null;
    }

    public void cancelSlimeWalkTask() {
        cancelTask(slimeWalkTask);
        slimeWalkTask = null;
    }

    public void cancelPowerUpBarTask() {
        super.cancelPowerUpBarTask();
    }

    public void cancelBurstTasks() {
        super.cancelBurstTasks();
    }

    public void clearPowerUpBars() {
        super.clearPowerUpBars();
    }

    public void clearDoorHolograms() {
        super.clearDoorHolograms();
    }

    public void clearComponentDisplays() {
        super.clearComponentDisplays();
    }

    public void restoreBlocks() {
        super.restoreBlocks();
    }

    public int spawningWaveIndex() {
        return spawnOperations.spawningWaveIndex();
    }

    public int spawningWaveAtSeconds() {
        return spawnOperations.spawningWaveAtSeconds();
    }



    public long windowBreakIntervalMillis() {
        return windowBreakIntervalMillis;
    }

    public Location interiorWindowSpot(final WindowRuntime runtime) {
        return super.interiorWindowSpot(runtime);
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

    /** Operations that GameManager calls on the focused AI/maintenance service. */
    public interface AiOperations {
        void handleCreatureSpawn(final CreatureSpawnEvent event);

        void handleEntityJump(final com.destroystokyo.paper.event.entity.EntityJumpEvent event);

        void handleEntityMount(final EntityMountEvent event);

        void handleEntityTarget(final EntityTargetEvent event);

        void handleEntityTransform(final EntityTransformEvent event);

        void maintainZombies(final long now);

        void retargetToPlayer(final Mob mob, final Location loc);

        void tickHeavyChasers();
    }

    /** Install the R4-03d Chagluglu carrier service once from the GameManager constructor. */
    protected void installCarrierService(final CarrierOperations carrier) {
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

    /** Operations that GameManager calls on the focused Chagluglu carrier service. */
    public interface CarrierOperations {
        boolean attachChaglugluCarrier(final org.bukkit.entity.Squid squid, final ZombieKind kind, final Location location);

        Entity chaglugluCarrierEntity(final UUID squidId);

        NamespacedKey chaglugluCarrierKey();

        void handleChaglugluCarrierDeath(final Entity dead);

        boolean hasValidChaglugluCarrier(final UUID squidId);

        boolean isChaglugluCarrier(final Entity entity);

        void removeAllChaglugluCarriers();

        void removeChaglugluCarrier(final UUID squidId);
    }

    /** Install the R4-03d cleanup service once from the GameManager constructor. */
    protected void installCleanupService(final CleanupOperations cleanup) {
        if (cleanup == null) {
            throw new NullPointerException("cleanup operations");
        }
        this.cleanupOperations = cleanup;
    }

    // ---- old cleanup names: abortSetup / cleanupSession are the existing
    // GameManager session-end overrides above (they forward to cleanupOperations).

    /** Operations that GameManager calls on the focused cleanup service. */
    public interface CleanupOperations {
        void abortSetup();

        void cleanupSession(final String reason);
    }

    /** Install the R4-03d FX service once from the GameManager constructor. */
    protected void installFxService(final FxOperations fx) {
        if (fx == null) {
            throw new NullPointerException("fx operations");
        }
        this.fxOperations = fx;
    }


    /** Operations that GameManager calls on the focused FX service. */
    public interface FxOperations {
        void tickRainbowArmor();

        int rainbowArmorFrame();
    }
}
