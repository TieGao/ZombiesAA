package io.github.zombiesaa.runtime;
import io.github.zombiesaa.core.session.GameFeedbackText;

import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameRules;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.platform.WorldView;
import org.bukkit.plugin.Plugin;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.MapRuleResolver;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.runtime.GameContext;
import io.github.zombiesaa.runtime.lifecycle.GameLifecycleState;
import io.github.zombiesaa.runtime.state.LifecycleState;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.zombie.InstaKillRules;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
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
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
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
import java.util.logging.Level;
import io.github.zombiesaa.runtime.RuntimeSupport;
import io.github.zombiesaa.runtime.hud.PlayerHud;
import io.github.zombiesaa.runtime.hud.HudService;
import io.github.zombiesaa.runtime.map.MapService;
import io.github.zombiesaa.runtime.weapon.WeaponCombatService;
import io.github.zombiesaa.runtime.weapon.WeaponFxService;
import io.github.zombiesaa.runtime.weapon.WeaponSkillService;
import io.github.zombiesaa.zombie.ZombieManager;

/**
 * Shared runtime state, constants and low-level helpers for the Alien Arcadium
 * session runtime. This is the root of the feature split; the concrete feature
 * layers live in their own packages and extend each other in this order:
 *
 * <pre>
 *   RuntimeSupport (game)  - state, constants, feedback, damage helpers, HUD/map/weapon forwarding
 *     ZombieManager (zombie) - spawning, navigation, rounds, death, cleanup
 *       GameManager (game) - lifecycle, status, public entry points
 * </pre>
 *
 * <p>R4-05 removed the former {@code DebugCommands} base class from this
 * chain: its {@code /zombies debug} behaviour now lives in
 * {@code runtime.admin.AdminDebugService}, wired to the live runtime through
 * the {@code AdminDebugHost} port implemented by {@code GameManager}.</p>
 *
 * <p>R4-01 removed the former {@code HudManager} superclass from this chain as
 * well: all HUD state and behaviour now lives in the single
 * {@code runtime.hud.HudService} instance, reached through the {@code HudHost}
 * port implemented by {@code GameManager}. The one-line protected HUD
 * forwarders below keep the historical {@code updateHud()/syncPerkEffects()/…}
 * call sites in the chain unchanged; {@code hud.HudManager} is a static-helper
 * utility only.</p>
 *
 * <p>R4-02 also removed the former {@code MapRuntime} superclass from this
 * chain: the map windows/doors/holograms/component displays/block journal/
 * interaction hints now live in the single {@code runtime.map.MapService}
 * reached through the {@code MapHost} port implemented by {@code GameManager}.
 * The one-line protected/public map forwarders below keep the existing call
 * sites in {@code ZombieManager}/{@code WeaponCombat}/{@code GameManager}/
 * {@code M4Runtime} unchanged; {@code map.MapRuntime} keeps only its pure
 * static helpers ({@code doorOpenedMessage}/{@code doorOpenedTitle}/
 * {@code componentDisplayIcon}).</p>
 *
 * <p>R4-04 removed the former {@code WeaponEffects}/{@code WeaponSkills}/
 * {@code WeaponCombat} superclass chain as well: weapon FX, skill and combat
 * behaviour now lives in the three {@code runtime.weapon} services
 * ({@code WeaponFxService}, {@code WeaponSkillService},
 * {@code WeaponCombatService}), wired to the live runtime through the
 * {@code WeaponHost} port implemented by {@code GameManager}. The one-line
 * weapon forwarders below keep the event entry points / periodic tasks used by
 * {@code GameListener} and {@code GameManager} unchanged; the old
 * {@code weapon.WeaponEffects}/{@code WeaponSkills}/{@code WeaponCombat} classes
 * are static-helper utilities only.</p>
 *
 * <p>State is held here once so every feature layer sees the same session,
 * world, zombies, window runtimes and block-change journal. Pure authority for
 * economy/rounds remains in {@link GameSession}.</p>
 *
 * <p>Since P3 (R3-01) this class also implements the read-only
 * {@link GameContext} port. Every port method below returns the existing live
 * field / a live unmodifiable view / the one existing service instance — no
 * state is copied, cached or migrated. Since R4-04 {@code zombies()} is
 * implemented here again (returning the one live backing map) because the old
 * {@code WeaponCombat} accessor left the chain.</p>
 */

public final class RuntimeSupport implements GameContext, GameLifecycleState {

    protected RuntimeSupport(final Plugin plugin, final WorldView worldManager,
                             final GameManager owner) {
        this.plugin = plugin;
        this.worldManager = worldManager;
        this.weaponItems = new WeaponItemFactory(plugin);
        this.skillItems = new SkillItemFactory(plugin);
        this.m4Runtime = new M4Runtime(owner, plugin, weaponItems, skillItems);
        this.zombieKey = new NamespacedKey(plugin, "zombie_session");
        this.sessionCarrierKey = new NamespacedKey(plugin, "aa_chagluglu_carrier");
    }
    public static final long HUD_PERIOD_TICKS = 10L;

    /** Hitscan limit (not an officially published per-weapon range). */
    public static final double WEAPON_RANGE = 32.0;

    public static final double WEAPON_HITBOX = 0.35;

    /**
     * P7 R7-02 Sniper penetration: the Wiki row says "爆头穿透 2 僵尸" /
     * "Penetrate: 1", i.e. one trigger pull can hit the primary target plus
     * one more zombie lined up behind it (2 targets total). [sourced rule]
     */
    public static final int SNIPER_PIERCE_TARGETS = 2;

    /** Shotgun AOE blast reach (remake approximation; not an official published range). */
    public static final double SHOTGUN_RANGE = 24.0;

    /**
     * Hitbox radius used when a single shotgun pellet's ray tests for a zombie.
     * Each pellet is a real ray now (no cone auto-targeting), so a slightly
     * wider-than-normal 0.4 block hitbox keeps the spread from slipping past a
     * zombie's thin default box at range -- [remake] value, not published.
     */
    public static final double SHOTGUN_PELLET_HITBOX = 0.4;

    /**
     * Inside this distance the frontal cone test is relaxed: at point-blank
     * range a zombie's torso is well below the eye ray, so its angular offset
     * can exceed the 18-degree cone even though it is directly in front of the
     * shotgun. Close targets still need line of sight and to be in front.
     */
    public static final double SHOTGUN_POINT_BLANK_RADIUS = 3.0;

    public static final double SHOTGUN_POINT_BLANK_MIN_DOT = 0.25;

    /** A blast target may be at most this far behind a visible block and still be in the open. */
    public static final double SHOTGUN_LINE_OF_SIGHT_MARGIN = 0.75;

    public static final double WINDOW_BREAK_RADIUS_DEFAULT = 2.5;

    /** Heal skill: self 8 hearts = 16 HP, nearby players 4 hearts = 8 HP (grade-E source). */
    public static final double HEAL_SELF_HP = 16.0;

    public static final double HEAL_ALLY_HP = 8.0;

    /** [remake] ally search radius for Heal; the source does not publish one. */
    public static final double HEAL_ALLY_RADIUS = 8.0;

    /** Lightning Rod: 80 damage to the aimed target and nearby zombies, up to ~50 (grade-E source). */
    public static final double LIGHTNING_ROD_DAMAGE = 80.0;

    public static final int LIGHTNING_ROD_MAX_TARGETS = 50;

    /** [remake] radius around the primary target for Lightning Rod; source gives no radius. */
    public static final double LIGHTNING_ROD_CHAIN_RADIUS = 10.0;

    /** [remake] forward cone used when the crosshair ray is not exactly on a zombie. */
    public static final double LIGHTNING_ROD_AIM_CONE_DEGREES = 25.0;

    /** [remake] search radius for the Puncher's splash targets around the primary victim. */
    public static final double PUNCHER_SPLASH_RADIUS = 4.0;

    /**
     * Rainbow Rifle / Ultimate Pistol burst cadence: one projectile per
     * <b>2</b> server ticks (100 ms), so a 2/3/4-shot burst spans
     * 100/200/300 ms. The sources do not publish an inter-projectile delay;
     * 100 ms is a {@code [remake]} value (2026-12-20 10:53 user feedback: the
     * Ultimate Pistol's two shots must each be audible — at 50 ms the two
     * gun sounds merged into one) and still keeps even the 4-round Rainbow III
     * burst (300 ms) inside its 0.20 s trigger cadence window. One trigger pull
     * pays for all of its rounds up front and starts the normal weapon
     * cooldown; the burst only determines how those paid-for projectiles are
     * delivered.
     */
    public static final long MULTI_SHOT_BURST_TICKS = 2L;

    /**
     * Rainbow Rifle trail palette. Uses colored dust with a from→to color
     * transition rather than ENTITY_EFFECT/potion particles: the user
     * described the original as colour-changing particles and explicitly
     * ruled out potion-effect particles (2026-12-18 23:41). The exact
     * original particle is unknown, so this cycling redstone-dust rendering
     * is a documented [remake] visual choice.
     */
    public static final Color[] RAINBOW_DUST_COLORS = {
            Color.fromRGB(255, 59, 48),   // red
            Color.fromRGB(255, 149, 0),   // orange
            Color.fromRGB(255, 214, 10),  // yellow
            Color.fromRGB(52, 199, 89),   // green
            Color.fromRGB(50, 173, 230),  // cyan
            Color.fromRGB(0, 122, 255),   // blue
            Color.fromRGB(175, 82, 222),  // purple
            Color.fromRGB(255, 45, 146)   // magenta
    };

    /** Gold Digger trail dust: no particle evidence in the docs; gold [remake]. */
    protected static final Color GOLD_DIGGER_DUST = Color.fromRGB(255, 199, 44);

    public record TrackedZombie(LivingEntity entity, ZombieKind kind) {
    }

    /** A component hologram whose text is only shown to a nearby player. */
    public record ComponentLabel(int componentIndex, Location pos, UUID standId) {
    }

    /**
     * A mini armor stand at an armor shop that shows the next set for sale.
     * {@code componentId} links the stand back to its
     * {@link io.github.zombiesaa.map.ComponentDefinition} so a right-click on
     * the visible stand can buy the next tier (2026-12-20 user feedback:
     * buy by clicking the mini armor stand, not a hidden trigger).
     */
    public record ArmorDisplay(Location pos, UUID standId, String componentId) {
    }

    public record BlockChange(BlockPos pos, BlockData original) {
    }

    /** What one pellet's ray resolved to; used for damage, particles and tracers. */
    public record PelletTrace(RayTraceResult entityHit, RayTraceResult blockHit,
                               double blockDistance, Location endpoint) {
    }

    /** One zombie caught inside the Shotgun's frontal AOE cone. */
    public record ShotgunTarget(LivingEntity entity, String name, double distance,
                                 double angleDegrees, Location center) {
    }

    /** Per-target totals for one trigger pull (the Shotgun's 10 pellets share one summary). */
    public static final class HitAccumulator {
        public final String name;
        public double damage;
        public long gold;
        public int pelletsHit;
        public int projectilesHit;
        public boolean killed;
        public boolean critical;

        public HitAccumulator(final String name) {
            this.name = name;
        }
    }

    public static final class WindowRuntime {
        public final WindowDefinition definition;
        public final List<BlockPos> positions = new ArrayList<>();
        public final List<BlockData> originalData = new ArrayList<>();
        public final boolean[] broken;

        public WindowRuntime(final WindowDefinition definition) {
            this.definition = definition;
            this.broken = new boolean[definition.blocks().size()];
        }

        public int totalBoards() {
            return positions.size();
        }

        public int remainingIntact() {
            int intact = 0;
            for (int i = 0; i < positions.size(); i++) {
                if (!broken[i]) {
                    intact++;
                }
            }
            return intact;
        }

        public int nearestIntact(final Location location) {
            int best = -1;
            double bestDistance = Double.MAX_VALUE;
            for (int i = 0; i < positions.size(); i++) {
                if (broken[i]) {
                    continue;
                }
                final BlockPos pos = positions.get(i);
                final double dx = location.getX() - pos.centerX();
                final double dy = location.getY() - pos.y();
                final double dz = location.getZ() - pos.centerZ();
                final double distance = dx * dx + dy * dy + dz * dz;
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = i;
                }
            }
            return best;
        }

        public int lastBroken() {
            for (int i = positions.size() - 1; i >= 0; i--) {
                if (broken[i]) {
                    return i;
                }
            }
            return -1;
        }
    }

    protected final Plugin plugin;

    protected final WorldView worldManager;

    protected final WeaponItemFactory weaponItems;

    protected final SkillItemFactory skillItems;

    protected final M4Runtime m4Runtime;

    /**
     * The single HUD service (R4-01). It owns all HUD state (sidebar, XP bar,
     * boss bars, Tab names, action-bar feedback). Assigned once by the
     * {@code GameManager} constructor immediately after {@code super(...)} and
     * null only during construction before that assignment; the chain
     * talks to it through the one-line forwarders below.
     */
    protected HudService hudService;

    /**
     * The single map service (R4-02). It owns the 10 former MapRuntime fields
     * (label/hologram registries, interaction hints, window repair state) while
     * the shared map containers (windowRuntimes/blockChanges/recordedChanges/
     * componentDisplays/componentLabels/armorDisplays/doorHolograms) stay in
     * this class and are reached live through {@code MapHost}. Assigned once by
     * the {@code GameManager} constructor right after {@code hudService}.
     */
    protected MapService mapService;

    /**
     * The single weapon FX service (R4-04): owns the per-family {@code familyFx}
     * strategy registry; assigned by the {@code GameManager} constructor after
     * the map service.
     */
    protected WeaponFxService weaponFxService;

    /**
     * The single weapon skill service (R4-04): stateless Heal/Lightning Rod
     * casting, wired to {@link #weaponFxService}; assigned by GameManager.
     */
    protected WeaponSkillService weaponSkillService;

    /**
     * The single weapon combat service (R4-04): owns the former WeaponCombat
     * instance fields ({@code behaviors}, throttle maps, rainbow tick counter);
     * implements {@code WeaponContext} for the behavior classes.
     */
    protected WeaponCombatService weaponCombatService;

    protected final NamespacedKey zombieKey;

    /**
     * Marker of the hidden Chagluglu carrier zombie (the private key in
     * {@code ZombieManager} uses the same namespace/key string). The carrier is
     * deliberately NOT in {@link #zombies}, but it belongs to the monster side
     * for the no-infighting guards.
     */
    protected final NamespacedKey sessionCarrierKey;

    protected final Map<String, MapDefinition> maps = new LinkedHashMap<>();

    protected GameSession session;

    protected MapDefinition activeMap;

    protected World activeWorld;

    protected Location activeSpawn;

    protected final Map<UUID, PlayerHud> huds = new HashMap<>();

    protected final Map<UUID, TrackedZombie> zombies = new LinkedHashMap<>();

    protected final List<BlockChange> blockChanges = new ArrayList<>();

    protected final Set<BlockPos> recordedChanges = new HashSet<>();

    protected final Map<String, WindowRuntime> windowRuntimes = new LinkedHashMap<>();

    protected final Map<UUID, Long> nextWindowBreak = new HashMap<>();

    /**
     * Legacy per-player repair timer (kept only so the existing ZombieManager
     * cleanup clears still compile). 2026-12-20 NamuWiki rules replaced it with
     * the per-window owner + 1 s timer in {@code MapRuntime.windowRepairStates}
     * (one repairer per window, no multi-player speed-up).
     */
    protected final Map<UUID, Long> sneakRepairNextAt = new HashMap<>();

    protected final Map<String, UUID> doorHolograms = new HashMap<>();

    protected final List<UUID> componentDisplays = new ArrayList<>();

    /** Proximity-gated component text holograms (only the nearest one is shown). */
    protected final List<ComponentLabel> componentLabels = new ArrayList<>();

    /** Small armor stands at armor shops showing the next set for sale. */
    protected final List<ArmorDisplay> armorDisplays = new ArrayList<>();

    /** Zombie UUID -> next allowed player-chase repath (ms since epoch). */
    protected final Map<UUID, Long> zombieNavNext = new HashMap<>();

    /** Per-player deadline until which transient actionbar feedback must not be overwritten by the HUD tick. */
    protected final Map<UUID, Long> actionBarUntil = new HashMap<>();

    /**
     * Zombie UUID -> deadline until which fire ticks from Flamethrower are
     * allowed. Without this the legacy daylight-burn guard would clear the
     * burn every tick and Flamethrower could never ignite anything.
     */
    protected final Map<UUID, Long> burnUntil = new HashMap<>();

    /** Victims whose next EntityDamageByEntityEvent is our own hitscan/debug damage. */
    protected final Set<UUID> internalDamageVictims = new HashSet<>();

    /**
     * Victim UUID -> armor-bypassing (critical) share of the hit currently
     * being delivered by {@link #damageZombieFromSession(LivingEntity, Player,
     * double, double)}. Read synchronously by
     * {@code GameManager.applySessionArmorRules} at EntityDamageEvent
     * MONITOR: the bypass share lands in full and only the remaining share is
     * reduced by the flat 1.8 armor / the Mega Magma custom armor layer.
     * Removed in the same finally block as {@link #internalDamageVictims}, so
     * it is empty outside that synchronous call (2026-12-20 task-39/40; since
     * the 10:42 correction the bypass is the full ×1.5 critical damage).
     */
    protected final Map<UUID, Double> pendingArmorBypass = new HashMap<>();

    protected BukkitTask countdownTask;

    protected BukkitTask hudTask;

    /** 1-tick task that keeps weapon item stack counts + reload durability bars in sync. */
    protected BukkitTask reloadBarTask;

    protected BukkitTask roundTask;

    /**
     * M5: delayed per-wave spawn tasks of the round in progress. Every wave
     * with {@code at > 0} is scheduled as one of these; they are cancelled when
     * the round is replaced/ends or the session is cleaned up, and stale
     * callbacks are additionally guarded by the round number.
     */
    protected final List<BukkitTask> waveTasks = new ArrayList<>();

    /** Waves already released in the current round (also the index of the next wave). */
    protected int wavesSpawned;

    /** Total waves of the round in progress (0 when no round has been started). */
    protected int wavesTotal;

    /** Per-wave "already released" flags of the round in progress (length == wavesTotal). */
    protected boolean[] wavesReleased = new boolean[0];

    /** Wall-clock ms when the next pending wave is due; 0 when no wave is pending. */
    protected long nextWaveAtMillis;

    /**
     * Wall-clock ms when the current round started (set by
     * {@code ZombieManager.spawnRound}). 0 means no round is in progress.
     * Reset by {@link #resetWaveState()} on game over / session cleanup.
     */

    /**
     * Wall-clock ms when round 1 of the current game started (set once by
     * {@code ZombieManager.spawnRound} on the first round of the session and
     * never overwritten by later rounds). The every-10-rounds "clear time"
     * chat line reports {@code now - roundsClockStartedAtMillis}, i.e. the
     * cumulative time of all rounds cleared so far (2026-12-20 feedback:
     * "每 10 回合汇报用时是前面所有回合的用时，而不是当前这一个回合的用时").
     * 0 means the clock is not running. Reset by {@link #resetWaveState()} on
     * game over / session cleanup / abort / shutdown so each new game starts
     * from a fresh clock.
     */

    /**
     * Pure rule set of the active map (R2-04): parsed from {@link #activeMap}
     * on every call by {@code MapRuleResolver} — no state is copied or cached.
     * AA maps get the AA rules (UFO + Endgame, 105 rounds, 12 power-up locks,
     * 3 gun slots, AA intro); DE/BB/PR get the shared Standard30 rules (no
     * UFO/Endgame, 30 rounds, 2 shared power-up patterns, 2/3 gun slots,
     * display-name intro). No active map ({@code null}) returns the AA
     * default so legacy single-map runtime paths keep working unchanged.
     *
     * <p>Exposed as a public accessor (inherited by {@code GameManager}) so
     * helpers outside the inheritance chain — {@code PowerUpService},
     * {@code PlayerHud}, the P3 {@code GameContext} — can read the same
     * rules without a second map/rules field.</p>
     */
    public MapRules currentMapRules() {
        return MapRuleResolver.forMap(activeMap);
    }

    // ------------------------------------------------- GameContext port (R3-01)
    //
    // Read-only views over the existing fields declared above. Nothing is
    // copied, cached or migrated: these accessors are the port through which
    // future services read the single live state. Writes stay on the existing
    // GameManager / GameSession / feature-layer paths in P3.

    @Override
    public Plugin plugin() {
        return plugin;
    }

    @Override
    public WorldView worldManager() {
        return worldManager;
    }

    /**
     * Live unmodifiable view of {@link #maps} (never a copy): maps added or
     * removed through the existing loading path stay visible, while callers
     * cannot mutate the backing map through this port.
     */
    @Override
    public Map<String, MapDefinition> maps() {
        return Collections.unmodifiableMap(maps);
    }

    @Override
    public GameSession session() {
        return session;
    }

    @Override
    public MapDefinition activeMap() {
        return activeMap;
    }

    @Override
    public World activeWorld() {
        return activeWorld;
    }

    /**
     * Live view of currently tracked zombies, keyed by the zombie entity UUID.
     * Read-only by contract (same legacy accessor that used to live on
     * WeaponCombat); R4-04 moved it here after the weapon chain left the
     * inheritance hierarchy. The map is not copied or wrapped.
     */
    @Override
    public Map<UUID, TrackedZombie> zombies() {
        return zombies;
    }

    /**
     * Defensive clone, matching the existing {@code GameManager.activeSpawn()}
     * contract: mutating the returned {@link Location} never changes state.
     */
    @Override
    public Location activeSpawn() {
        return activeSpawn == null ? null : activeSpawn.clone();
    }

    /**
     * Delegates to {@link #currentMapRules()}: resolves the rules of
     * {@link #activeMap} on every call (AA default when no map is active).
     * Nothing is cached.
     */
    @Override
    public MapRules mapRules() {
        return currentMapRules();
    }

    @Override
    public WeaponItemFactory weaponItems() {
        return weaponItems;
    }

    @Override
    public SkillItemFactory skillItems() {
        return skillItems;
    }

    @Override
    public M4Runtime m4Runtime() {
        return m4Runtime;
    }

    @Override
    public boolean cleaningUp() {
        return lifecycleState.isCleaningUp();
    }

    /** Writes the live lifecycle flag; used by GameManager's legacy setter wrapper. */
    public void setCleaningUp(final boolean value) {
        lifecycleState.setCleaningUp(value);
    }

    // ------------------------------------------------- HUD forwarding layer (R4-01)
    //
    // HudManager is no longer a superclass: its instance state and behaviour
    // live in the single runtime.hud.HudService assigned by GameManager right
    // after super(...). These forwarders keep the existing updateHud() /
    // syncPerkEffects() / updateXpBar() / ... call sites in the chain unchanged
    // and hold no state of their own.

    protected void updateHud() {
        hudService.updateHud();
    }

    protected void updateTabNames() {
        hudService.updateTabNames();
    }

    protected void restoreTabNames() {
        hudService.restoreTabNames();
    }

    protected void updateXpBar(final Player player, final GamePlayer gp, final long now) {
        hudService.updateXpBar(player, gp, now);
    }

    protected void syncPerkEffects(final Player player, final GamePlayer gp) {
        hudService.syncPerkEffects(player, gp);
    }

    protected void renderHotbarPlaceholders(final Player player, final GamePlayer gp) {
        hudService.renderHotbarPlaceholders(player, gp);
    }

    protected void tickPowerUpBars() {
        hudService.tickPowerUpBars();
    }

    protected void clearPowerUpBars() {
        hudService.clearPowerUpBars();
    }

    protected void clearPowerUpBars(final UUID playerId) {
        hudService.clearPowerUpBars(playerId);
    }

    protected void clearIntroBars() {
        hudService.clearIntroBars();
    }

    /** Starts the 2-tick merged power-up bossbar refresh (was the inherited powerUpBarTask field). */
    protected void startPowerUpBarTask() {
        hudService.startPowerUpBarTask();
    }

    /** Cancels the 2-tick merged power-up bossbar refresh (was the inherited powerUpBarTask field). */
    protected void cancelPowerUpBarTask() {
        hudService.cancelPowerUpBarTask();
    }

    // ------------------------------------------------- Map forwarding layer (R4-02)
    //
    // MapRuntime is no longer a superclass: its instance state and behaviour
    // live in the single runtime.map.MapService assigned by GameManager right
    // after hudService. These forwarders keep the existing call sites in
    // ZombieManager / WeaponCombat / GameManager / M4Runtime unchanged and hold
    // no state of their own. The public three are called from M4Runtime via the
    // GameManager instance; the rest were protected in MapRuntime and stay
    // protected here. hasInteractionHint is NOT a forwarder: HudService asks
    // GameManager.hudInteractionHint(), which calls mapService.hasInteractionHint.

    protected WindowRuntime nearestWindowTo(final Location loc, final double radius) {
        return mapService.nearestWindowTo(loc, radius);
    }

    protected boolean isInteriorSide(final WindowRuntime runtime, final Location loc) {
        return mapService.isInteriorSide(runtime, loc);
    }

    protected Location interiorWindowSpot(final WindowRuntime runtime) {
        return mapService.interiorWindowSpot(runtime);
    }

    protected boolean breakWindowBoardAt(final WindowRuntime runtime, final int index) {
        return mapService.breakWindowBoardAt(runtime, index);
    }

    protected void initWindowRuntimes() {
        mapService.initWindowRuntimes();
    }

    protected void handleDoorClick(final Player player, final GamePlayer gp, final DoorDefinition door) {
        mapService.handleDoorClick(player, gp, door);
    }

    protected void restoreBlocks() {
        mapService.restoreBlocks();
    }

    protected void setSessionBlock(final Block block, final BlockData data) {
        mapService.setSessionBlock(block, data);
    }

    protected void restoreSessionBlocks(final Set<BlockPos> positions) {
        mapService.restoreSessionBlocks(positions);
    }

    protected String spawnAreaOf(final SpawnPointDefinition point) {
        return mapService.spawnAreaOf(point);
    }

    protected boolean isSpawnAreaActive(final String area) {
        return mapService.isSpawnAreaActive(area);
    }

    protected void tickSneakRepairs() {
        mapService.tickSneakRepairs();
    }

    protected Optional<DoorDefinition> doorForInteraction(final BlockPos pos) {
        return mapService.doorForInteraction(pos);
    }

    protected void spawnDoorHolograms() {
        mapService.spawnDoorHolograms();
    }

    protected void clearDoorHolograms() {
        mapService.clearDoorHolograms();
    }

    protected void spawnComponentDisplays() {
        mapService.spawnComponentDisplays();
    }

    protected void clearComponentDisplays() {
        mapService.clearComponentDisplays();
    }

    public boolean isComponentDisplayEntity(final UUID entityId) {
        return mapService.isComponentDisplayEntity(entityId);
    }

    public ComponentDefinition armorShopForEntity(final UUID entityId) {
        return mapService.armorShopForEntity(entityId);
    }

    public ComponentDefinition floatingShopForEntity(final UUID entityId) {
        return mapService.floatingShopForEntity(entityId);
    }

    protected void updateArmorDisplays() {
        mapService.updateArmorDisplays();
    }

    protected void updateComponentLabelVisibility() {
        mapService.updateComponentLabelVisibility();
    }

    protected void tickInteractionHints() {
        mapService.tickInteractionHints();
    }

    protected ComponentDefinition floatingShopLookingAt(final Player player, final double reach) {
        return mapService.floatingShopLookingAt(player, reach);
    }

    protected void restoreDoorBlocks() {
        mapService.restoreDoorBlocks();
    }

    protected void cleanupArenaDecor() {
        mapService.cleanupArenaDecor();
    }

    // ------------------------------------------------- Weapon forwarding layer (R4-04)
    //
    // WeaponEffects/WeaponSkills/WeaponCombat are no longer superclasses: their
    // instance state/behaviour live in the three runtime.weapon services created
    // by GameManager (fxService -> skillService -> combatService). These
    // forwarders keep the existing event entry points (GameListener), periodic
    // task references (GameManager) and super.* override hooks unchanged and
    // hold no state of their own.

    public void handleInteract(final PlayerInteractEvent event) {
        weaponCombatService.handleInteract(event);
    }

    public void handleEntityDamageByEntity(final EntityDamageByEntityEvent event) {
        weaponCombatService.handleEntityDamageByEntity(event);
    }

    public void handleItemHeld(final PlayerItemHeldEvent event) {
        weaponCombatService.handleItemHeld(event);
    }

    public void handlePlayerItemConsume(final PlayerItemConsumeEvent event) {
        weaponCombatService.handlePlayerItemConsume(event);
    }

    public void handlePlayerItemDamage(final PlayerItemDamageEvent event) {
        weaponCombatService.handlePlayerItemDamage(event);
    }

    public void applyBurn(final LivingEntity target, final long now) {
        weaponCombatService.applyBurn(target, now);
    }

    protected boolean isHitscanTarget(final Entity entity) {
        return weaponFxService.isHitscanTarget(entity);
    }

    protected void tickWeaponItems() {
        weaponCombatService.tickWeaponItems();
    }

    protected void handleReload(final Player player, final GamePlayer gp, final WeaponType type) {
        weaponCombatService.handleReload(player, gp, type);
    }

    protected float reloadPitch(final WeaponType type) {
        return weaponFxService.reloadPitch(type);
    }

    /** True while the current round still has waves waiting to be released. */
    public boolean hasPendingWaves() {
        return wavesSpawned < wavesTotal;
    }

    /** Cancels every pending wave-spawn task of the current round. */
    protected void cancelWaveTasks() {
        for (final BukkitTask task : waveTasks) {
            cancelTask(task);
        }
        waveTasks.clear();
        nextWaveAtMillis = 0L;
    }

    protected BukkitTask gameOverTask;

    protected BukkitTask windowRepairTask;

    /** 1-tick task that runs the manual melee of Slime / Magma-Cube zombies (walking is PathNavigation-driven). */
    protected BukkitTask slimeWalkTask;

    /** Players whose Rainbow/Ultimate Pistol burst is still firing. */
    protected final Set<UUID> activeBursts = new HashSet<>();

    /** Delayed burst tasks, cancelled with the session. */
    protected final Set<BukkitTask> burstTasks = new HashSet<>();

    /**
     * R4-07: the lifecycle counters/flags live in the P3 LifecycleState holder,
     * owned once here. RuntimeSupport's accessors below delegate to it; there
     * are no duplicate primitive fields left.
     */
    final LifecycleState lifecycleState = new LifecycleState();




    /** Default matches config game.countdown-seconds=30; readTimingConfig overrides per session. */

    /**
     * Legacy {@code game.round-gap-seconds} value. Since the 2026-12-20
     * feedback rounds chain directly on the next tick, so this is no longer
     * used to delay the round transition; it is kept only for config
     * compatibility and the GAME_TIMING status line.
     */


    protected long windowBreakIntervalMillis = 1500L;

    protected double windowBreakRadius = WINDOW_BREAK_RADIUS_DEFAULT;

    /** M4: chance per zombie kill to drop one team power-up item (0 disables drops). */
    protected double powerUpDropChance = 0.10;

    /** M4: how long an unclaimed power-up drop remains before despawning. */
    protected int powerUpDropLifetimeSeconds = 30;

    protected static String perkSummary(final GamePlayer gp) {
        if (gp.getPerks().isEmpty()) {
            return "none";
        }
        final StringBuilder builder = new StringBuilder();
        for (final PerkType perk : gp.getPerks()) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(perk.getId());
            if (perk == PerkType.EXTRA_HEALTH) {
                builder.append(':').append(gp.getExtraHealthTier());
            } else if (perk == PerkType.ULTIMATE) {
                builder.append(':').append(gp.getUltimatePerkTier());
            }
        }
        return builder.toString();
    }

    public static int clampInt(final int value, final int min, final int max) {
        return Math.max(min, Math.min(max, value));
    }

    protected static long ceilSeconds(final long millis) {
        return Math.max(1L, (Math.max(0L, millis) + 999L) / 1000L);
    }

    protected Player nearestAlivePlayer(final Location from) {
        Player best = null;
        double bestDistance = Double.MAX_VALUE;
        for (final GamePlayer gp : session.getPlayers()) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)) {
                continue;
            }
            if (player.getWorld() != from.getWorld()) {
                continue;
            }
            final double distance = player.getLocation().distanceSquared(from);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = player;
            }
        }
        return best;
    }

    protected void playWorldSound(final Location location, final Sound sound, final float volume, final float pitch) {
        for (final Player player : onlineParticipants()) {
            player.playSound(location, sound, volume, pitch);
        }
    }

    protected static String formatDamage(final double damage) {
        if (Math.abs(damage - Math.rint(damage)) < 0.0001) {
            return Long.toString(Math.round(damage));
        }
        return String.format(Locale.ROOT, "%.1f", damage);
    }

    /**
     * True when {@code entity} is a tracked session monster immune to
     * <b>gun / skill / Puncher knockback</b> (task-29 + task-38): the four
     * Giant forms (gold / iron / diamond / rainbow) and The Old One.
     *
     * <p>Giants also carry {@code KNOCKBACK_RESISTANCE=1.0} at spawn. The Old
     * One is <b>plugin-side only</b> (no resistance attribute): its velocity
     * is protected here by the {@link #applyKnockback} early return and by the
     * pre-hit velocity snapshot in {@link #damageZombieFromSession}, while
     * explosions and melee knockback remain untouched. Other kinds keep their
     * normal knockback behaviour.</p>
     */
    protected boolean isGunKnockbackImmune(final Entity entity) {
        if (entity == null) {
            return false;
        }
        final TrackedZombie tracked = zombies.get(entity.getUniqueId());
        return tracked != null && ZombieRoundStats.isGunKnockbackImmune(tracked.kind());
    }

    /**
     * Pushes a struck zombie away from the attacker (Puncher multi-target
     * knockback). The four Giant forms (task-29) and The Old One (task-38) are
     * immune to gun / skill / Puncher knockback, so this helper never moves
     * them; every other zombie is pushed as before. The Old One's immunity is
     * plugin-side only (it keeps its normal explosion / melee knockback).
     */
    protected void applyKnockback(final Player attacker, final LivingEntity target,
                                  final double strength) {
        if (attacker == null || target == null || !target.isValid() || isGunKnockbackImmune(target)) {
            return;
        }
        Vector direction = target.getLocation().toVector().subtract(attacker.getLocation().toVector());
        direction.setY(0.0);
        if (direction.lengthSquared() < 0.0001) {
            direction = attacker.getLocation().getDirection().setY(0.0);
        }
        if (direction.lengthSquared() < 0.0001) {
            return;
        }
        direction.normalize().multiply(strength);
        // Flat knockback only: keep the push horizontal (no upward launch).
        direction.setY(0.0);
        final Vector pushed = target.getVelocity().add(direction);
        if (pushed.getY() > 0.0) {
            pushed.setY(0.0);
        }
        target.setVelocity(pushed);
    }

    /** True for a tracked zombie itself or a projectile shot by one. */
    protected boolean isZombieOrOwnedProjectile(final Entity damager) {
        if (damager == null) {
            return false;
        }
        if (zombies.containsKey(damager.getUniqueId())) {
            return true;
        }
        if (damager instanceof Projectile projectile) {
            final ProjectileSource shooter = projectile.getShooter();
            return shooter instanceof Entity shooterEntity
                    && zombies.containsKey(shooterEntity.getUniqueId());
        }
        return false;
    }

    /**
     * 2026-12-20 user feedback "还要做好防止怪物内讧": true when {@code entity}
     * belongs to the current session's monster side. That includes every
     * tracked zombie of any kind (the tracked Chagluglu squid among them), the
     * hidden untracked Chagluglu carrier zombie (PDC
     * {@code aa_chagluglu_carrier}) and an orphan / already-unregistered
     * zombie that still carries this session's {@code zombie_session} tag.
     *
     * <p>Players and all non-session entities are never part of this set, so
     * player weapons/skills and monster -> player damage are unaffected.</p>
     */
    protected boolean isSessionMonster(final Entity entity) {
        if (entity == null) {
            return false;
        }
        // Players are never part of the monster side, even if a stale PDC tag
        // ever lingered on one: player damage and player victims must always
        // stay outside the no-infighting guards.
        if (entity instanceof Player) {
            return false;
        }
        if (zombies.containsKey(entity.getUniqueId())) {
            return true;
        }
        if (entity.getPersistentDataContainer().has(sessionCarrierKey, PersistentDataType.STRING)) {
            return true;
        }
        if (session == null) {
            return false;
        }
        final String tagged = entity.getPersistentDataContainer().get(zombieKey, PersistentDataType.STRING);
        return tagged != null && tagged.equals(session.getId().toString());
    }

    /**
     * The session monster responsible for {@code event}'s damage, or null when
     * the damage is player-caused, environmental or cannot be attributed.
     *
     * <p>Checks the event's entity damager first (melee/projectile direct
     * hits), then the Paper {@link DamageSource} causing/direct entity
     * (projectile shooter, explosion source), then the projectile shooter and
     * TNT priming entity for the cases where only the projectile / TNT itself
     * is the direct entity. A dead-but-still-referenced shooter is recognised
     * through the session {@code zombie_session} PDC tag, which survives its
     * removal from {@link #zombies}.</p>
     */
    protected Entity sessionMonsterDamager(final EntityDamageEvent event) {
        if (event == null) {
            return null;
        }
        if (event instanceof final EntityDamageByEntityEvent byEntity
                && isSessionMonster(byEntity.getDamager())) {
            return byEntity.getDamager();
        }
        final DamageSource source = event.getDamageSource();
        if (source != null) {
            final Entity causing = source.getCausingEntity();
            if (isSessionMonster(causing)) {
                return causing;
            }
            final Entity direct = source.getDirectEntity();
            if (isSessionMonster(direct)) {
                return direct;
            }
            if (direct instanceof final Projectile projectile) {
                final ProjectileSource shooter = projectile.getShooter();
                if (shooter instanceof final Entity shooterEntity && isSessionMonster(shooterEntity)) {
                    return shooterEntity;
                }
            }
            if (direct instanceof final TNTPrimed tnt && isSessionMonster(tnt.getSource())) {
                return tnt.getSource();
            }
        }
        return null;
    }

    /**
     * Applies damage that must bypass the Knife-only melee gate in
     * {@link #handleEntityDamageByEntity}. Runs synchronously on the server
     * thread; the marker is removed in a finally block.
     *
     * <p><b>Insta Kill kill gold (2026-12-19):</b> while Insta Kill is active
     * every hit delivered here against a tracked session zombie is lethal, so
     * it is paid the flat {@link GameSession#INSTA_KILL_KILL_GOLD} kill reward
     * (scaled by the session gold multiplier, e.g. 100 under Double Gold)
     * instead of per-projectile hit gold. This is the single centralized
     * payout for all {@code damageZombieFromSession} sources: hitscan,
     * multi-round bursts, shotgun pellets, chain lightning, flamethrower,
     * Puncher splash, Lightning Rod, Dragon's Wrath and debug killzombies.
     * Each dead zombie is paid exactly once because callers only invoke this
     * for a live tracked zombie, and the reward is credited before the damage
     * lands: the death handler may already move the session to GAME_OVER for
     * the final round's last zombie by the time {@code damage()} returns.</p>
     *
     * <p>The weapon behaviors suppress their own per-hit gold while
     * {@link #isInstaKillActiveFor} is true, so the only chat line an Insta
     * Kill kill produces is {@code +<reward> Gold} (no critical tag).</p>
     *
     * <p><b>G-06 (2026-12-20) — Insta Kill immunity:</b>
     * {@link #isInstaKillActiveFor} is false for the kinds listed in
     * {@link InstaKillRules#isImmune(ZombieKind)} (Ghast, every Giant form and
     * the Bosses Mega Blob / Mega Magma / World Ender). Those targets are not
     * boosted by {@link #withInstaKill}, never reach the Insta Kill +50 payout
     * above, and keep their normal per-hit gold via
     * {@link #awardWeaponHitGoldFor} while the power-up is active.</p>
     */
    public void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount) {
        damageZombieFromSession(target, attacker, amount, 0.0);
    }

    /**
     * Damage from a weapon/skill hit that also carries an armor-bypassing
     * (critical) share — 2026-12-20 10:42 task-40 final rule: a critical hit
     * deals 1.5x base damage and that full 1.5x amount IGNORES ARMOR (the flat
     * 1.8 armor and the Mega Magma 90-armor custom layer alike); non-critical
     * hits take the flat armor.
     *
     * @param armorBypassAmount the part of this hit that is the critical
     *                          (×1.5) damage and must ignore armor (clamped to
     *                          {@code [0, max(0, amount)]}). It is the
     *                          pre-Insta-Kill value: even when
     *                          {@link #withInstaKill} raises {@code amount} for
     *                          an Insta-Kill-eligible zombie, the bypass stays
     *                          at the original critical damage (never scaled
     *                          up). 0 for a non-critical hit or the 3-arg
     *                          overload, which keeps flat armor reduction.
     */
    public void damageZombieFromSession(final LivingEntity target, final Player attacker,
                                        final double amount, final double armorBypassAmount) {
        // Every player weapon/skill direct hit is scaled once here by the
        // neutral base multiplier (1.0) and, when enabled for this session, the
        // live player-count-scaled ULTIMATE PERK. Scale the critical
        // (armor-bypass) share by the same factor so a critical hit still
        // ignores armor on its full amplified amount. Gold and critical
        // detection are untouched.
        final double skillOutgoingMultiplier = attacker != null && weaponSkillService != null
                ? weaponSkillService.outgoingDamageMultiplier(attacker) : 1.0;
        double overclockMultiplier = 1.0;
        if (attacker != null && session != null && weaponItems != null) {
            final ItemStack mainHand = attacker.getInventory().getItemInMainHand();
            final int itemOc = weaponItems.overclockOf(mainHand);
            if (itemOc > 0) {
                overclockMultiplier = 1.0 + 0.15 * itemOc;
            } else {
                final GamePlayer gp = session.getPlayer(attacker.getUniqueId());
                final WeaponType held = weaponItems.weaponOf(mainHand);
                if (gp != null && held != null) {
                    final io.github.zombiesaa.core.session.WeaponState ws = gp.getWeapon(held);
                    if (ws != null) {
                        overclockMultiplier = ws.getOverclockDamageMultiplier();
                    }
                }
            }
        }
        final double outgoingMultiplier = (attacker != null && session != null
                ? session.getOutgoingDamageMultiplier(attacker.getUniqueId()) : 1.0)
                * skillOutgoingMultiplier
                * overclockMultiplier;
        final double scaledAmount = Math.max(0.0, amount) * outgoingMultiplier;
        final double scaledArmorBypass = Math.max(0.0, armorBypassAmount) * outgoingMultiplier;
        final UUID victimId = target.getUniqueId();
        final long now = System.currentTimeMillis();
        final boolean instaKill = isInstaKillActiveFor(target, now);
        final long instaKillGold = instaKill && attacker != null
                ? session.awardInstaKillKillGold(attacker.getUniqueId(), now) : 0L;
        // 2026-12-20 task-39/40: armor-bypassing (critical) share of this hit —
        // the full ×1.5 critical damage, clamped to the original hit size.
        // Under Insta Kill the boosted amount (health + 1000) is applied by
        // withInstaKill below, but the bypass stays the ORIGINAL critical
        // damage (not amplified).
        final double bypass = Math.max(0.0, Math.min(scaledArmorBypass, Math.max(0.0, scaledAmount)));
        // 2026-12-20 task-29 + task-38: Giants and The Old One are immune to
        // gun / skill / Puncher knockback. For Giants, KNOCKBACK_RESISTANCE =
        // 1.0 (set at spawn) should already turn the vanilla knockback of
        // target.damage(...) into a no-op; The Old One has no resistance
        // attribute (plugin-side only — explosions / melee still push it).
        // In both cases snapshot the velocity and restore it afterwards as the
        // authoritative guard (a pre-hit falling velocity is kept, any
        // hit-induced push is undone before the next movement tick).
        final boolean knockbackImmune = isGunKnockbackImmune(target);
        final Vector velocityBeforeHit = knockbackImmune ? target.getVelocity() : null;
        internalDamageVictims.add(victimId);
        if (bypass > 0.0) {
            pendingArmorBypass.put(victimId, bypass);
        }
        try {
            // 2026-12-24: no world data pack required for "原版 hypixel zombies
            // 没有伤害间隙". In 26.2 LivingEntity.hurtServer, the drop of a hit
            // whose amount <= lastHurt happens ONLY inside the
            // `invulnerableTime > invulnerableDuration / 2` branch (unless the
            // damage source is in #minecraft:bypasses_cooldown). Clearing
            // invulnerableTime right before every session weapon/skill hit takes
            // the normal full-damage path instead, so same-tick Zapper bounces
            // (A A A A / A B A B), burst hits and simultaneous shooters all land
            // in full. Bukkit's damage(double, Player) uses the vanilla
            // player_attack damage source (message_id "player", no
            // bypasses_armor), so death messages and the flat-1.8 armour rule
            // are unchanged; no custom damage type / datapack install needed.
            target.setNoDamageTicks(0);
            target.damage(withInstaKill(target, scaledAmount, now), attacker);
            if (knockbackImmune) {
                if (target.isValid()) {
                    target.setVelocity(velocityBeforeHit);
                }
            } else if (target.isValid() && target.getVelocity().getY() > 0.0) {
                // Vanilla damage from a player source nudges the victim upward; the
                // original game only pushes zombies back along the ground.
                final Vector v = target.getVelocity();
                target.setVelocity(new Vector(v.getX(), 0.0, v.getZ()));
            }
        } finally {
            internalDamageVictims.remove(victimId);
            pendingArmorBypass.remove(victimId);
        }
        final boolean dead = !target.isValid() || target.isDead() || target.getHealth() <= 0.0;
        if (dead && instaKillGold > 0L) {
            // Insta Kill kills never carry the critical tag, even when the shot
            // itself was aimed upward.
            sendGoldChat(attacker, instaKillGold, false);
        }
        if (attacker != null && weaponSkillService != null) {
            weaponSkillService.onSessionDamageDealt(attacker);
        }
    }

    /**
     * Whether Insta Kill would turn a hit against {@code target} into a kill
     * at {@code now}: the session is RUNNING, the target is a tracked session
     * zombie and the Insta Kill power-up is active.
     *
     * <p>G-06 (2026-12-20): the Ghast, every Giant form and the Boss family
     * (Mega Blob / Mega Magma / World Ender) are <b>immune</b> to Insta Kill
     * ({@link InstaKillRules#isImmune(ZombieKind)}; source: 护甲Perk与怪物Boss表
     * line 66 "对 Ghast/Giants/Boss 无效"). For those tracked kinds this method
     * is always {@code false}, so the whole Insta Kill pipeline — damage boost
     * in {@link #withInstaKill}, the flat +50 per-kill reward in
     * {@link #damageZombieFromSession}, the +50 chat line and the weapon-layer
     * hit-gold suppression — treats them like a normal (non-Insta-Kill) hit:
     * ordinary damage, ordinary per-hit / critical hit gold (still scaled by
     * Double Gold) and no Insta Kill bonus.</p>
     */
    protected boolean isInstaKillActiveFor(final LivingEntity target, final long now) {
        if (session == null || session.getPhase() != GamePhase.RUNNING || target == null) {
            return false;
        }
        final TrackedZombie tracked = zombies.get(target.getUniqueId());
        if (tracked == null || InstaKillRules.isImmune(tracked.kind())) {
            return false;
        }
        return session.isPowerUpActive(PowerUpType.INSTA_KILL, now);
    }

    /**
     * Insta Kill makes any session-delivered hit lethal against the ordinary
     * session zombies. Ghasts, Giants and Bosses are exempt through
     * {@link #isInstaKillActiveFor} / {@link InstaKillRules#isImmune(ZombieKind)}
     * (source: "对 Ghast/Giants/Boss 无效"), so they take the normal hit damage.
     */
    protected double withInstaKill(final LivingEntity target, final double baseDamage) {
        return withInstaKill(target, baseDamage, System.currentTimeMillis());
    }

    /** Time-aware {@link #withInstaKill(LivingEntity, double)} used by the hit and melee paths. */
    protected double withInstaKill(final LivingEntity target, final double baseDamage, final long now) {
        if (!isInstaKillActiveFor(target, now)) {
            return baseDamage;
        }
        return Math.max(baseDamage, target.getHealth() + 1_000.0);
    }

    /**
     * Target-aware weapon hit gold for one landed projectile / pellet / melee
     * hit (gap G-06, 2026-12-20).
     *
     * <p>While Insta Kill is active the flat per-kill reward replaces hit gold
     * — but only for the zombies Insta Kill can actually one-shot. A Ghast /
     * Giant / Boss is immune ({@link InstaKillRules#isImmune(ZombieKind)}): it
     * takes normal damage and keeps its normal per-hit / critical hit gold
     * (scaled by the session multiplier, Double Gold included) even while the
     * Insta Kill power-up is active, and never receives the Insta Kill +50.</p>
     *
     * <p>Returns 0 for an Insta-Kill-eligible tracked zombie (the weapon layer
     * then sends no hit-gold chat line; the flat reward will arrive from
     * {@link #damageZombieFromSession}) and for every refusal reason of
     * {@code GameSession.awardWeaponHitGold}: not RUNNING, unknown/null player
     * or negative {@code baseGold}. The amount is
     * {@code floor(baseGold * effectiveMultiplier / 100)} and saturates like
     * every other gold award.</p>
     */
    protected long awardWeaponHitGoldFor(final Player player, final LivingEntity target,
                                         final long baseGold, final long now) {
        if (player == null || baseGold < 0L || session == null || session.getPhase() != GamePhase.RUNNING) {
            return 0L;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null) {
            return 0L;
        }
        if (isInstaKillActiveFor(target, now)) {
            // Insta Kill one-shots this tracked zombie: its reward is the flat
            // +50 per kill credited by damageZombieFromSession, not hit gold.
            return 0L;
        }
        // Either Insta Kill is not active, or the target is immune (Ghast /
        // Giant / Boss): pay the same normal hit gold as awardWeaponHitGold,
        // which is suppressed globally while Insta Kill is active.
        final long reward = GameRules.applyPercent(baseGold,
                session.getGoldMultiplierPercent(now));
        gp.addGold(reward);
        return reward;
    }

    protected List<Player> onlineParticipants() {
        final List<Player> result = new ArrayList<>();
        if (session == null) {
            return result;
        }
        for (final GamePlayer gp : session.getPlayers()) {
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player != null && player.isOnline()) {
                result.add(player);
            }
        }
        return result;
    }

    protected void send(final CommandSender sender, final String message, final NamedTextColor color) {
        if (sender != null) {
            sender.sendMessage(Component.text(message, color));
        }
    }

    /**
     * task-49: per-recipient localised feedback. Players receive the line in
     * their own client language; console/RCON senders get English.
     */
    protected void send(final CommandSender sender, final LocalizedText.LocalizedLine line) {
        if (sender != null && line != null) {
            sender.sendMessage(line.at(LocalizedText.lang(sender)));
        }
    }

    /**
     * Chat gold feedback matching the original server's tellraw:
     * {@code +<gold> Gold[ (Critical Hit)]} — the gain is gold and a critical
     * hit appends {@code " (Critical Hit)"} in gold. Examples:
     * {@code +8 Gold}, {@code +12 Gold (Critical Hit)}, {@code +50 Gold}.
     *
     * <p><b>2026-12-20 user feedback:</b> the trailing gray running balance
     * {@code " (<total>)"} that a previous round added from the screenshots must
     * NOT be shown on the gold-gain line — the balance belongs in the sidebar,
     * not in every "+N Gold" chat message. It was removed here together with the
     * per-message {@code gp.getGold()} lookup.</p>
     *
     * <p>Never shown in the actionbar. A non-positive gold amount sends nothing
     * at all, so a "+0 Gold" line can never appear -- e.g. when Insta Kill has
     * suppressed the per-hit gold for a target that is not a tracked session
     * zombie.</p>
     *
     * <p><b>2026-12-20 screenshots:</b> an optional {@code sourceTag} appends
     * {@code " (<source>)"} in gold after the gain (and after any critical
     * tag), e.g. the Lightning Rod cast line {@code +50 Gold (Lightning Rod)}.
     * The two-argument form is unchanged; neither form ever shows the balance.</p>
     */
    protected void sendGoldChat(final Player player, final long gold, final boolean critical) {
        sendGoldChat(player, gold, critical, null);
    }

    /** Source-tagged gold feedback: {@code +<gold> Gold[ (Critical Hit)][ (<source>)]}. */
    protected void sendGoldChat(final Player player, final long gold, final boolean critical,
                                final String sourceTag) {
        if (player == null || gold <= 0L) {
            return;
        }
        final String lang = LocalizedText.lang(player);
        final String localizedSource = sourceTag == null ? null
                : (GameFeedbackText.LIGHTNING_ROD_SOURCE.equals(sourceTag)
                        ? GameFeedbackText.lightningRodSource(lang) : sourceTag);
        player.sendMessage(goldChatMessage(lang, gold, critical, localizedSource));
    }

    /**
     * Builds the original gold feedback line: {@code +<gold> Gold} in gold,
     * with {@code " (Critical Hit)"} in gold appended for a critical hit. No
     * trailing running balance (2026-12-20 user feedback: the real-time total
     * should not be shown here; the sidebar already shows gold).
     * The two-argument form never carries a source tag; see
     * {@link #goldChatMessage(long, boolean, String)} for the tagged variant.
     */
    static Component goldChatMessage(final long gold, final boolean critical) {
        return goldChatMessage(gold, critical, null);
    }

    /**
     * Source-tagged variant of {@link #goldChatMessage(long, boolean)}:
     * {@code +<gold> Gold[ (Critical Hit)][ (<sourceTag>)]}, all in gold, still
     * without the running balance. Text comes from
     * {@link GameFeedbackText#goldLine(long, boolean, String)}.
     */
    static Component goldChatMessage(final long gold, final boolean critical, final String sourceTag) {
        return Component.text(GameFeedbackText.goldLine(gold, critical, sourceTag), NamedTextColor.GOLD);
    }

    /**
     * task-49: localised gold-gain line. The historical no-lang overloads above
     * stay English for existing callers/tests; this one follows the receiver's
     * language ({@code +10 Gold} / {@code +10 金币}, {@code （暴击）}, source tag).
     */
    static Component goldChatMessage(final String lang, final long gold, final boolean critical,
                                     final String sourceTag) {
        return Component.text(GameFeedbackText.goldLine(lang, gold, critical, sourceTag),
                NamedTextColor.GOLD);
    }

    protected void broadcast(final String message, final NamedTextColor color) {
        broadcast(onlineParticipants(), message, color);
    }

    /** task-49: team broadcast rendered once per online participant in that player's language. */
    protected void broadcast(final LocalizedText.LocalizedLine line) {
        broadcast(onlineParticipants(), line);
    }

    protected static void broadcast(final List<Player> players, final String message, final NamedTextColor color) {
        for (final Player player : players) {
            if (player != null && player.isOnline()) {
                player.sendMessage(Component.text(message, color));
            }
        }
    }

    /** task-49: localised broadcast to {@code players}; renders once per online player. */
    protected static void broadcast(final List<Player> players, final LocalizedText.LocalizedLine line) {
        if (players == null || line == null) {
            return;
        }
        for (final Player player : players) {
            if (player != null && player.isOnline()) {
                player.sendMessage(line.at(LocalizedText.lang(player)));
            }
        }
    }

    protected static void actionBar(final Player player, final String message, final NamedTextColor color) {
        player.sendActionBar(Component.text(message, color));
    }

    /** task-49: localised actionbar for one player. */
    protected static void actionBar(final Player player, final LocalizedText.LocalizedLine line) {
        if (player != null && line != null) {
            player.sendActionBar(line.at(LocalizedText.lang(player)));
        }
    }

    /**
     * Sends transient actionbar feedback and reserves the actionbar for a
     * short moment so the 0.5s HUD tick (and state-update HUD calls) cannot
     * overwrite hit/kill/reload/door messages before the player can read them.
     */
    protected void feedback(final Player player, final String message,
                          final NamedTextColor color) {
        feedback(player, message, color, 900L);
    }

    protected void feedback(final Player player, final String message,
                          final NamedTextColor color, final long holdMillis) {
        actionBar(player, message, color);
        actionBarUntil.put(player.getUniqueId(),
                System.currentTimeMillis() + Math.max(0L, holdMillis));
    }

    /** task-49: localised transient actionbar feedback with the same 900 ms hold as the EN overloads. */
    protected void feedback(final Player player, final LocalizedText.LocalizedLine line) {
        feedback(player, line, 900L);
    }

    /** task-49: localised transient actionbar feedback with an explicit hold duration. */
    protected void feedback(final Player player, final LocalizedText.LocalizedLine line,
                            final long holdMillis) {
        if (player == null || line == null) {
            return;
        }
        actionBar(player, line);
        actionBarUntil.put(player.getUniqueId(),
                System.currentTimeMillis() + Math.max(0L, holdMillis));
    }

    protected void showTitleAll(final String title, final String subtitle,
                              final NamedTextColor titleColor, final NamedTextColor subtitleColor) {
        final Title shown = Title.title(
                Component.text(title, titleColor),
                Component.text(subtitle, subtitleColor),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(900), Duration.ofMillis(250)));
        for (final Player player : onlineParticipants()) {
            player.showTitle(shown);
        }
    }

    /**
     * task-49: team title rendered per online participant in that player's own
     * language; same 150/900/250 ms timing as the historical raw overload.
     */
    protected void showTitleAll(final LocalizedText.LocalizedLine title,
                                final LocalizedText.LocalizedLine subtitle,
                                final NamedTextColor titleColor, final NamedTextColor subtitleColor) {
        if (title == null || subtitle == null) {
            return;
        }
        final Title.Times times = Title.Times.times(Duration.ofMillis(150),
                Duration.ofMillis(900), Duration.ofMillis(250));
        for (final Player player : onlineParticipants()) {
            if (player != null && player.isOnline()) {
                final String lang = LocalizedText.lang(player);
                player.showTitle(Title.title(
                        title.at(lang).colorIfAbsent(titleColor),
                        subtitle.at(lang).colorIfAbsent(subtitleColor),
                        times));
            }
        }
    }

    /** task-49: team title with explicit timing; title/subtitle lines already carry their colours. */
    protected void showTitleAll(final LocalizedText.LocalizedLine title,
                                final LocalizedText.LocalizedLine subtitle,
                                final Title.Times times) {
        if (title == null || subtitle == null || times == null) {
            return;
        }
        for (final Player player : onlineParticipants()) {
            if (player != null && player.isOnline()) {
                final String lang = LocalizedText.lang(player);
                player.showTitle(Title.title(title.at(lang), subtitle.at(lang), times));
            }
        }
    }

    public static void cancelTask(final BukkitTask task) {
        if (task != null) {
            try {
                task.cancel();
            } catch (final RuntimeException ignored) {
                // already cancelled
            }
        }
    }

    /** Cancels every pending Rainbow/Ultimate Pistol burst and clears their in-flight guards. */
    protected void cancelBurstTasks() {
        for (final BukkitTask task : new ArrayList<>(burstTasks)) {
            cancelTask(task);
        }
        burstTasks.clear();
        activeBursts.clear();
    }

    /** Cancels pending wave tasks and forgets the wave counters (round end / cleanup). */
    public void resetWaveState() {
        cancelWaveTasks();
        wavesSpawned = 0;
        wavesTotal = 0;
        wavesReleased = new boolean[0];
        lifecycleState.setRoundStartedAtMillis(0L);
        lifecycleState.setRoundsClockStartedAtMillis(0L);
    }

    // ------------------------------------------------ R4-06/07 lifecycle state port
    //
    // Narrow getters/setters over the same live fields above. GameLifecycleService
    // receives this one object; nothing is copied or cached.

    @Override
    public void setSession(final GameSession session) {
        this.session = session;
    }

    @Override
    public void setActiveMap(final MapDefinition activeMap) {
        this.activeMap = activeMap;
    }

    @Override
    public void setActiveWorld(final World activeWorld) {
        this.activeWorld = activeWorld;
    }

    @Override
    public void setActiveSpawn(final Location activeSpawn) {
        this.activeSpawn = activeSpawn;
    }

    @Override
    public Map<UUID, PlayerHud> huds() {
        return huds;
    }

    @Override
    public Map<String, WindowRuntime> liveWindowRuntimes() {
        return windowRuntimes;
    }

    @Override
    public Map<UUID, Long> nextWindowBreak() {
        return nextWindowBreak;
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
    public Map<UUID, Double> pendingArmorBypass() {
        return pendingArmorBypass;
    }

    @Override
    public Map<UUID, Long> actionBarUntil() {
        return actionBarUntil;
    }

    @Override
    public List<BlockChange> blockChanges() {
        return blockChanges;
    }

    @Override
    public int countdownLeft() {
        return lifecycleState.getCountdownLeft();
    }

    @Override
    public void setCountdownLeft(final int countdownLeft) {
        lifecycleState.setCountdownLeft(countdownLeft);
    }

    @Override
    public int countdownSeconds() {
        return lifecycleState.getCountdownSeconds();
    }

    @Override
    public void setCountdownSeconds(final int countdownSeconds) {
        lifecycleState.setCountdownSeconds(countdownSeconds);
    }

    @Override
    public int roundGapSeconds() {
        return lifecycleState.getRoundGapSeconds();
    }

    @Override
    public void setRoundGapSeconds(final int roundGapSeconds) {
        lifecycleState.setRoundGapSeconds(roundGapSeconds);
    }

    @Override
    public int gameOverDelaySeconds() {
        return lifecycleState.getGameOverDelaySeconds();
    }

    @Override
    public void setGameOverDelaySeconds(final int gameOverDelaySeconds) {
        lifecycleState.setGameOverDelaySeconds(gameOverDelaySeconds);
    }

    @Override
    public boolean roundTransitionPending() {
        return lifecycleState.isRoundTransitionPending();
    }

    @Override
    public void setRoundTransitionPending(final boolean roundTransitionPending) {
        lifecycleState.setRoundTransitionPending(roundTransitionPending);
    }

    @Override
    public long roundStartedAtMillis() {
        return lifecycleState.getRoundStartedAtMillis();
    }

    @Override
    public void setRoundStartedAtMillis(final long roundStartedAtMillis) {
        lifecycleState.setRoundStartedAtMillis(roundStartedAtMillis);
    }

    @Override
    public long roundsClockStartedAtMillis() {
        return lifecycleState.getRoundsClockStartedAtMillis();
    }

    @Override
    public void setRoundsClockStartedAtMillis(final long roundsClockStartedAtMillis) {
        lifecycleState.setRoundsClockStartedAtMillis(roundsClockStartedAtMillis);
    }

    @Override
    public long windowBreakIntervalMillis() {
        return windowBreakIntervalMillis;
    }

    @Override
    public void setWindowBreakIntervalMillis(final long windowBreakIntervalMillis) {
        this.windowBreakIntervalMillis = windowBreakIntervalMillis;
    }

    @Override
    public double windowBreakRadius() {
        return windowBreakRadius;
    }

    @Override
    public void setWindowBreakRadius(final double windowBreakRadius) {
        this.windowBreakRadius = windowBreakRadius;
    }

    @Override
    public double powerUpDropChance() {
        return powerUpDropChance;
    }

    @Override
    public void setPowerUpDropChance(final double powerUpDropChance) {
        this.powerUpDropChance = powerUpDropChance;
    }

    @Override
    public int powerUpDropLifetimeSeconds() {
        return powerUpDropLifetimeSeconds;
    }

    @Override
    public void setPowerUpDropLifetimeSeconds(final int powerUpDropLifetimeSeconds) {
        this.powerUpDropLifetimeSeconds = powerUpDropLifetimeSeconds;
    }

    @Override
    public BukkitTask countdownTask() {
        return countdownTask;
    }

    @Override
    public void setCountdownTask(final BukkitTask countdownTask) {
        this.countdownTask = countdownTask;
    }

    @Override
    public BukkitTask hudTask() {
        return hudTask;
    }

    @Override
    public void setHudTask(final BukkitTask hudTask) {
        this.hudTask = hudTask;
    }

    @Override
    public BukkitTask reloadBarTask() {
        return reloadBarTask;
    }

    @Override
    public void setReloadBarTask(final BukkitTask reloadBarTask) {
        this.reloadBarTask = reloadBarTask;
    }

    @Override
    public BukkitTask roundTask() {
        return roundTask;
    }

    @Override
    public void setRoundTask(final BukkitTask roundTask) {
        this.roundTask = roundTask;
    }

    @Override
    public BukkitTask gameOverTask() {
        return gameOverTask;
    }

    @Override
    public void setGameOverTask(final BukkitTask gameOverTask) {
        this.gameOverTask = gameOverTask;
    }

    @Override
    public BukkitTask windowRepairTask() {
        return windowRepairTask;
    }

    @Override
    public void setWindowRepairTask(final BukkitTask windowRepairTask) {
        this.windowRepairTask = windowRepairTask;
    }

    @Override
    public BukkitTask slimeWalkTask() {
        return slimeWalkTask;
    }

    @Override
    public void setSlimeWalkTask(final BukkitTask slimeWalkTask) {
        this.slimeWalkTask = slimeWalkTask;
    }

}
