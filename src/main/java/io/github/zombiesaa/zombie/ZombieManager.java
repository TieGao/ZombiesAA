package io.github.zombiesaa.zombie;

import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.compat.SoundCompat;
import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.DifficultyRoundRules;
import io.github.zombiesaa.game.DifficultyRules;
import io.github.zombiesaa.game.GameDifficulty;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.GameIntroText;
import io.github.zombiesaa.game.HotbarLayout;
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
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.i18n.TextNames;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.MapInterfaceText;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.map.WindowRepairRules;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.weapon.ShotBehavior;
import io.github.zombiesaa.zombie.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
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
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LargeFireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.PigZombie;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.SlimeSplitEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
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
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.map.MapRuntime;
import io.github.zombiesaa.weapon.WeaponCombat;
import io.github.zombiesaa.zombie.ZombieManager;

/**
 * Monster layer: round spawning, zombie equipment/loadout, window pathfinding
 * and board breaking, death handling, downing and session cleanup.
 */

public abstract class ZombieManager extends MapRuntime {

    protected ZombieManager(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
        // 2026-12-20 gap G-05: PDC tag on every fireball our Ghast volleys spawn.
        this.ghastFireballKey = new NamespacedKey(plugin, "aa_ghast_fireball");
        // 2026-12-20 task-25: PDC marker on every hidden Chagluglu carrier zombie (value = squid UUID).
        this.chaglugluCarrierKey = new NamespacedKey(plugin, "aa_chagluglu_carrier");
        // 2026-12-20 task-35: PDC owner tags for our new mob projectiles and ground hazards.
        this.mobArrowKey = new NamespacedKey(plugin, "aa_eye_hunter_arrow");
        this.blazeFireballKey = new NamespacedKey(plugin, "aa_blaze_fireball");
        this.clownBallKey = new NamespacedKey(plugin, "aa_clown_ball");
        // 2026-12-21 task-39: ownership PDC beside the literal scoreboard tag "ufo_drop".
        this.ufoDropKey = new NamespacedKey(plugin, "aa_ufo_drop");
        this.eyeHunterSpeedLockKey = new NamespacedKey(plugin, "aa_eye_hunter_speed_lock");
        // 2026-12-23: cancels vanilla's +0.05 angry modifier (minecraft:attacking)
        // on Pig Zombies so non-RIP / above-half RIP keep the CSV base speed.
        this.pigZombieSpeedCompensationKey = new NamespacedKey(plugin, "aa_pig_zombie_angry_speed_compensation");
    }
    // ----------------------------------------------------------------- rounds

    /**
     * Monotonic token of the round being spawned. Delayed wave tasks capture
     * the token they were scheduled for and no-op when it no longer matches
     * (round replaced, replayed after a debug jump, or session restarted).
     */
    protected int waveGeneration;

    /** Spawn-point rotation index inside the current round (reset for each round). */
    protected int roundSpawnIndex;

    /**
     * Wave context of the wave currently being released (main thread only;
     * {@code -1} outside {@link #spawnWave}). {@link #spawnWave} sets these
     * around its synchronous spawn loop and {@link #spawnZombieAt} reads them
     * for the Rainbow Giant sword choice: R85's last Giant (wave index 5 /
     * 30 s), R95's last two (wave indices 4–5 / 26 s, 30 s) and every R90 /
     * R100 Rainbow Giant hold a diamond sword instead of the golden sword
     * (see {@link ZombieRoundStats#mainHandForRound(ZombieKind, int, int, int)}).
     */
    protected int spawningWaveIndex = -1;
    protected int spawningWaveAtSeconds = -1;

    /**
     * Growing small blobs (blob / magma_blob) -> epoch ms of their next growth
     * stage (size 1→2→4→9, see {@link CubeSplitRules}). Removed when the zombie
     * dies or is cleared.
     */
    protected final Map<UUID, Long> cubeNextGrowAt = new HashMap<>();

    /**
     * Growing small blobs -> number of consecutive growth attempts that were
     * blocked by a lack of space (see {@link CubeSpawnSafety#MAX_GROW_RETRIES}).
     * Keeps a blob wedged in a corner from trying to grow forever.
     */
    protected final Map<UUID, Integer> cubeGrowAttempts = new HashMap<>();

    /**
     * Split children of a Mega Blob / Mega Magma that are still on the 7-stage
     * chain (sizes 15/11/7/3/1/0). They are ordinary BLOB/MAGMA_BLOB kinds but
     * must keep splitting instead of taking the small-blob growth path.
     */
    protected final Set<UUID> megaChainCubes = new HashSet<>();

    /**
     * Fixed small Magma Cubes summoned by Molten Zombie deaths (task-37):
     * ordinary MAGMA_BLOB kind at fixed Size 2, 60 HP / defense 6 / fast
     * (0.42), never growing and never splitting. Flagged so growCube skips
     * them and tickSlimeWalking/melee uses the fixed Magma Cube stats.
     */
    protected final Set<UUID> fixedMagmaCubes = new HashSet<>();

    /**
     * 2026-12-20 15:2x user feedback: "巨型史莱姆没有刷在场地中心 刷错了 应当刷在这里
     * /setblock 0 72 12". The two gigantic cube kings (Mega Blob / Mega Magma) now
     * spawn at this fixed arena-centre block (0,72,12): feet = block centre
     * (0.5, 72.0, 12.5). No random street point, no ±1 jitter.
     */
    private static final double MEGA_CUBE_SPAWN_X = 0.5;
    private static final double MEGA_CUBE_SPAWN_Y = 72.0;
    private static final double MEGA_CUBE_SPAWN_Z = 12.5;

    // -------------------------------------- R61+ special mobs (G-02, 2026-12-20)
    /**
     * Periodic special-mob effect state: tracked {@link ZombieKind#FIRE_LORD}
     * aura / {@link ZombieKind#GUARDIAN_ZOMBIE} laser UUID -> epoch ms of its
     * next pulse. All cadence/radius/damage numbers are [remake] in
     * {@link SpecialMobRules}. Pruned when the zombie dies/is removed and
     * cleared in {@link #clearZombies()}.
     */
    protected final Map<UUID, Long> specialMobNextAt = new HashMap<>();

    // -------------------------------------- task-35 ranged / caster mob state
    /** Eye Hunter UUID -> consecutive ticks it has continuously seen its target (max 20). */
    private final Map<UUID, Integer> eyeHunterSeeTicks = new HashMap<>();
    /** Eye Hunter UUID -> epoch ms when its next arrow is allowed. */
    private final Map<UUID, Long> eyeHunterNextShotAt = new HashMap<>();
    /** Clown thrown TNT item UUID -> hologram TextDisplay UUID that follows the item. */
    private final Map<UUID, UUID> clownBallHolograms = new HashMap<>();
    /** Live Clown thrown TNT item UUID -> epoch ms when the custom blast is due. */
    private final Map<UUID, Long> clownBallExplodeAt = new HashMap<>();
    /** Clown UUID -> epoch ms of the current throw wind-up end (0 = not winding up). */
    private final Map<UUID, Long> clownWindupEnds = new HashMap<>();
    /** Clown UUID -> epoch ms of its next allowed throw (real 3.5 s CD). */
    private final Map<UUID, Long> clownNextThrowAt = new HashMap<>();
    /** Short-lived Blaze ground-fire patches (real Fire block + player-only burn pulses). */
    private final List<BlazeGroundFire> blazeGroundFires = new ArrayList<>();
    /** Blaze UUID -> 3-shot volley state (0.3 s apart, 5.0 s volley CD). */
    private final Map<UUID, BlazeVolleyState> blazeVolleys = new HashMap<>();
    /** Player UUID -> epoch ms until which an otherwise unattributed fire-tick down is credited to Blaze. */
    private final Map<UUID, Long> blazeBurnAttributedUntil = new HashMap<>();
    /** Per-zombie spawn wave context (Iron Golem HP/speed/Strength rows are wave-sensitive; see StrengthRules). */
    private final Map<UUID, WaveContext> spawnWaveContext = new HashMap<>();

    /** One Blaze ground-fire hazard created by a fireball impact. */
    private static final class BlazeGroundFire {
        private final Location center;
        private final UUID ownerId;
        private final long expiresAt;
        /** Fire block placed by this hazard (restored when it expires). */
        private final BlockPos fireBlock;
        private long nextPulseAt;

        private BlazeGroundFire(final Location center, final UUID ownerId, final long expiresAt,
                                final BlockPos fireBlock, final long nextPulseAt) {
            this.center = center.clone();
            this.ownerId = ownerId;
            this.expiresAt = expiresAt;
            this.fireBlock = fireBlock;
            this.nextPulseAt = nextPulseAt;
        }
    }

    /** Three-shot Blaze volley state (one in-flight volley per Blaze). */
    private static final class BlazeVolleyState {
        private int shotsLeft;
        private long nextShotAt;
        private long nextVolleyAt;
        private UUID targetId;
    }

    /** Wave context captured at spawn for wave-sensitive Iron Golem rows (HP / speed / melee Strength). */
    private record WaveContext(int waveIndex, int waveAtSeconds) {
    }

    /** PDC owner key (String UUID) on Eye Hunter arrows. */
    private final NamespacedKey mobArrowKey;
    /** Transient MOVEMENT_SPEED -100% ADD_MULTIPLIED_TOTAL key for Eye Hunter hold-still. */
    private final NamespacedKey eyeHunterSpeedLockKey;
    /** PDC owner key (String UUID) on Blaze fireballs. */
    private final NamespacedKey blazeFireballKey;
    /** PDC owner key (String UUID) on Clown juggling balls. */
    private final NamespacedKey clownBallKey;

    /**
     * Short-lived killer-name overrides for dead-entity burst damage: when a
     * tracked Da Bomb dies in {@link #handleEntityDeath}, it is already gone
     * from {@code zombies} while its synchronous death blast still damages
     * players. {@link #killerDisplayName(Entity)} checks this map first so a
     * knock-down from that blast is attributed to "Da Bomb".
     */
    protected final Map<UUID, String> deathKillerNames = new HashMap<>();

    /** DYE_AURORA animation frame index (advances every 2 ticks, see tickRainbowArmor). */
    protected int rainbowArmorFrame;

    // -------------------------------------------------- Hit-scan ranged volleys
    // 2026-12-19 18:12-18:15 user feedback: the Rainbow Zombie should fire a
    // short multi-bolt volley every few seconds ("隔一段时间射击多发子弹、
    // 间隔很大"), not a continuous stream. Cadence/params live in the pure
    // RangedVolleyRules class: 5.0 s between volleys, 3 rainbow bolts per
    // volley, one bolt every 4 ticks, 3.0 damage, 2° spread. 2026-12-19: the
    // visible arrow entity was replaced by a player-rifle-style hit-scan bolt.
    //
    // 2026-12-20 16:0x user feedback: "space blaster 攻击方式与彩虹僵尸类似
    // 都是发射子弹 但是单次伤害高". Space Blaster + Mini Space Blaster use the
    // same hit-scan volley engine below (one scheduled shot per volley, token
    // guarded, cleaned up on death / round end / session cleanup); their
    // numbers live in the pure SpaceBlasterRules class: 4.5 s per volley, 1
    // bolt, 0 ticks between bolts, 8.0 / 10.0 damage, 0° spread, 16 block
    // range. Keeping the Space Blaster deadline in the shared
    // `rainbowVolleyNextAt` map means every existing cleanup point
    // (clearRainbowVolleyState / cancelRainbowVolleys) covers both families.

    /**
     * Rainbow Zombie / Space Blaster / Mini Space Blaster UUID -> epoch ms of
     * its next allowed volley. Shared by both ranged families on purpose so
     * the existing per-zombie cleanup points clear it for every shooter.
     */
    protected final Map<UUID, Long> rainbowVolleyNextAt = new HashMap<>();

    /** Ranged shooters (Rainbow / Space Blaster family) whose current volley is still being delivered (one in flight max). */
    protected final Set<UUID> rainbowVolleyInFlight = new HashSet<>();

    /** Per-zombie volley token; a delayed shot only fires while its token is still current. */
    protected final Map<UUID, Integer> rainbowVolleyTokens = new HashMap<>();

    /** Delayed shots of in-flight volleys (Rainbow + Space Blaster family), cancelled on death / round end / cleanup. */
    protected final Set<BukkitTask> rainbowVolleyTasks = new HashSet<>();

    // -------------------------------------------------- Slime / cube walking
    /** Slime-kind zombie UUID -> epoch ms of its next manual melee hit. */
    private final Map<UUID, Long> slimeNextAttackAt = new HashMap<>();

    // ------------------------------- 2026-12-21 22:2x split lineage budget
    // User: "岩浆怪 史莱姆分裂仍未修复 ... 还在有丝分裂". The 7-stage chain
    // (2 children per split, see CubeSplitRules.CHILDREN_PER_SPLIT) is finite
    // in theory, but a boss round could still fill the arena with hundreds of
    // descendants (live 80-cap only bounded the population at any instant, not
    // the total). Each Mega king now gets a hard lineage budget: every cube
    // ever born from it is counted and once
    // CubeSplitRules.MAX_CHAIN_DESCENDANTS is reached, later deaths simply do
    // not split (normal death, no remaining-zombie change -> the round clears).
    /** Chain cube UUID -> UUID of the Mega king whose lineage it belongs to. */
    private final Map<UUID, UUID> chainLineageRoot = new HashMap<>();
    /** Mega king UUID -> descendants spawned so far (the king itself is not counted). */
    private final Map<UUID, Integer> chainLineageSpawned = new HashMap<>();

    // ---------------------------------------- Giant / Iron Golem street chasers
    // 2026-12-20 15:5x user feedback "检查巨人 铁傀儡是否做好了索敌": the four
    // Giant kinds (gold / iron / diamond / rainbow) and the Iron Golem are
    // street-only heavy melee chasers. maintainZombies() skips the whole window
    // block for them; the 1-tick tickHeavyChasers() task pins their target to
    // the nearest living participant and drives the Giants' walk + melee.
    /** Giant-family zombie UUID -> epoch ms of its next manual melee hit (see tickHeavyChasers). */
    private final Map<UUID, Long> giantNextAttackAt = new HashMap<>();
    /**
     * Pig Zombie UUID -> CSV base MOVEMENT_SPEED chosen at spawn (before the
     * RIP-only half-health +0.05 base bump). The vanilla angry modifier
     * ({@code minecraft:attacking}, +0.05 ADD_VALUE) is applied by the server
     * itself while the pig is angry.
     */
    private final Map<UUID, Double> pigZombieBaseSpeed = new HashMap<>();
    /** Attribute modifier key for the -0.05 cancellation of vanilla's angry +0.05. */
    private final NamespacedKey pigZombieSpeedCompensationKey;

    // ------------------------------------------ Chagluglu zombie carrier (task-25)
    /**
     * 2026-12-20 15:0x feedback ("Changluglu似乎应该套个僵尸移动 总之现在它们
     * 躺平在窗户里 不会移动"): Chagluglu is a Squid, and a squid's pathfinder
     * only navigates in water, so on land {@code getPathfinder().moveTo()} did
     * nothing and the tracked squid stayed at its window spawn point. Every
     * CHAGLUGLU squid is therefore paired with a hidden, invulnerable, silent
     * zombie "carrier" spawned at the same spot; the squid is the carrier's
     * passenger (riding on the zombie's head, ~2 m above the ground) and the
     * carrier does the walking, window approach and melee like any other
     * zombie (see {@link #attachChaglugluCarrier}). This map holds
     * squid UUID -> carrier UUID. Carriers are NOT in {@code zombies}: they are
     * not counted in remainingZombies, never drop loot / pay kill gold and
     * cannot be damaged. The pair is always cleaned up together (see
     * {@link #removeChaglugluCarrier} / {@link #removeAllChaglugluCarriers}).
     */
    private final Map<UUID, UUID> chaglugluCarriers = new HashMap<>();

    /** PDC marker on every hidden Chagluglu carrier zombie, holding its squid's UUID (safety net for orphaned carriers). */
    private final NamespacedKey chaglugluCarrierKey;

    // ----------------------------------- Ghast triple fireball (2026-12-20 G-05)
    /**
     * Per-Ghast volley scheduler state for {@link #tickGhastVolleys()}.
     * {@code shotsLeft == 0} means no volley in progress; the next volley may
     * start once {@code nextVolleyAt} has passed. Volley cadence (4.5 s, 3
     * shots, 4 ticks apart, 48 block range) and the fireball damage numbers
     * are all [remake] in {@link FireballRules}.
     */
    private static final class GhastVolleyState {
        private int shotsLeft;
        private long nextShotAt;
        private long nextVolleyAt;
    }

    /** Tracked Ghast UUID -> its triple-fireball volley state. Pruned on death/clear. */
    private final Map<UUID, GhastVolleyState> ghastVolleys = new HashMap<>();

    /** 1-tick task driving {@link #tickGhastVolleys()}; started with the session HUD tasks and cancelled on cleanup. */
    protected BukkitTask ghastVolleyTask;

    /** 1-tick task driving {@link #tickHeavyChasers()} (4 Giant kinds + Iron Golem targeting / Giant walk + melee). */
    protected BukkitTask heavyChaserTask;

    /** PDC marker set on every fireball spawned by our Ghast volleys (identifies them even after the Ghast dies). */
    private final NamespacedKey ghastFireballKey;

    /**
     * 2026-12-20 15:1x clarification ("恶魂应当能够看向玩家 是我表述不够清楚"):
     * Ghasts are NOT frozen facing their spawn direction any more. Every tick
     * {@link #lookGhastAtPlayer(org.bukkit.entity.Ghast)} turns a tracked
     * Ghast's body yaw toward the nearest living player by at most this many
     * degrees, like the vanilla Ghast look goal. The Dinnerbone upside-down
     * look (custom name), the stationary body (no gravity / no AI / no
     * navigation / no window breaking) and the triple fireball volley are
     * unchanged; the [remake] 10 deg/tick step is not from the original.
     */
    private static final float GHAST_LOOK_MAX_YAW_STEP_DEGREES = 10.0f;

    // ------------------------------------ R101-R105 endgame (2026-12-20 G-01)
    /** Tracked World Ender UUID while the R101 boss is alive / its wipe is pending, else null. */
    private UUID worldEnderId;
    /** Epoch ms at which the R101 World Ender wipe fires while it is alive, else 0. */
    private long worldEnderDeadlineAt;
    /** One-shot 5.0 s R101 wipe task; cancelled on boss death / round change / clear / cleanup. */
    protected BukkitTask worldEnderWipeTask;

    /** Reach (blocks) at which the manual slime melee lands. */
    private static final double SLIME_ATTACK_RANGE = 2.2;
    private static final long SLIME_ATTACK_COOLDOWN_MILLIS = 1_000L;

    // --------------------------- Giant / Iron Golem street chasers (2026-12-20 15:5x)
    /** Centre distance (blocks) within which a Giant / Iron Golem acquires the nearest living participant. */
    private static final double HEAVY_CHASE_RANGE = 64.0;
    /** Horizontal centre distance (blocks) at which a Giant's manual melee lands (Giant hitbox width 3.6). */
    private static final double GIANT_ATTACK_RANGE = 4.5;
    /** [remake] ms between two manual Giant melee hits (same 1.0 s cadence as the vanilla 20-tick mob attack). */
    private static final long GIANT_ATTACK_COOLDOWN_MILLIS = 1_000L;
    /** Horizontal centre distance at which a Giant stops issuing paths and starts using manual melee. */
    private static final double GIANT_STOP_DISTANCE = 3.0;
    /** Height above the Giant's feet used as the melee line-of-sight origin (torso; the vanilla eye is ~8.7 blocks up). */
    private static final double GIANT_LOS_ORIGIN_HEIGHT = 2.5;

    // ---------------------- task-22 Iron Golem authoritative melee (user 2026-12-21)
    /** Iron Golem Follow Range (user): 16.0 blocks. */
    private static final double IRON_GOLEM_FOLLOW_RANGE = 16.0;
    /** Iron Golem melee trigger distance (user 2026-12-22): 2.0 blocks (horizontal centre). */
    private static final double IRON_GOLEM_ATTACK_RANGE = 2.0;
    /** Iron Golem attack cooldown (user): 1.5 s. */
    private static final long IRON_GOLEM_ATTACK_COOLDOWN_MILLIS = 1_500L;
    /**
     * 2026-12-21 21:xx user ("铁傀儡击飞索敌应当有y轴限制"): vertical acquisition
     * band for the Iron Golem. Recognition (Follow Range 16.0) still bounds the
     * 3-D distance, but a player more than this many blocks above / below the
     * golem is never locked as its target (no cross-floor / through-ceiling
     * aggro). [remake]: the user gave no authoritative vertical figure; 4.0
     * blocks (~2 player heights) is a conservative band that still allows
     * normal jumping / 1-block terraces. Giants keep their existing rule.
     */
    private static final double IRON_GOLEM_TARGET_MAX_Y_DELTA = 4.0;

    // ---------------------- task-21 Charged Creeper proximity fuse
    /** Vanilla-like creeper trigger distance: a player this close lights the fuse. */
    private static final double CHARGED_CREEPER_TRIGGER_DISTANCE = 3.0;
    /**
     * 2026-12-21 20:4x user: "苦力怕不会是瞬爆 而是要执行动画且动画不可像原版被打断".
     * The fuse now runs the vanilla swelling animation for the vanilla creeper
     * fuse length (max swell 30 ticks = 1.5 s). Once lit it cannot be reset by
     * the player walking away, by weapon damage or by any other interruption —
     * the blast itself is still our player-only {@code detonateChargedCreeper}.
     */
    private static final int CHARGED_CREEPER_FUSE_TICKS = 30;
    /** Horizontal velocity added per hit on an already-lit Charged Creeper (speed 0, knockback allowed). */
    private static final double CHARGED_CREEPER_REPEL_STRENGTH = 0.35;
    /**
     * A Blaze keeps its break-board-and-exit state while it is anywhere on the
     * exterior side of a known window. The search radius is intentionally
     * generous so a knockback/random drift cannot make it "lose" the window and
     * fall into the ordinary player-chase branch before it has walked inside.
     */
    private static final double BLAZE_WINDOW_EXIT_SEARCH_RADIUS = 64.0;

    /** Monotonic token source for {@link #rainbowVolleyTokens} (also guards round changes). */
    protected int rainbowVolleySequence;

    /**
     * Pending warning-sound tasks for the current round. Task-28: two distinct
     * sets share this list for cancellation only — UFO uses
     * {@link ElderGuardianWarningSequence} (15× Elder Guardian curse, pitch 1.4,
     * volume 1.0, 0..170 ticks; R10 only, per user 2026-12-21 19:28) and Giant uses {@link GiantWarningSequence}
     * (6× converted pitch 2.0 + cure pitch 0.5, lead 180 ticks). Cancelled
     * whenever the round ends / the session is cleaned up.
     */
    protected final List<org.bukkit.scheduler.BukkitTask> giantWarningTasks = new ArrayList<>();

    // ---------------------------------------------------------- M5 UFO airdrop
    // Task-39 (2026-12-21): from round 10 onward the central UFO opens every
    // round; wave0 ordinary monsters airdrop using the existing wave counts,
    // Sentinel is always UFO-only, ordinary drops are tagged ufo_drop + fall-
    // immune, Sentinel uses Slow Falling, and all state is cleared on landing.
    /** First round that uses the central UFO: R10 (task-39; single source {@link UfoDropRules#FROM_ROUND}). */
    protected static final int UFO_FROM_ROUND = UfoDropRules.FROM_ROUND;
    /** Spawn height just below the central UFO (world blocks at y=105..114 over ~(0,12)). */
    private static final double UFO_DROP_Y = 101.0;
    /** Landing-column search box in the arena below the central UFO (block coords). */
    private static final int UFO_LAND_X_MIN = -4;
    private static final int UFO_LAND_X_MAX = 4;
    private static final int UFO_LAND_Z_MIN = 7;
    private static final int UFO_LAND_Z_MAX = 13;
    private static final int UFO_LAND_FLOOR_Y = 71;
    /** Slow Falling lasts far longer than the descent; cleared on landing in maintainZombies. */
    private static final int UFO_SLOW_FALL_TICKS = 1200;
    /** Literal temporary scoreboard tag on every UFO-dropped zombie (task-39 confirmed). */
    public static final String UFO_DROP_TAG = "ufo_drop";
    /** UFO-dropped ordinary zombie UUID -> original FALL_DAMAGE_MULTIPLIER base value to restore. */
    private final Map<UUID, Double> ufoFallMultiplierOriginal = new HashMap<>();
    /** Session block positions changed by the R10+ transient UFO visuals (restored selectively). */
    private final Set<BlockPos> ufoVisualBlocks = new HashSet<>();
    /** Actual lime pane positions currently present (used as the only green-dust particle positions). */
    private final List<UfoVisualRules.Pane> ufoActivePanes = new ArrayList<>();
    /**
     * Task-53 opening animation: session block positions currently occupied by
     * the animation's own lime glass panes (the selective-restore set only).
     */
    private final Set<BlockPos> ufoOpeningBlocks = new HashSet<>();
    /** Task-53 opening animation: per-tick driver task; null when not playing. */
    private BukkitTask ufoOpeningTask;
    /** Task-53 opening animation: ticks elapsed since round start (0..35 while playing). */
    private int ufoOpeningElapsedTicks;
    /** Task-53 opening animation: currently displayed pose 0..2, or -1 when none. */
    private int ufoOpeningFrame = -1;
    /** Task-53 opening animation: round whose opening is playing (-1 = none). */
    private int ufoOpeningRound = -1;
    /** Task-53 opening animation: incremented on every start/clear (stale-task guard). */
    private int ufoOpeningSequence;
    /** PDC ownership marker for a UFO-dropped zombie (companion to the literal scoreboard tag). */
    private final NamespacedKey ufoDropKey;

    /**
     * M5 wave scheduler. The round total counts every wave, and
     * {@link GameSession#beginRound(int, int)} sets "remaining zombies" to
     * that full total up front. Each wave of {@code round.waves()} is then
     * released at its own offset from the round start:
     * <ul>
     *   <li>{@code at == 0} waves spawn immediately (legacy M2 behaviour);</li>
     *   <li>every other wave is a delayed task ({@code at * 20} ticks).</li>
     * </ul>
     * Because the remaining counter already includes not-yet-released waves,
     * the round can never clear before its last wave has spawned; kills and
     * discard/failure paths only ever decrement it. {@link #onRoundCleared()}
     * additionally refuses to fire while waves are still pending.
     */
    protected void spawnRound(final int roundNumber) {
        if (session == null || session.getPhase() != GamePhase.RUNNING || activeMap == null) {
            return;
        }
        // 2026-12-20 endgame G-01: a new round always starts with no pending
        // R101 wipe (a stale one-shot from an aborted / jumped round is cancelled).
        resetWorldEnderState();
        final RoundDefinition round = activeMap.round(roundNumber, session.getDifficulty()).orElse(null);
        if (round == null) {
            if (session.markGameOver(true)) {
                handleGameOverAfterState(true);
            }
            return;
        }
        if (!session.beginRound(round.number(), round.totalZombies())) {
            return;
        }
        // Task-52: prepare this round's fixed-round power-up designated-monster
        // table before any wave/zombie spawns (so the first waves already bind
        // to the right spawn ordinals; the PowerUpService HUD-tick fallback is
        // then a no-op for this round). Nothing is dropped on the floor here.
        m4Runtime.onRoundStartedPowerUps(round.number(), round.totalZombies());
        // 2026-12-20 screenshot fidelity: every new round opens with the red
        // "ROUND <N>" / "第<N>回合" banner plus the Wither spawn roar for the
        // whole team. Round 1 now comes from here too (the old duplicate
        // "Alien + Eye Hunter are incoming" subtitle was removed).
        // EZ on AA displays the moved endgame source rounds 101-105 as 71-75.
        showRoundBanner(DifficultyRoundRules.displayRound(activeMap.id(),
                session.getDifficulty(), round.number()));
        // 2026-12-19 §26.3-A: the new round brings back everyone who was still
        // downed or DEAD (25 s revive window expired) from the previous round:
        // at activeSpawn, full health, ADVENTURE, armor restored, corpse removed.
        // Done before any zombie of this round spawns so the revived player
        // never appears next to a freshly spawned mob.
        final int revivedAtRoundStart = m4Runtime.reviveAtRoundStart(
                activeSpawn == null ? null : activeSpawn.clone());
        if (revivedAtRoundStart > 0) {
            broadcast(lang -> Component.text(EndgameRules.roundAutoRevivedBroadcast(
                    round.number(), revivedAtRoundStart, lang), NamedTextColor.GREEN));
        }
        cancelWaveTasks();
        cancelTask(roundTask);
        roundTask = null;
        waveGeneration++;
        wavesTotal = round.waveCount();
        wavesSpawned = 0;
        wavesReleased = new boolean[round.waveCount()];
        roundSpawnIndex = 0;
        final int generation = waveGeneration;
        final long now = System.currentTimeMillis();
        roundStartedAtMillis = now;
        if (roundsClockStartedAtMillis <= 0L) {
            // 2026-12-20 15:0x feedback: the every-10-rounds "clear time" is the
            // cumulative time of ALL rounds cleared so far, not just the current
            // round. Stamp the clock once when round 1 of this game actually
            // starts; later rounds (and debug jumpToRound) must not overwrite it.
            // resetWaveState() clears it on new game / cleanup / game over / abort.
            roundsClockStartedAtMillis = now;
        }
        final long roundStartMillis = roundStartedAtMillis;
        // Task-39: R10+ central UFO visuals are transient per round. Clear any
        // stale UFO visual state first (selective restore only).
        // Task-26 revision (2026-12-21 09:2x feedback): the opening animation
        // plays ONLY on R10 (single pass shallow -> middle -> deep = 12 ticks /
        // 0.6 s); R11+ never replays it and instead shows the static decoded
        // glass dome directly. R10's opening ends exactly on the dome pose and
        // those panes are adopted as the long-term dome (no restore flicker).
        // Warning sounds (UFO 0..170 R10 only, Giant own sequence), wave0 (200)
        // and all airdrop mechanics are untouched.
        clearUfoRoundState();
        // R2-04: the AA R10+ central-UFO system only runs when the active
        // map's rules allow it (AA = true; Standard30 = false, so a 30-round
        // map gets neither the dome visuals, the opening animation nor the
        // R10 Elder Guardian warning schedule).
        if (currentMapRules().ufoEnabled() && UfoDropRules.isDropRound(round.number())) {
            if (UfoOpeningAnimation.playsOpeningAnimation(round.number())) {
                startUfoOpeningAnimation(round.number());
            } else {
                setupUfoVisualsForRound();
            }
        }
        // ETA of the first wave for the HUD (all current rounds start at
        // at=10s, so without this the HUD would show "next in 1s" for 10s).
        nextWaveAtMillis = round.waves().get(0).atSeconds() > 0
                ? roundStartMillis + round.waves().get(0).atSeconds() * 1000L
                : 0L;
        for (int i = 0; i < round.waveCount(); i++) {
            final int waveIndex = i;
            final int atSeconds = round.waves().get(i).atSeconds();
            if (atSeconds <= 0) {
                spawnWave(round.number(), waveIndex, generation, roundStartMillis);
            } else {
                waveTasks.add(Bukkit.getScheduler().runTaskLater(plugin,
                        () -> spawnWave(round.number(), waveIndex, generation, roundStartMillis),
                        atSeconds * 20L));
            }
        }
        // Task-28 / user 2026-12-21 12:12: UFO and Giant warnings are TWO
        // different sound sets, scheduled independently (never de-duplicated
        // against each other). User 2026-12-21 19:28: the UFO opening animation
        // + warning play ONLY on R10. UFO = Elder Guardian 15-sound at round
        // tick 0 (R10 only; R11+ airdrops stay silent); Giant = old converted
        // x6 + cure sequence ending on the Giant wave (waves with waveAtTicks
        // >= 180 only).
        scheduleGiantWarnings(round);
        updateHud();
        if (session != null && session.getPhase() == GamePhase.RUNNING && session.isRoundClear()
                && !hasPendingWaves()) {
            onRoundCleared();
        }
    }

    /**
     * Task-28: independent UFO and Giant warning schedulers (user 2026-12-21
     * 12:12 "UFO和巨人的声音不是同一套").
     *
     * <ul>
     *   <li><b>UFO</b> (<b>R10 only</b>; user 2026-12-21 19:28): {@link ElderGuardianWarningSequence}
     *       — {@code entity.elder_guardian.curse}, pitch 1.4, volume 1.0, 15
     *       sounds at offsets 0..170, starting at round tick 0. With wave0 at
     *       200 ticks the sequence is done at 170 and 30 ticks stay silent.
     *       R11+ rounds keep the airdrop and static dome but schedule no UFO
     *       warning (the opening animation is R10-only as well).</li>
     *   <li><b>Giant</b>: the original {@link GiantWarningSequence} —
     *       {@code entity.zombie_villager.converted} ×6 at pitch 2.0
     *       (0/20/40/80/100/120) plus {@code zombie_villager.cure} at pitch 0.5
     *       (+180 = spawn moment). Only waves with {@code waveAtTicks >= 180}
     *       can carry the full 9 s lead; earlier waves are skipped. One warning
     *       per qualifying Giant wave.</li>
     * </ul>
     *
     * <p>The two sets are scheduled side by side without any cross-deduplication;
     * both use {@link #giantWarningTasks} so round end / cleanup cancels
     * everything, and every task is generation-guarded.</p>
     */
    protected void scheduleGiantWarnings(final RoundDefinition round) {
        cancelGiantWarnings();
        if (round == null || session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final int generation = waveGeneration;
        // ---- UFO warning (R10 only; R11+ airdrop rounds are silent) ----
        for (final int start : ElderGuardianWarningSequence.planUfoWarningStarts(round.number())) {
            for (final int offset : ElderGuardianWarningSequence.offsets()) {
                final int delay = start + offset;
                if (delay <= 0) {
                    // Tick 0 sound is played synchronously at round start so
                    // R10's first play is exactly t=0 (not next-tick delay).
                    playUfoWarningSound();
                    continue;
                }
                giantWarningTasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (generation != waveGeneration || session == null
                            || session.getPhase() != GamePhase.RUNNING) {
                        return;
                    }
                    playUfoWarningSound();
                }, delay));
            }
        }
        // ---- Giant warning (independent old converted/cure sequence) ----
        for (final io.github.zombiesaa.map.WaveDefinition wave : round.waves()) {
            boolean hasGiant = false;
            for (final ZombieKind kind : wave.zombies().keySet()) {
                if (isGiantKind(kind)) {
                    hasGiant = true;
                    break;
                }
            }
            if (!hasGiant) {
                continue;
            }
            final int waveAtTicks = wave.atSeconds() * 20;
            if (!GiantWarningSequence.fits(waveAtTicks)) {
                continue;
            }
            final int startDelay = GiantWarningSequence.startDelayTicks(waveAtTicks);
            for (final int offset : GiantWarningSequence.convertedOffsets()) {
                final int delay = startDelay + offset;
                if (delay <= 0) {
                    playGiantConvertedSound();
                    continue;
                }
                giantWarningTasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (generation != waveGeneration || session == null
                            || session.getPhase() != GamePhase.RUNNING) {
                        return;
                    }
                    playGiantConvertedSound();
                }, delay));
            }
            final int cureDelay = startDelay + GiantWarningSequence.CURE_OFFSET_TICKS;
            if (cureDelay <= 0) {
                playGiantCureSound();
            } else {
                giantWarningTasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (generation != waveGeneration || session == null
                            || session.getPhase() != GamePhase.RUNNING) {
                        return;
                    }
                    playGiantCureSound();
                }, cureDelay));
            }
        }
    }

    /** Plays one UFO warning sound (Elder Guardian curse, pitch 1.4) at every participant's own position. */
    private void playUfoWarningSound() {
        playWarningSound(Sound.ENTITY_ELDER_GUARDIAN_CURSE,
                ElderGuardianWarningSequence.VOLUME, ElderGuardianWarningSequence.PITCH);
    }

    /** Plays one Giant {@code converted} warning sound (pitch 2.0) at every participant. */
    private void playGiantConvertedSound() {
        playWarningSound(Sound.ENTITY_ZOMBIE_VILLAGER_CONVERTED,
                GiantWarningSequence.VOLUME, GiantWarningSequence.CONVERTED_PITCH);
    }

    /** Plays the Giant {@code cure} warning sound (pitch 0.5) at every participant. */
    private void playGiantCureSound() {
        playWarningSound(Sound.ENTITY_ZOMBIE_VILLAGER_CURE,
                GiantWarningSequence.VOLUME, GiantWarningSequence.CURE_PITCH);
    }

    /** Per-player warning playback at the player's own position (always audible). */
    private void playWarningSound(final Sound sound, final float volume, final float pitch) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        for (final GamePlayer gp : session.getPlayers()) {
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player != null && player.isOnline()) {
                player.playSound(player.getLocation(), sound, volume, pitch);
            }
        }
    }

    /** Cancels every pending UFO / Giant warning sound task of the current round. */
    protected void cancelGiantWarnings() {
        for (final org.bukkit.scheduler.BukkitTask task : giantWarningTasks) {
            cancelTask(task);
        }
        giantWarningTasks.clear();
    }

    /**
     * Releases one scheduled wave of the round. Runs on the main thread (the
     * delayed task or the immediate loop in {@link #spawnRound(int)}).
     */
    protected void spawnWave(final int roundNumber, final int waveIndex, final int generation,
                             final long roundStartMillis) {
        if (session == null || session.getPhase() != GamePhase.RUNNING || activeMap == null
                || generation != waveGeneration || session.getRound() != roundNumber) {
            return;
        }
        final RoundDefinition round = activeMap.round(roundNumber, session.getDifficulty()).orElse(null);
        if (round == null || waveIndex < 0 || waveIndex >= round.waveCount()
                || waveIndex >= wavesReleased.length || wavesReleased[waveIndex]) {
            return;
        }
        // Track each wave individually (instead of "index < wavesSpawned") so
        // a later wave firing first can never cause an earlier wave to be
        // silently dropped and its zombies to remain in `remainingZombies`
        // forever (which would soft-lock the round).
        wavesReleased[waveIndex] = true;
        wavesSpawned++;
        final io.github.zombiesaa.map.WaveDefinition wave = round.waves().get(waveIndex);
        // Task-39 (lead-confirmed): from R10 on, wave0 of every round is
        // airdropped as a whole wave using the existing wave kinds/counts
        // unchanged (no extra squad, no multiplier). Later waves spawn
        // normally, except Sentinel, which is ALWAYS UFO-delivered in any
        // round/wave and never window-spawned (tofix3).
        // 2026-12-20 task-29: expose this wave's index / scheduled offset to
        // spawnZombieAt (Rainbow Giant sword choice: R85 last, R95 last two,
        // all R90/R100). 2026-12-21 Iron Golem authoritative table: the same
        // fields now also drive HP (4-arg maxHealth), movement speed and the
        // manual melee damage. Both spawnZombie and spawnUfoDropZombie (R10+
        // whole-wave W1 airdrops, incl. the R41/R46 W1 golems) run inside this
        // try block, so both paths see the wave context. Spawning is
        // synchronous on the main thread; the previous values are restored in
        // finally so nested / unrelated spawns are unaffected (outside
        // spawnWave the fields stay -1 = Wave 1).
        final int previousWaveIndex = spawningWaveIndex;
        final int previousWaveAtSeconds = spawningWaveAtSeconds;
        final boolean ufoEnabled = currentMapRules().ufoEnabled();
        spawningWaveIndex = waveIndex;
        spawningWaveAtSeconds = wave.atSeconds();
        try {
            for (final ZombieKind kind : ZombieKind.values()) {
                final int count = wave.zombies().getOrDefault(kind, 0);
                for (int i = 0; i < count; i++) {
                    if (ufoEnabled && UfoDropRules.shouldAirdrop(roundNumber, waveIndex, kind)) {
                        spawnUfoDropZombie(kind);
                    } else {
                        spawnZombie(kind, roundSpawnIndex++);
                    }
                }
            }
        } finally {
            spawningWaveIndex = previousWaveIndex;
            spawningWaveAtSeconds = previousWaveAtSeconds;
        }
        // ETA of the next pending wave, measured from the moment this wave
        // actually fired (tracks tick lag better than start + at).
        int nextPending = -1;
        for (int j = 0; j < wavesReleased.length; j++) {
            if (!wavesReleased[j]) {
                nextPending = j;
                break;
            }
        }
        nextWaveAtMillis = nextPending < 0 ? 0L
                : System.currentTimeMillis()
                + Math.max(0L, (round.waves().get(nextPending).atSeconds() - wave.atSeconds()) * 1000L);
        updateHud();
        if (!hasPendingWaves() && session != null && session.getPhase() == GamePhase.RUNNING
                && session.isRoundClear()) {
            onRoundCleared();
        }
    }

    protected void spawnZombie(final ZombieKind kind, final int index) {
        if (session == null || activeWorld == null) {
            return;
        }
        // 2026-12-20 endgame G-01: the R101 World Ender spawns at the fixed
        // midfield plaza point (EndgameRules), never at the window points.
        // R2-04: only when the active map's rules enable the AA Endgame
        // (AA = true; Standard30 = false, so a 30-round map never spawns a
        // World Ender or starts its wipe deadline).
        if (kind == ZombieKind.WORLD_ENDER && currentMapRules().endgameEnabled()) {
            final LivingEntity boss = spawnWaveZombieAt(kind, worldEnderSpawnLocation());
            if (boss == null) {
                plugin.getLogger().warning("[endgame] Failed to spawn World Ender at the midfield point");
                session.discardRemainingZombie();
                return;
            }
            onWorldEnderSpawned(boss);
            return;
        }
        final List<SpawnPointDefinition> allPoints = activeMap.spawnPoints();
        if (allPoints.isEmpty()) {
            session.discardRemainingZombie();
            return;
        }
        // Only spawn in currently-active areas. Until the door/opening mechanism
        // exists this is Park Entrance only; opening a door in this session makes
        // its area active, which also prepares the future free-roam door system.
        final List<SpawnPointDefinition> points = new ArrayList<>();
        for (final SpawnPointDefinition sp : allPoints) {
            if (isSpawnAreaActive(spawnAreaOf(sp))) {
                points.add(sp);
            }
        }
        if (points.isEmpty()) {
            points.addAll(allPoints);
        }
        final SpawnPointDefinition point = points.get(index % points.size());
        Location location = new Location(activeWorld, point.x(), point.y(), point.z());
        // Giant-type bosses do NOT spawn at the windows — they spawn at one of
        // the configured fixed "street" points (Park Entrance 0,71,-10 /
        // plaza terrace 8,72,12 / Park centre 0,72,12), chosen at random. The
        // configured point is used directly: no ±1 jitter, no y-lift, no
        // clearance/neighbourhood scan (2026-12-22 user).
        //
        // 2026-12-20 11:1x user feedback: "ghast和giant是固定点位刷 golem，slime
        // 这些的只会刷街道" — Iron Golems and every cube mob (Slime/Magma Blob,
        // Mega Blob/Mega Magma) are STREET spawns too; they never spawn inside a
        // window. That is also the real fix for the "slime on the roof" report:
        // a street spawn is open air and can never climb through a window roof.
        if (isGiantKind(kind) && !activeMap.giantSpawnPoints().isEmpty()) {
            // 2026-12-22 user: Giants use the fixed points directly. In
            // particular Park centre (0,72,12) is a light_gray_carpet block,
            // so the old feet/head-air + solid-below check (and the 5x5
            // neighbourhood clearance scan) rejected it every time.
            location = pickFixedGiantSpawnLocation();
        } else if (isStreetSpawnKind(kind) && !activeMap.giantSpawnPoints().isEmpty()) {
            // Non-Giant street spawns (Iron Golem / cubes) keep their old
            // column-only pick; the following cube-specific branch replaces
            // it with a size-validated column.
            final Location streetLocation = pickStreetSpawnLocation();
            if (streetLocation != null) {
                location = streetLocation;
            }
        }
        // Ghasts are street spawns as well: 8 fixed points on the R=8 ring around
        // (0, 84, 12) with x/z jitter ±1 (user analysis 2026-12-19 18:0x).
        if (kind == ZombieKind.GHAST && !activeMap.ghastSpawnPoints().isEmpty()) {
            final Location ghastLocation = pickGhastSpawnLocation();
            if (ghastLocation != null) {
                location = ghastLocation;
            }
        }
        // Cube mobs (blob / magma_blob / mega_blob / mega_magma) need a spawn
        // column that fits their size — a tiny blob that will later grow, or a
        // 12-block Mega king, must not be dropped into a wall (2026-12-19 18:21
        // "Slime Blob suffocated in a wall"). Small cubes only use the street
        // points; the two Mega kings are pinned to the arena centre (0,72,12)
        // instead (2026-12-20 15:2x user feedback "巨型史莱姆没有刷在场地中心
        // 刷错了 应当刷在这里 /setblock 0 72 12"), falling back to the old
        // random street logic (with a WARNING) only when the centre has no room.
        if (isLargeCube(kind)) {
            location = pickMegaCubeSpawnLocation(kind, location, points, index);
        } else if (isCubeKind(kind)) {
            location = pickCubeSpawnLocation(kind, location, points, index);
        }
        // The wave/round total already counts this zombie; a failed spawn discards it.
        final LivingEntity spawnedZombie = spawnWaveZombieAt(kind, location);
        if (spawnedZombie == null) {
            session.discardRemainingZombie();
        } else if (isLargeCube(kind)) {
            // 2026-12-20 16:0x user feedback: "生成大史莱姆和岩浆怪时 会有聊天信息
            // 提示 xxx已生成". Only the two Mega kings (isLargeCube) announce, and
            // only here after the entity really spawned: a failed spawn returns
            // null above (no message) and a wave is released once (wavesReleased),
            // so there is no per-retry / per-tick spam. Split children are BLOB /
            // MAGMA_BLOB, never MEGA kinds, and never reach this path anyway.
            announceMegaSpawn(kind);
        }
    }

    /**
     * Plain chat line for a Mega king spawn in the given client language
     * ({@link GameIntroText#languageFor} / {@code EN} / {@code ZH}), or
     * {@code null} for every other kind — split children and ordinary blobs
     * never announce. English: {@code The Mega Blob has spawned!} /
     * {@code The Mega Magma has spawned!}; Chinese: {@code 超级史莱姆已生成！} /
     * {@code 超级岩浆怪已生成！}.
     */
    public static String megaSpawnMessage(final ZombieKind kind, final String language) {
        if (kind == ZombieKind.MEGA_BLOB) {
            return GameIntroText.isChinese(language) ? "超级史莱姆已生成！" : "The Mega Blob has spawned!";
        }
        if (kind == ZombieKind.MEGA_MAGMA) {
            return GameIntroText.isChinese(language) ? "超级岩浆怪已生成！" : "The Mega Magma has spawned!";
        }
        return null;
    }

    /**
     * Chat colour for {@link #megaSpawnMessage}: GOLD for Mega Blob, RED for
     * Mega Magma (boss warning); {@code null} for every other kind.
     */
    public static NamedTextColor megaSpawnColor(final ZombieKind kind) {
        if (kind == ZombieKind.MEGA_BLOB) {
            return NamedTextColor.GOLD;
        }
        if (kind == ZombieKind.MEGA_MAGMA) {
            return NamedTextColor.RED;
        }
        return null;
    }

    /**
     * Sends the Mega king spawn line once to every online participant in their
     * own client language ({@link GameIntroText#languageFor(java.util.Locale)}).
     * No-op for non-Mega kinds or when nobody is online.
     */
    private void announceMegaSpawn(final ZombieKind kind) {
        final NamedTextColor color = megaSpawnColor(kind);
        if (color == null) {
            return;
        }
        for (final Player player : onlineParticipants()) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            final String message = megaSpawnMessage(kind, GameIntroText.languageFor(player.locale()));
            if (message != null) {
                player.sendMessage(Component.text(message, color));
            }
        }
    }

    /**
     * Spawns one wave zombie at an explicit {@code location} with its wave
     * starting stats: task-37 small blobs spawn at NBT Size 0 (Magma Blob base
     * 50 HP; Slime base 25 HP [remake]) and grow per stage to Slime Size 8 /
     * Magma Size 9 within ~25 s. Everything else spawns at its appearance size
     * / kind stats. Does NOT touch remainingZombies (caller does).
     */
    protected LivingEntity spawnWaveZombieAt(final ZombieKind kind, final Location location) {
        if (CubeSplitRules.grows(kind)) {
            final int start = CubeSplitRules.INITIAL_GROWTH_SIZE;
            return spawnZombieAt(kind, location, start, CubeSplitRules.growthHealth(kind, start),
                    CubeSplitRules.growthAttackDamage(kind, start), true);
        }
        return spawnZombieAt(kind, location, -1, -1.0, -1.0);
    }


    /**
     * M5 UFO airdrop: spawns one wave zombie high below the central UFO with a
     * Slow Falling effect, so it descends from the sky. The wave total already
     * counts it; a failed spawn discards one (same as spawnZombie). If no safe
     * landing column exists the zombie falls back to the normal window spawn
     * so the wave count stays intact.
     */
    /**
     * Giant-family kind (gold/iron/diamond + R61+ dedicated rainbow giant):
     * every Giant uses the same configured fixed spawn points and 9 s warning.
     */
    protected static boolean isGiantKind(final ZombieKind kind) {
        return kind == ZombieKind.GIANT || kind == ZombieKind.GIANT_IRON
                || kind == ZombieKind.GIANT_DIAMOND || kind == ZombieKind.RAINBOW_GIANT;
    }

    /**
     * Kinds that spawn on the open street points instead of the windows.
     * 2026-12-20 11:1x user feedback: "ghast和giant是固定点位刷 golem，slime
     * 这些的只会刷街道" — giants, ghasts, Iron Golems and every cube mob
     * (Slime/Magma Blob, Mega Blob/Mega Magma) never spawn inside a window.
     */
    protected static boolean isStreetSpawnKind(final ZombieKind kind) {
        return isGiantKind(kind) || kind == ZombieKind.IRON_GOLEM || isCubeKind(kind);
    }

    /**
     * Picks a random Ghast ring point: one of the configured
     * {@code ghast-spawn-points} (8 points on the R=8 ring around (0,84,12)) with
     * x/z jitter ±1, requiring a clear 4×4×4 space (ghast collision box) at
     * feet..feet+3. Returns null when no candidate is clear (caller falls back
     * to the window spawn).
     */
    private Location pickGhastSpawnLocation() {
        final List<SpawnPos> pts = activeMap.ghastSpawnPoints();
        if (pts == null || pts.isEmpty()) {
            return null;
        }
        final ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 24; attempt++) {
            final SpawnPos g = pts.get(rnd.nextInt(pts.size()));
            final int x = (int) Math.floor(g.x()) + rnd.nextInt(3) - 1;
            final int z = (int) Math.floor(g.z()) + rnd.nextInt(3) - 1;
            final int y = (int) Math.floor(g.y());
            boolean clear = true;
            for (int dx = -1; dx <= 1 && clear; dx++) {
                for (int dz = -1; dz <= 1 && clear; dz++) {
                    for (int dy = 0; dy <= 3; dy++) {
                        if (!activeWorld.getBlockAt(x + dx, y + dy, z + dz).getType().isAir()) {
                            clear = false;
                            break;
                        }
                    }
                }
            }
            if (clear) {
                // 2026-12-20 15:0x: yaw 0 / pitch 0. The old pitch 180 was an
                // attempt to flip the Ghast by spawn rotation and never worked;
                // the upside-down look is now the vanilla "Dinnerbone" name-tag
                // easter egg (see spawnZombieAt), which needs a level body.
                // 2026-12-20 15:1x: yaw 0 is only the initial facing; the Ghast
                // then turns toward the nearest living player every tick in
                // lookGhastAtPlayer(), pitch stays 0.
                return new Location(activeWorld, x + 0.5, y, z + 0.5, 0.0f, 0.0f);
            }
        }
        return null;
    }

    /**
     * Picks one of the configured fixed Giant spawn points directly.
     *
     * <p>2026-12-22 user: the Giant fixed points are the complete spawn rule.
     * There is no ±1 jitter, no y-lift, no feet/head-air + solid-floor check
     * and no 5x5 neighbourhood clearance scan. The configured integer x/z is
     * a block column, so the entity is centred at {@code x+0.5}/{@code z+0.5};
     * y is used as the feet height. Park centre (0,72,12) is carpet, which is
     * exactly why the old air-only check could never spawn a Giant there.</p>
     */
    private Location pickFixedGiantSpawnLocation() {
        final List<io.github.zombiesaa.map.SpawnPos> pts = activeMap.giantSpawnPoints();
        if (pts == null || pts.isEmpty()) {
            return null;
        }
        final io.github.zombiesaa.map.SpawnPos g =
                pts.get(ThreadLocalRandom.current().nextInt(pts.size()));
        return new Location(activeWorld,
                (int) Math.floor(g.x()) + 0.5,
                (int) Math.floor(g.y()),
                (int) Math.floor(g.z()) + 0.5);
    }

    /**
     * Picks a street spawn column for non-Giant street mobs (Iron Golem and
     * cubes). This keeps the previous x/z ±1 jitter, feet/head-air check,
     * solid-floor check and upward y retry (at most 3 blocks). Giants do not
     * use this method; they use {@link #pickFixedGiantSpawnLocation()}.
     * Returns null when no valid column exists.
     */
    private Location pickStreetSpawnLocation() {
        final List<io.github.zombiesaa.map.SpawnPos> pts = activeMap.giantSpawnPoints();
        if (pts == null || pts.isEmpty()) {
            return null;
        }
        final ThreadLocalRandom rnd = ThreadLocalRandom.current();
        // Exact configured points first, then jittered attempts around them.
        for (int attempt = 0; attempt < pts.size() * 8; attempt++) {
            final io.github.zombiesaa.map.SpawnPos g = pts.get(attempt % pts.size());
            final boolean exact = attempt < pts.size();
            final int jitterX = exact ? 0 : rnd.nextInt(3) - 1;
            final int jitterZ = exact ? 0 : rnd.nextInt(3) - 1;
            final int x = (int) Math.floor(g.x()) + jitterX;
            final int z = (int) Math.floor(g.z()) + jitterZ;
            int y = (int) Math.floor(g.y());
            for (int k = 0; k < 4; k++, y++) {
                final Block feet = activeWorld.getBlockAt(x, y, z);
                final Block head = activeWorld.getBlockAt(x, y + 1, z);
                final Block below = activeWorld.getBlockAt(x, y - 1, z);
                if (feet.getType().isAir() && head.getType().isAir()
                        && !below.getType().isAir() && below.getType().isSolid()) {
                    return new Location(activeWorld, x + 0.5, y, z + 0.5);
                }
            }
        }
        return null;
    }

    // ---------------------------------------------------------- cube safety

    /** The four cube-mob kinds (all use the Slime/MagmaCube block-footprint checks). */
    private static boolean isCubeKind(final ZombieKind kind) {
        return CubeGroundRules.isCubeKind(kind);
    }

    /** The two gigantic cube kings (12-block body; cannot fit at a window). */
    private static boolean isLargeCube(final ZombieKind kind) {
        return kind == ZombieKind.MEGA_BLOB || kind == ZombieKind.MEGA_MAGMA;
    }

    /** Size the cube is actually spawned at: small growing blobs start at 1, else the appearance size. */
    private static int cubeSpawnSize(final ZombieKind kind) {
        if (CubeSplitRules.grows(kind)) {
            return CubeSplitRules.INITIAL_GROWTH_SIZE;
        }
        final ZombieAppearance skin = ZombieAppearance.of(kind);
        return skin == null ? 0 : skin.slimeSize();
    }

    /**
     * 2026-12-20 15:2x user feedback: "巨型史莱姆没有刷在场地中心 刷错了 应当刷在这里
     * /setblock 0 72 12". The two gigantic cube kings (Mega Blob / Mega Magma, R25/
     * R56 etc.) spawn at the fixed arena-centre block (0,72,12) → feet
     * {@code (0.5, 72.0, 12.5)}. There is NO random street point and NO ±1 jitter.
     *
     * <p>The 13×13×13 footprint is still validated by
     * {@link #findCubeSpace(Location, int, boolean)} ({@code requireInterior=false}):
     * if the centre column is obstructed the search may nudge the spawn up to
     * {@link CubeSpawnSafety#MAX_RELOCATE_UP_BLOCKS} blocks upward (logged). If no
     * column at the centre fits at all, the original random street logic
     * ({@link #pickCubeSpawnLocation}) is used as a fallback and a WARNING is
     * logged.</p>
     */
    private Location pickMegaCubeSpawnLocation(final ZombieKind kind, final Location streetPreferred,
                                               final List<SpawnPointDefinition> points, final int index) {
        final Location center = new Location(activeWorld, MEGA_CUBE_SPAWN_X, MEGA_CUBE_SPAWN_Y,
                MEGA_CUBE_SPAWN_Z);
        final int size = cubeSpawnSize(kind);
        if (size <= 0) {
            return center;
        }
        final Location safe = findCubeSpace(center, size, false);
        if (safe != null) {
            if (safe.getBlockY() != (int) Math.floor(MEGA_CUBE_SPAWN_Y)) {
                plugin.getLogger().info("[cube] arena centre (0,72,12) is obstructed for " + kind.id()
                        + " (size " + size + "): " + describeCubeObstruction(center, size)
                        + "; nudged up to y=" + safe.getBlockY());
            } else {
                plugin.getLogger().fine("[cube] " + kind.id() + " spawns at the arena centre (0,72,12)");
            }
            return safe;
        }
        final int edge = CubeSpawnSafety.edgeBlocks(size);
        plugin.getLogger().warning("[cube] arena centre (0,72,12) has no room for " + kind.id()
                + " (size " + size + ", footprint " + edge + "x" + CubeSpawnSafety.heightBlocks(size)
                + "x" + edge + "); reason: " + describeCubeObstruction(center, size)
                + "; falling back to the random street spawn");
        final Location fallback = pickCubeSpawnLocation(kind, streetPreferred, points, index);
        plugin.getLogger().info("[cube] " + kind.id() + " fallback spawn column: ("
                + fallback.getBlockX() + "," + fallback.getBlockY() + "," + fallback.getBlockZ() + ")");
        return fallback;
    }

    /**
     * 2026-12-20 16:0x diagnostics (read-only): explains why
     * {@link #findCubeSpace(Location, int, boolean)} rejected the arena centre,
     * one entry per upward-relocation candidate (up=0..MAX_RELOCATE_UP_BLOCKS):
     * either the missing solid floor under the centre column or the first few
     * non-passable blocks inside the edge×height×edge footprint. Only called
     * when the centre is obstructed or rejected, so the scan costs nothing on a
     * normal spawn. Never modifies the world.
     */
    private String describeCubeObstruction(final Location origin, final int size) {
        if (origin == null || activeWorld == null) {
            return "no world";
        }
        final int edge = CubeSpawnSafety.edgeBlocks(size);
        final int half = CubeSpawnSafety.halfWidthBlocks(size);
        final int height = CubeSpawnSafety.heightBlocks(size);
        final int baseX = (int) Math.floor(origin.getX());
        final int baseY = (int) Math.floor(origin.getY());
        final int baseZ = (int) Math.floor(origin.getZ());
        final int lo = -half;
        final int hi = edge - 1 - half;
        final StringBuilder out = new StringBuilder();
        for (int up = 0; up <= CubeSpawnSafety.MAX_RELOCATE_UP_BLOCKS; up++) {
            final int feetY = baseY + up;
            if (out.length() > 0) {
                out.append("; ");
            }
            out.append("up=").append(up).append(' ');
            final Block below = activeWorld.getBlockAt(baseX, feetY - 1, baseZ);
            if (below.getType().isAir() || !below.getType().isSolid()) {
                out.append("no solid floor at (").append(baseX).append(',').append(feetY - 1).append(',')
                        .append(baseZ).append(")=").append(below.getType().name());
                continue;
            }
            int blocked = 0;
            final StringBuilder examples = new StringBuilder();
            for (int dy = 0; dy < height; dy++) {
                for (int dz = lo; dz <= hi; dz++) {
                    for (int dx = lo; dx <= hi; dx++) {
                        final Block block = activeWorld.getBlockAt(baseX + dx, feetY + dy, baseZ + dz);
                        if (!cubeFootprintPassable(block)) {
                            blocked++;
                            if (blocked <= 3) {
                                if (examples.length() > 0) {
                                    examples.append(", ");
                                }
                                examples.append('(').append(baseX + dx).append(',').append(feetY + dy)
                                        .append(',').append(baseZ + dz).append(")=")
                                        .append(block.getType().name());
                            }
                        }
                    }
                }
            }
            if (blocked == 0) {
                out.append("footprint passable");
            } else {
                out.append(blocked).append(" blocked cell(s): ").append(examples);
            }
        }
        return out.toString();
    }

    /**
     * Finds a street spawn column that fits a cube of {@code kind}'s spawn size.
     *
     * <p>2026-12-20 11:1x user feedback: "golem，slime 这些的只会刷街道" — cube
     * mobs are street spawns and never come out of a window. The preferred
     * location is already one of the three street points; the other street
     * points are tried next. Nothing is ever lifted upward (that is how slimes
     * ended up on the roof), and inside window points are never used.</p>
     */
    private Location pickCubeSpawnLocation(final ZombieKind kind, final Location preferred,
                                           final List<SpawnPointDefinition> points, final int index) {
        final int size = cubeSpawnSize(kind);
        if (size <= 0) {
            return preferred;
        }
        // Street spawn: open air, so no interior/ceiling requirement.
        Location safe = findCubeSpace(preferred, size, false);
        if (safe != null) {
            return safe;
        }
        // Try every other configured street point (a 12-block king needs one of
        // the open plaza points; small blobs usually fit the first one already).
        for (int attempt = 0; attempt < 8 && !activeMap.giantSpawnPoints().isEmpty(); attempt++) {
            final Location street = pickStreetSpawnLocation();
            if (street == null) {
                continue;
            }
            safe = findCubeSpace(street, size, false);
            if (safe != null) {
                return safe;
            }
        }
        // Nothing validated: stay at the preferred street point's own floor (never
        // lift) and let the growth/suffocation guards deal with a cramped column.
        plugin.getLogger().fine("[cube] no street column for " + kind.id()
                + " near " + preferred + "; spawning at the street point floor");
        return new Location(activeWorld, preferred.getX(), preferred.getY(), preferred.getZ(),
                preferred.getYaw(), preferred.getPitch());
    }

    /**
     * Returns a safe {@link Location} (feet position) for a cube of {@code size},
     * starting at {@code origin} and searching up to
     * {@link CubeSpawnSafety#MAX_RELOCATE_UP_BLOCKS} blocks upward for a column
     * whose {@code edge × height × edge} cube footprint is passable and whose
     * feet block has a solid floor. Returns null when no column fits.
     */
    private Location findCubeSpace(final Location origin, final int size) {
        return findCubeSpace(origin, size, false);
    }

    /**
     * Space search with the 2026-12-20 11:0x roof fix:
     *
     * <ul>
     *   <li>{@code requireInterior == true} (every window / park-entrance
     *       spawn): only the interior band ({@link CubeSpawnSafety#withinInteriorBand}:
     *       at most 2 blocks up from the spawn point's floor) is considered, and
     *       the column must have a solid ceiling within
     *       {@link CubeSpawnSafety#CEILING_SCAN_BLOCKS} blocks above the
     *       footprint's top. That prevents a blocked window from climbing
     *       through the roof.</li>
     *   <li>{@code requireInterior == false} (only the 12-block Mega kings on
     *       the open street points): no ceiling requirement, but the upward
     *       relocation is still capped at {@code MAX_RELOCATE_UP_BLOCKS}.</li>
     * </ul>
     */
    private Location findCubeSpace(final Location origin, final int size, final boolean requireInterior) {
        if (origin == null || activeWorld == null) {
            return null;
        }
        final int edge = CubeSpawnSafety.edgeBlocks(size);
        final int half = CubeSpawnSafety.halfWidthBlocks(size);
        final int height = CubeSpawnSafety.heightBlocks(size);
        final int baseX = (int) Math.floor(origin.getX());
        final int baseY = (int) Math.floor(origin.getY());
        final int baseZ = (int) Math.floor(origin.getZ());
        for (int up = 0; up <= CubeSpawnSafety.MAX_RELOCATE_UP_BLOCKS; up++) {
            final int feetY = baseY + up;
            if (requireInterior && !CubeSpawnSafety.withinInteriorBand(baseY, feetY)) {
                break;
            }
            if (cubeColumnClear(baseX, feetY, baseZ, edge, half, height)
                    && (!requireInterior || hasCeilingAbove(baseX, feetY + height, baseZ))) {
                return new Location(activeWorld, baseX + 0.5, feetY, baseZ + 0.5,
                        origin.getYaw(), origin.getPitch());
            }
        }
        return null;
    }

    /**
     * Whether there is a solid ceiling within
     * {@link CubeSpawnSafety#CEILING_SCAN_BLOCKS} blocks above {@code topY}:
     * an interior spawn must be under a roof, not under the open sky (the roof
     * itself and any outdoor column are open-sky from a spawn footprint).
     */
    private boolean hasCeilingAbove(final int centerX, final int topY, final int centerZ) {
        if (activeWorld == null) {
            return false;
        }
        final boolean[] solid = new boolean[CubeSpawnSafety.CEILING_SCAN_BLOCKS];
        for (int i = 0; i < solid.length; i++) {
            final Block block = activeWorld.getBlockAt(centerX, topY + i, centerZ);
            solid[i] = !block.getType().isAir() && block.getType().isSolid();
        }
        return CubeSpawnSafety.hasCeiling(solid);
    }

    /** True when the {@code edge × height × edge} footprint is free and the block below is solid. */
    private boolean cubeColumnClear(final int centerX, final int feetY, final int centerZ,
                                    final int edge, final int half, final int height) {
        if (activeWorld == null) {
            return false;
        }
        final Block below = activeWorld.getBlockAt(centerX, feetY - 1, centerZ);
        if (below.getType().isAir() || !below.getType().isSolid()) {
            return false;
        }
        final int lo = -half;
        final int hi = edge - 1 - half;
        final boolean[] passable = new boolean[CubeSpawnSafety.cellCount(edge, height)];
        for (int dy = 0; dy < height; dy++) {
            for (int dz = lo; dz <= hi; dz++) {
                for (int dx = lo; dx <= hi; dx++) {
                    final Block block = activeWorld.getBlockAt(centerX + dx, feetY + dy, centerZ + dz);
                    passable[CubeSpawnSafety.index(dx - lo, dz - lo, dy, edge)] = cubeFootprintPassable(block);
                }
            }
        }
        return CubeSpawnSafety.hasRoom(passable, edge, height);
    }

    /**
     * 2026-12-20 16:0x: a cube footprint cell counts as free when the block has
     * no collision at all ({@link Block#isPassable()}: air, grass, flowers, ...)
     * or is only a flat decoration lying on the floor — a non-suffocating block
     * whose collision boxes are all at most
     * {@link CubeSpawnSafety#FLAT_DECORATION_MAX_HEIGHT} blocks tall (carpets,
     * pressure plates, buttons, thin snow). The AA plaza's original map has
     * light_gray_carpet ring decorations inside the Mega kings' 13×13×13
     * centre footprint; the strict passable-only check rejected the whole
     * centre (a carpet has a 1/16-block collision box, so {@code isPassable()}
     * is false) and sent the kings back to the random street spawn. Real
     * obstacles — walls, slabs, stairs, fences and every suffocating block —
     * still block the footprint exactly as before.
     */
    private static boolean cubeFootprintPassable(final Block block) {
        if (block.isPassable()) {
            return true;
        }
        if (block.isSuffocating()) {
            return false;
        }
        final org.bukkit.util.VoxelShape shape = block.getCollisionShape();
        if (shape == null) {
            return true;
        }
        for (final org.bukkit.util.BoundingBox box : shape.getBoundingBoxes()) {
            if (!CubeSpawnSafety.isFlatDecoration(box.getHeight())) {
                return false;
            }
        }
        return true;
    }

    protected void spawnUfoDropZombie(final ZombieKind kind) {
        if (session == null || activeWorld == null) {
            return;
        }
        // R2-04 defensive gate: no UFO delivery path may run on a map whose
        // rules disable the central UFO (Standard30). AA never reaches this
        // branch because ufoEnabled() is true. Fall back to the ordinary
        // spawn path so the round's remaining count stays consistent.
        if (!currentMapRules().ufoEnabled()) {
            spawnZombie(kind, roundSpawnIndex++);
            return;
        }
        int[] spot = pickUfoLandingSpot();
        if (spot == null) {
            if (UfoDropRules.isAirdropKind(kind)) {
                // Sentinel must NEVER fall back to a window spawn (tofix3: only
                // UFO). With no validated landing column, keep it in the sky
                // directly on the existing UFO axis (0,?,12) and let Slow
                // Falling deliver it; the count compensation path stays intact.
                spot = new int[] {UfoVisualRules.CENTER_X, UfoVisualRules.CENTER_Z};
            } else {
                // Task-39 confirmed: ordinary wave0 fallback keeps the existing
                // spawnZombie fallback / remaining-count compensation semantics.
                spawnZombie(kind, roundSpawnIndex++);
                return;
            }
        }
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final Location location = new Location(activeWorld,
                spot[0] + 0.5 + (random.nextDouble() - 0.5) * 0.3,
                UFO_DROP_Y,
                spot[1] + 0.5 + (random.nextDouble() - 0.5) * 0.3);
        final LivingEntity living = spawnWaveZombieAt(kind, location);
        if (living == null) {
            session.discardRemainingZombie();
            return;
        }
        // Task-39: every dropped monster carries the literal temporary ufo_drop
        // scoreboard tag (plus a PDC ownership marker). Ordinary monsters get
        // fall damage immunity via FALL_DAMAGE_MULTIPLIER=0; Sentinel keeps the
        // existing Slow Falling delivery (never fall immunity multiplier).
        living.addScoreboardTag(UFO_DROP_TAG);
        living.getPersistentDataContainer().set(ufoDropKey, PersistentDataType.STRING,
                session == null ? "1" : String.valueOf(session.getRound()));
        if (UfoDropRules.isAirdropKind(kind)) {
            living.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING,
                    UFO_SLOW_FALL_TICKS, 0, false, false, true));
        } else {
            protectUfoDropFall(living);
        }
        plugin.getLogger().fine("[ufo] dropped " + kind.id() + " at "
                + String.format(Locale.ROOT, "%.2f,%.2f,%.2f",
                location.getX(), location.getY(), location.getZ()));
    }

    /**
     * A clear landing column under the central UFO, or null.
     *
     * <p>Task-21 fix for "史莱姆 R10+ 空投卡在玻璃柱/不会动": the previous check
     * only looked at y=72..73, so a column whose drop path or landing spot was
     * blocked by the UFO glass curtain / dome still passed and the monster
     * landed inside a glass block. The whole descent now has to be clear:
     * solid floor at y=71 plus <b>air from y=72 up to the spawn height
     * {@link #UFO_DROP_Y}</b> (101). This is generic: any placed UFO glass /
     * dome block in the column excludes it, independent of how the visuals are
     * implemented.</p>
     *
     * <p><b>2026-12-21 20:0x user feedback ("史莱姆 magma cube 铁傀儡会卡在飞碟
     * 上 / 卡在飞碟的玻璃片上"):</b> the check only reached y=101, so the dome's
     * top panes at y=102/103 and the smooth_stone anchors at y=104 were never
     * inspected — a column with panes only in those top layers passed, the mob
     * spawned at y=101 inside the dome shell and its head / wide body stuck in
     * the glass. The column is now required to be air from y=72 through the
     * anchors (y=104, {@link UfoVisualRules#SMOOTH_STONE_Y}); additionally a
     * 3x3 footprint around the landing column must be air across the dome band
     * (y=97..104, {@link UfoOpeningAnimation#DOME_MIN_WORLD_Y}..anchors) so
     * wide bodies (Iron Golem 1.4 wide) cannot overlap ring panes either.</p>
     */
    private int[] pickUfoLandingSpot() {
        final List<int[]> spots = new ArrayList<>();
        for (int x = UFO_LAND_X_MIN; x <= UFO_LAND_X_MAX; x++) {
            for (int z = UFO_LAND_Z_MIN; z <= UFO_LAND_Z_MAX; z++) {
                final Block floor = activeWorld.getBlockAt(x, UFO_LAND_FLOOR_Y, z);
                if (floor.getType().isSolid() && !floor.getType().isAir()
                        && isClearUfoDropColumn(x, z)
                        && UfoVisualRules.dropFootprintClearOfDome(x, z)
                        && isClearUfoDropFootprint(x, z)) {
                    spots.add(new int[] {x, z});
                }
            }
        }
        if (spots.isEmpty()) {
            return null;
        }
        return spots.get(ThreadLocalRandom.current().nextInt(spots.size()));
    }

    /** True when every block from y=72 through the y=104 dome anchors is air. */
    private boolean isClearUfoDropColumn(final int x, final int z) {
        if (activeWorld == null) {
            return false;
        }
        final int top = UfoVisualRules.SMOOTH_STONE_Y;
        for (int y = UFO_LAND_FLOOR_Y + 1; y <= top; y++) {
            if (!activeWorld.getBlockAt(x, y, z).getType().isAir()) {
                return false;
            }
        }
        return true;
    }

    /**
     * True when the 3x3 columns around the landing column are all air across
     * the dome band (y=97..104). A 2.9-wide body can be dropped at the centre
     * of this footprint without overlapping ring panes or the y=104 anchors.
     */
    private boolean isClearUfoDropFootprint(final int x, final int z) {
        if (activeWorld == null) {
            return false;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                for (int y = UfoOpeningAnimation.DOME_MIN_WORLD_Y;
                     y <= UfoVisualRules.SMOOTH_STONE_Y; y++) {
                    if (!activeWorld.getBlockAt(x + dx, y, z + dz).getType().isAir()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Original FALL_DAMAGE_MULTIPLIER base -> 0 for an ordinary (non-Sentinel) UFO drop. */
    private void protectUfoDropFall(final LivingEntity living) {
        if (living == null) {
            return;
        }
        final AttributeInstance fallAttribute = living.getAttribute(Attribute.FALL_DAMAGE_MULTIPLIER);
        if (fallAttribute == null) {
            return;
        }
        final UUID id = living.getUniqueId();
        if (!ufoFallMultiplierOriginal.containsKey(id)) {
            ufoFallMultiplierOriginal.put(id, fallAttribute.getBaseValue());
        }
        fallAttribute.setBaseValue(0.0);
    }

    /** True while {@code entity} carries the temporary literal ufo_drop tag or its PDC owner marker. */
    private boolean isUfoDropEntity(final Entity entity) {
        if (entity == null) {
            return false;
        }
        return entity.getScoreboardTags().contains(UFO_DROP_TAG)
                || entity.getPersistentDataContainer().has(ufoDropKey, PersistentDataType.STRING);
    }

    /**
     * Clears all temporary airdrop state from one entity: removes the literal
     * ufo_drop tag and PDC marker, restores the saved FALL_DAMAGE_MULTIPLIER
     * base for ordinary drops and removes the Sentinel Slow Falling effect.
     * Safe/no-op for entities that are not UFO drops.
     */
    private void clearUfoDropState(final Entity entity) {
        if (entity == null || !isUfoDropEntity(entity)) {
            return;
        }
        if (entity.getScoreboardTags().contains(UFO_DROP_TAG)) {
            entity.removeScoreboardTag(UFO_DROP_TAG);
        }
        entity.getPersistentDataContainer().remove(ufoDropKey);
        final Double original = ufoFallMultiplierOriginal.remove(entity.getUniqueId());
        if (original != null && entity instanceof LivingEntity living) {
            final AttributeInstance fallAttribute = living.getAttribute(Attribute.FALL_DAMAGE_MULTIPLIER);
            if (fallAttribute != null) {
                fallAttribute.setBaseValue(original);
            }
        }
        if (entity instanceof LivingEntity living) {
            if (living.hasPotionEffect(PotionEffectType.SLOW_FALLING)) {
                living.removePotionEffect(PotionEffectType.SLOW_FALLING);
            }
            living.setFallDistance(0.0f);
        }
    }

    /** Clears temporary airdrop state from every tagged/PDC-owned entity in the active world. */
    private void clearAllUfoDropStates() {
        if (activeWorld != null) {
            for (final Entity entity : new ArrayList<>(activeWorld.getEntities())) {
                if (isUfoDropEntity(entity)) {
                    clearUfoDropState(entity);
                }
            }
        }
        ufoFallMultiplierOriginal.clear();
    }

    /**
     * Changes one transient UFO visual block through {@code setSessionBlock}
     * and remembers its position for selective rollback. Skips positions
     * already recorded by another owner (windows/doors/task-53) and no-op
     * changes, so the UFO cleanup never steals another system's saved block.
     */
    private boolean setUfoVisualBlock(final Block block, final BlockData data) {
        if (block == null || data == null) {
            return false;
        }
        final BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        if (recordedChanges.contains(pos)) {
            return false;
        }
        if (block.getBlockData().equals(data)) {
            return false;
        }
        setSessionBlock(block, data);
        ufoVisualBlocks.add(pos);
        return true;
    }

    /**
     * R10+ static UFO visual (task-39 geometry + task-26 real dome): the eight
     * {@code smooth_stone} anchors at y=104 (four corners ±3,9/15 + four edge
     * midpoints ±4,12 and 0,8/16) plus the <b>decoded glass dome</b>
     * ({@link UfoVisualRules#domePanes()}, 155 lime panes at world x -4..4 /
     * y 97..103 / z 8..16, each with its decoded connection state). This
     * replaces the old 43-pane 8-column pillar curtain (“一个shit” feedback) and
     * is used directly on every R11+ round (no animation) and as the take-over
     * target after R10's opening. Every changed block goes through
     * {@link #setUfoVisualBlock} (setSessionBlock + own position set) and is
     * tracked in {@link #ufoVisualBlocks} for selective restore only.
     */
    private void setupUfoVisualsForRound() {
        if (session == null || activeWorld == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        clearUfoVisuals();
        final int stones = placeUfoAnchors();
        int panes = 0;
        for (final UfoVisualRules.DomePane pane : UfoVisualRules.domePanes()) {
            final Block block = activeWorld.getBlockAt(pane.x(), pane.y(), pane.z());
            final BlockData paneData = Bukkit.createBlockData(pane.state());
            if (block.getBlockData().equals(paneData)) {
                ufoActivePanes.add(pane.pane());
                panes++;
            } else if (block.getType().isAir() && setUfoVisualBlock(block, paneData)) {
                ufoActivePanes.add(pane.pane());
                panes++;
            }
        }
        plugin.getLogger().fine("[ufo] dome visual active for round "
                + (session == null ? "?" : session.getRound()) + ": anchors=" + stones
                + " domePanes=" + panes + "/" + UfoVisualRules.DOME_PANE_COUNT
                + " (decoded r10dymaticopen dome, R10+ long-term visual)");
    }

    /**
     * Places the eight task-39 {@code smooth_stone} anchors at y=104 through
     * {@link #setUfoVisualBlock} and returns how many are present. Anchors sit
     * above the dome box, so they never collide with a pane.
     */
    private int placeUfoAnchors() {
        final BlockData stoneData = Material.SMOOTH_STONE.createBlockData();
        int stones = 0;
        for (final UfoVisualRules.Point point : UfoVisualRules.smoothStonePositions()) {
            final Block block = activeWorld.getBlockAt(point.x(), point.y(), point.z());
            if (block.getBlockData().equals(stoneData)) {
                stones++;
            } else if (setUfoVisualBlock(block, stoneData)) {
                stones++;
            }
        }
        return stones;
    }

    /** Restores only this round's UFO blocks via MapRuntime selective rollback and clears particle positions. */
    private void clearUfoVisuals() {
        if (!ufoVisualBlocks.isEmpty() && activeWorld != null) {
            restoreSessionBlocks(ufoVisualBlocks);
        }
        ufoVisualBlocks.clear();
        ufoActivePanes.clear();
    }

    /**
     * Clears all transient UFO state (task-26 R10 opening animation, task-39/
     * task-26 static dome + anchors, tags, fall protection, Slow Falling) for a
     * round boundary (round clear, jump/skip, game over, abort, cleanup, new
     * round). Both block layers restore only their own recorded positions
     * through {@code restoreSessionBlocks} (the opening set and the static
     * visual set, which includes adopted R10 dome panes); the global
     * {@code restoreBlocks()} is never used here.
     */
    private void clearUfoRoundState() {
        clearUfoOpeningAnimation();
        clearUfoVisuals();
        clearAllUfoDropStates();
    }

    /** One green dust particle per actual lime-pane position; never at empty sampled coordinates. */
    private void tickUfoVisuals() {
        if (ufoActivePanes.isEmpty() || activeWorld == null || session == null
                || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Particle.DustOptions dust = new Particle.DustOptions(
                Color.fromRGB(UfoVisualRules.PARTICLE_COLOR_RGB), 1.0f);
        for (final UfoVisualRules.Pane pane : ufoActivePanes) {
            activeWorld.spawnParticle(Particle.DUST,
                    new Location(activeWorld, pane.x() + 0.5, pane.y() + 0.5, pane.z() + 0.5),
                    1, 0.0, 0.0, 0.0, 0.0, dust);
        }
    }

    /**
     * One-tick landing/state sweep for UFO drops: while airborne, ordinary
     * drops keep fall distance cleared as belt-and-braces beside the
     * FALL_DAMAGE_MULTIPLIER=0 attribute; on landing (or Sentinel ground
     * contact) clear the tag/PDC, restore the original fall multiplier and
     * remove Slow Falling. Runs only while RUNNING; death/invalid/clear paths
     * also call {@link #clearUfoDropState(Entity)}.
     */
    private void tickUfoDropStates() {
        if (session == null || cleaningUp || activeWorld == null
                || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        for (final TrackedZombie tracked : new ArrayList<>(zombies.values())) {
            final LivingEntity entity = tracked.entity();
            if (entity == null || !entity.isValid() || entity.isDead()
                    || !isUfoDropEntity(entity)) {
                continue;
            }
            final boolean landed = entity.isOnGround()
                    || (entity.getVehicle() != null && entity.getVehicle().isOnGround());
            if (landed) {
                clearUfoDropState(entity);
            } else if (entity.getFallDistance() > 0.0f) {
                entity.setFallDistance(0.0f);
            }
        }
    }

    // ------------------------------------------ task-26 R10 opening animation

    /**
     * Task-26: plays the one-off R10 "UFO opening" at round start.
     *
     * <p>Only R10 reaches this method ({@link #spawnRound} gates on
     * {@link UfoOpeningAnimation#playsOpeningAnimation(int)}); R11+ places the
     * static dome directly. Decoded from {@code r10dymaticopen.schem}: a single
     * pass shallow → middle → deep, 4 ticks per pose = 12 ticks = 0.6 s
     * ({@link UfoOpeningAnimation#openingSchedule()}), ending exactly on the
     * long-term dome pose (frame 0). Only lime stained-glass panes are placed
     * (never the three red_wool markers, never the static iron-trapdoor rim),
     * each via {@code MapRuntime.setSessionBlock} and tracked in
     * {@link #ufoOpeningBlocks} for selective rollback.</p>
     *
     * <p>The 8 smooth_stone anchors are placed when the opening finishes (they
     * would be hidden by nothing during the 0.6 s animation). Warning-timing
     * contract untouched: the UFO Elder Guardian sequence stays on ticks 0..170
     * (Giant uses its own converted/cure sequence), wave0 of R10 keeps its 200
     * ticks (30 of silence after the warning); the 12-tick opening leaves 188
     * ticks before wave0.</p>
     */
    private void startUfoOpeningAnimation(final int roundNumber) {
        clearUfoOpeningAnimation();
        if (session == null || activeWorld == null || cleaningUp
                || session.getPhase() != GamePhase.RUNNING
                || !currentMapRules().ufoEnabled()
                || !UfoDropRules.isDropRound(roundNumber)
                || !UfoOpeningAnimation.playsOpeningAnimation(roundNumber)) {
            return;
        }
        final List<UfoOpeningAnimation.Step> schedule = UfoOpeningAnimation.openingSchedule();
        final int token = ++ufoOpeningSequence;
        ufoOpeningRound = roundNumber;
        ufoOpeningElapsedTicks = 0;
        applyUfoOpeningFrame(UfoOpeningAnimation.frameAtTick(schedule, 0L));
        plugin.getLogger().fine("[ufo] opening animation started for round " + roundNumber
                + ": poses=" + UfoOpeningAnimation.OPENING_SEQUENCE_FRAMES.length
                + " (shallow->middle->deep) ticks/pose="
                + UfoOpeningAnimation.OPENING_TICKS_PER_FRAME + " total="
                + UfoOpeningAnimation.openingTotalTicks() + "t (R10 only) domePanes="
                + UfoOpeningAnimation.DOME_PANE_COUNT);
        ufoOpeningTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (token != ufoOpeningSequence) {
                return; // superseded or cancelled by a round boundary
            }
            if (session == null || cleaningUp || session.getPhase() != GamePhase.RUNNING
                    || session.getRound() != roundNumber || ufoOpeningRound != roundNumber) {
                clearUfoOpeningAnimation();
                return;
            }
            ufoOpeningElapsedTicks++;
            final int frame = UfoOpeningAnimation.frameAtTick(schedule, ufoOpeningElapsedTicks);
            if (frame < 0) {
                finishUfoOpeningAnimation();
                return;
            }
            if (frame != ufoOpeningFrame) {
                applyUfoOpeningFrame(frame);
            }
        }, 1L, 1L);
    }

    /**
     * Task-53: switches the displayed opening pose. The diff keeps shared
     * positions recorded (only their block data is re-stated) and selectively
     * restores the panes that the new pose no longer uses
     * ({@link UfoOpeningAnimation#panesToRestoreOnSwitch(int, int)} through
     * {@code restoreSessionBlocks}), so it never touches task-39 static
     * visuals, window boards, doors or any other session block. Positions
     * already booked by another system are skipped; the three red_wool markers
     * and the rim trapdoors are never part of any list handled here.
     */
    private void applyUfoOpeningFrame(final int frameIndex) {
        if (activeWorld == null || frameIndex < 0 || frameIndex >= UfoOpeningAnimation.FRAME_COUNT) {
            return;
        }
        final List<UfoOpeningAnimation.Block> panes = UfoOpeningAnimation.frame(frameIndex).glassPanes();
        final Map<BlockPos, UfoOpeningAnimation.Block> next = new LinkedHashMap<>();
        for (final UfoOpeningAnimation.Block pane : panes) {
            next.put(new BlockPos(pane.worldX(), pane.worldY(), pane.worldZ()), pane);
        }
        // 1) Selectively restore panes of the previous pose that the new pose
        //    does not keep (owned positions only -> never another system's block).
        final Set<BlockPos> stale = new HashSet<>();
        if (ufoOpeningFrame >= 0 && ufoOpeningFrame != frameIndex) {
            for (final UfoOpeningAnimation.Block b
                    : UfoOpeningAnimation.panesToRestoreOnSwitch(ufoOpeningFrame, frameIndex)) {
                final BlockPos pos = new BlockPos(b.worldX(), b.worldY(), b.worldZ());
                if (ufoOpeningBlocks.contains(pos)) {
                    stale.add(pos);
                }
            }
        }
        // Defensive: any position we still own that the next pose does not use.
        for (final BlockPos pos : ufoOpeningBlocks) {
            if (!next.containsKey(pos)) {
                stale.add(pos);
            }
        }
        if (!stale.isEmpty()) {
            restoreSessionBlocks(stale);
            ufoOpeningBlocks.removeAll(stale);
        }
        // 2) Place / re-state the new pose's panes. setSessionBlock records the
        //    ORIGINAL block data only on the first write of a position, so a
        //    shared position keeps its pre-animation original across poses.
        for (final Map.Entry<BlockPos, UfoOpeningAnimation.Block> entry : next.entrySet()) {
            final BlockPos pos = entry.getKey();
            final boolean owned = ufoOpeningBlocks.contains(pos);
            if (!owned && recordedChanges.contains(pos)) {
                continue; // another system's session block at this position: never steal it
            }
            final Block block = activeWorld.getBlockAt(pos.x(), pos.y(), pos.z());
            final BlockData data = Bukkit.createBlockData(entry.getValue().state());
            if (block.getBlockData().equals(data)) {
                continue;
            }
            setSessionBlock(block, data);
            ufoOpeningBlocks.add(pos);
        }
        ufoOpeningFrame = frameIndex;
    }

    /**
     * Task-26: the R10 opening reached its last tick (round tick 12). The
     * final pose is already the long-term dome pose, so instead of restoring it
     * and re-placing the same 155 panes (which would flicker), the animation's
     * panes are <b>adopted</b> as the static dome: ownership moves from
     * {@link #ufoOpeningBlocks} to {@link #ufoVisualBlocks}, the particle list
     * switches to the dome positions and the 8 smooth_stone anchors are placed.
     * If the last frame is not the dome pose (defensive), the animation is
     * rolled back and {@link #setupUfoVisualsForRound()} places the dome
     * normally. Does nothing if the session/round changed in between.
     */
    private void finishUfoOpeningAnimation() {
        final int roundNumber = ufoOpeningRound;
        final int elapsed = ufoOpeningElapsedTicks;
        final int frame = ufoOpeningFrame;
        if (session == null || cleaningUp || session.getPhase() != GamePhase.RUNNING
                || session.getRound() != roundNumber
                || !currentMapRules().ufoEnabled()
                || !UfoDropRules.isDropRound(roundNumber)) {
            clearUfoOpeningAnimation();
            return;
        }
        if (frame != UfoOpeningAnimation.DOME_FRAME_INDEX) {
            clearUfoOpeningAnimation();
            setupUfoVisualsForRound();
            plugin.getLogger().fine("[ufo] opening finished at tick " + elapsed
                    + " from non-dome pose " + frame + "; dome re-placed for round " + roundNumber);
            return;
        }
        adoptUfoOpeningDomeAsStatic();
        final int stones = placeUfoAnchors();
        plugin.getLogger().fine("[ufo] opening finished at tick " + elapsed
                + "; adopted " + ufoVisualBlocks.size() + " dome blocks as the R10+ static visual"
                + " (anchors=" + stones + ")");
    }

    /**
     * Task-26: turns the opening's final dome panes into the static R10+ dome
     * without restoring/replacing them. Cancels the task, transfers the owned
     * positions to {@link #ufoVisualBlocks} (so round-end cleanup restores
     * exactly these blocks) and rebuilds the particle list from
     * {@link UfoVisualRules#domePanePositions()}.
     */
    private void adoptUfoOpeningDomeAsStatic() {
        endUfoOpeningTask();
        ufoVisualBlocks.addAll(ufoOpeningBlocks);
        ufoOpeningBlocks.clear();
        ufoActivePanes.clear();
        ufoActivePanes.addAll(UfoVisualRules.domePanePositions());
        ufoOpeningFrame = -1;
        ufoOpeningElapsedTicks = 0;
        ufoOpeningRound = -1;
    }

    /** Cancels the opening task and bumps the token, WITHOUT restoring any block. */
    private void endUfoOpeningTask() {
        ufoOpeningSequence++;
        cancelTask(ufoOpeningTask);
        ufoOpeningTask = null;
    }

    /**
     * Task-53: cancels the opening-animation task (if any), restores ONLY the
     * session block positions it recorded in {@link #ufoOpeningBlocks}
     * (through {@code restoreSessionBlocks}) and clears its state. It never
     * calls the global {@code restoreBlocks()} and never touches the task-39
     * visual set, window boards or doors. Idempotent; called from
     * {@link #clearUfoRoundState()} so round clear / jump / skip / game over /
     * abort / cleanup / next round all roll the animation back.
     */
    private void clearUfoOpeningAnimation() {
        endUfoOpeningTask();
        final Set<BlockPos> stale = new HashSet<>(ufoOpeningBlocks);
        if (!stale.isEmpty() && activeWorld != null) {
            restoreSessionBlocks(stale);
        }
        ufoOpeningBlocks.clear();
        ufoOpeningFrame = -1;
        ufoOpeningElapsedTicks = 0;
        ufoOpeningRound = -1;
    }

    /**
     * Spawns, configures (appearance / attributes / equipment / PDC) and tracks
     * ONE zombie at an explicit location. Does NOT touch the remaining-zombie
     * counter: the caller does (round totals already include the wave zombies;
     * a split child adds one after each successful spawn).
     *
     * @param slimeSizeOverride &ge;0 overrides the appearance's slime/magma cube size (split children use the
     *                          stage-chain size 23→15→11→7→3→1→0; -1 = use appearance)
     * @param healthOverride    &gt;0 overrides {@code kind.maxHealth()} (split children: the stage HP
     *                          {@code 900/324/144/64/16/4/1} from {@link CubeSplitRules#splitHealth(int)})
     * @param attackOverride    &gt;0 overrides {@code kind.attackDamage()} (split children: scaled by size)
     * @return the tracked living entity, or null when spawning failed (already cleaned up)
     */
    protected LivingEntity spawnZombieAt(final ZombieKind kind, final Location location,
                                         final int slimeSizeOverride, final double healthOverride,
                                         final double attackOverride) {
        return spawnZombieAt(kind, location, slimeSizeOverride, healthOverride, attackOverride, false);
    }

    /**
     * Internal spawn with the task-37 growing-blob flag. {@code growingBlob}
     * is true only for ordinary growing Slime Blob / Magma Blob spawns from
     * {@link #spawnWaveZombieAt}: they begin at Size 0 with the growth base
     * HP/speed/defense and a scheduled first stage. Mega chain children,
     * Molten-summoned fixed Magma Cubes and every other spawn pass false and
     * keep their own overrides.
     */
    private LivingEntity spawnZombieAt(final ZombieKind kind, final Location location,
                                       final int slimeSizeOverride, final double healthOverride,
                                       final double attackOverride, final boolean growingBlob) {
        if (session == null || activeWorld == null || activeMap == null) {
            return null;
        }
        // Appearance/skin from docs/AA僵尸实体与头颅方案表.md: entity body,
        // player-head texture (when the table gives one), armor and hand items.
        final ZombieAppearance appearance = ZombieAppearance.of(kind);
        final EntityType entityType = appearance != null ? appearance.entityType()
                : (kind == ZombieKind.ALIEN ? EntityType.ZOMBIE : EntityType.SKELETON);
        LivingEntity spawned = null;
        try {
            // 2026-12-22 user: remove every vanilla special variant (chicken
            // jockey, random baby, random equipment, random spawn / leader
            // attribute bonuses, door breaking, reinforcements, drowned
            // conversion, ...). World#spawnEntity() randomizes spawn data and
            // calls Zombie#finalizeSpawn; use the randomizeData=false overload
            // so finalizeSpawn never runs, then sanitize as a second line.
            final Entity created = VanillaMobVariants.spawnUnrandomized(activeWorld, location, entityType);
            if (!(created instanceof LivingEntity living)) {
                if (created != null) {
                    created.remove();
                }
                return null;
            }
            spawned = living;
            if (appearance != null) {
                appearance.applyBody(living);
            } else if (living instanceof Zombie zombie) {
                // World/capture state can produce a baby Zombie variant; M2
                // Alien must always be an adult (fast babies break pacing/aim).
                zombie.setAdult();
                zombie.setShouldBurnInDay(false);
            } else if (living instanceof AbstractSkeleton skeleton) {
                skeleton.setShouldBurnInDay(false);
            }
            // Belt-and-braces removal of any vanilla spawn randomness that
            // could still have applied to the body (including a chicken mount
            // spawned before Bukkit returned the entity to us).
            VanillaMobVariants.sanitize(living);
            if (living instanceof PigZombie pig && kind == ZombieKind.PIG_ZOMBIE) {
                // 2026-12-23 user: Pig Zombies are always actively angry and
                // attack players in every difficulty (EZ/Normal/RIP). Anger is
                // NOT the RIP half-health special effect: that is only the
                // extra +0.05 BASE speed applied in maintainZombies.
                pig.setAngry(true);
            }
            // Paper 26.2: Slime and MagmaCube are siblings, both extend
            // AbstractCubeMob (MagmaCube is NOT a Slime here) — use the common
            // cube type so magma blob children get their size too. Ordinary
            // growing blobs pass Size 0 here (task-37); Mega chain children pass
            // their explicit chain stage size (task-40: 23→15→11→7→3→1→0).
            if (slimeSizeOverride >= 0 && CubeMobCompat.isCube(living)) {
                // slimeSizeOverride is the NBT Size (0 = terminal, 23 = king).
                // The cube setSize expects the internal size (NBT + 1,
                // clamped 1..127); it also resets health / size-derived
                // attributes, so the overrides below follow it.
                CubeMobCompat.setApiSize(living, CubeSplitRules.apiSize(slimeSizeOverride));
            }
            final int finalCubeSize = slimeSizeOverride >= 0 ? slimeSizeOverride
                    : (appearance != null ? appearance.slimeSize() : 0);
            // tofix3 (16:59): Alien HP follows the round anchors (R8 22, R11 25,
            // R15 30, R17 34, R50 80); other kinds use their ZombieKind value.
            final int round = session == null ? 1 : session.getRound();
            // 2026-12-20 endgame G-01: R102-R105's Old One is the "paper Old One"
            // (archived: 900 HP, almost no attack): [remake] attack 1.0.
            // R2-04: the paper-Old-One stat override is AA Endgame behaviour
            // and is gated by the active rules' endgame flag.
            final boolean paperOldOne = kind == ZombieKind.THE_OLD_ONE
                    && currentMapRules().endgameEnabled()
                    && EndgameRules.isPaperOldOneRound(round);
            // 2026-12-21 Iron Golem authoritative per-round / per-wave table:
            // pass the spawn wave context so HP is resolved by the same
            // wave-aware lookup as speed and melee (R41 W1 150 vs W2/W3 200,
            // R47/R52 W3 200 vs other waves 250, R31 W2/W3 175, ...). Other
            // kinds ignore the wave parameters; outside spawnWave both fields
            // are -1 (= Wave 1).
            final double maxHp = healthOverride > 0.0 ? healthOverride
                    : (paperOldOne ? EndgameRules.PAPER_OLD_ONE_HEALTH
                            : ZombieRoundStats.maxHealth(kind, round,
                                    spawningWaveIndex, spawningWaveAtSeconds));
            // 2026-12-20 xAlign attack table: the Giant kinds list a base 50.0
            // with Weakness 8, whose vanilla -4/level reduction makes the
            // effective melee 18.0; every other kind uses its table value.
            final double attack = attackOverride > 0.0 ? attackOverride
                    : (paperOldOne ? EndgameRules.PAPER_OLD_ONE_ATTACK
                            : ZombieRoundStats.effectiveAttackDamage(kind));
            final AttributeInstance maxHealth = living.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealth != null) {
                maxHealth.setBaseValue(maxHp);
            }
            living.setHealth(maxHp);
            // Each kind fights with its xAlign attack damage and task-51
            // per-round movement-speed staircase (held between steps, never
            // interpolated; wave context handles Pig Zombie R16). Iron Golem
            // uses the user-authoritative 18-row per-round / per-wave table
            // (2026-12-21 18:30) via StrengthRules.ironGolemSpeed with the same
            // wave context as HP and melee. Kinds without the attribute are
            // skipped.
            final AttributeInstance attackDamage = living.getAttribute(Attribute.ATTACK_DAMAGE);
            if (attackDamage != null) {
                // Task-35: Rainbow Zombie is ranged-only; its normal contact /
                // melee damage must be zero. Chagluglu's squid is passive (the
                // carrier receives the same zero below). The public attack
                // table in ZombieKind stays unchanged.
                attackDamage.setBaseValue(SpecialMobRules.isMeleeDisabled(kind) ? 0.0 : attack);
            }
            final AttributeInstance movementSpeed = living.getAttribute(Attribute.MOVEMENT_SPEED);
            if (movementSpeed != null) {
                if (isGiantKind(kind)) {
                    // 2026-12-22 user: a Giant is not a Zombie (Giant extends
                    // Monster) and must not inherit the zombie movement-speed
                    // staircase. Its attribute stays at the Giant's own vanilla
                    // base speed 0.5. Since 2026-12-23 chase movement is normal
                    // ground PathNavigation (driven from maintainZombies), not
                    // a manual velocity override.
                    movementSpeed.setBaseValue(HeavyMobRules.GIANT_VANILLA_MOVEMENT_SPEED);
                } else {
                    final double spawnSpeed = growingBlob
                            ? CubeSplitRules.growthSpeed(kind, finalCubeSize)
                            : ZombieRoundStats.movementSpeed(kind, round,
                                    spawningWaveIndex, spawningWaveAtSeconds);
                    movementSpeed.setBaseValue(spawnSpeed);
                    if (kind == ZombieKind.PIG_ZOMBIE) {
                        pigZombieBaseSpeed.put(living.getUniqueId(), spawnSpeed);
                    }
                    // 2026-12-21 21:3x user CSV (movement speed final.csv): base
                    // set above for EARTHWORM is the Baby Worm Base_Movement_Speed
                    // 0.28 (R5-37) / 0.29 (R38-73) / 0.30 (R74-93) / 0.31 (R94+).
                    // applyBody() made the body a baby Zombie, so vanilla's
                    // `minecraft:baby` ADD_MULTIPLIED_BASE +0.5 modifier (x1.5;
                    // Paper baby-zombie-movement-modifier 0.5) stays in place and
                    // the final attribute is the CSV's Final_Movement_Speed: 0.42 /
                    // 0.435 / 0.45 / 0.465. Only the small worm uses this column —
                    // the adult Worm Zombie keeps its own table values.
                }
            }
            if (kind == ZombieKind.IRON_GOLEM) {
                // User-authoritative Iron Golem table (2026-12-21 18:30) is
                // wave-sensitive (R41 W1 vs W2/W3, R47/R52 W3, ...): keep the
                // spawn wave context so the manual melee damage lookup in
                // tickHeavyChasers uses the same row as HP / speed.
                spawnWaveContext.put(living.getUniqueId(),
                        new WaveContext(spawningWaveIndex, spawningWaveAtSeconds));
            }
            // Mega Magma stage-1 king carries the documented 90 armour cap; the
            // smaller stages get (Size+1)×3 (set when their split children spawn).
            // G-07 (2026-12-20): the vanilla ARMOR attribute cannot express more
            // than the 30-point clamp / 20-point (80%) effective cap, so the
            // attribute is kept at 0 here (no vanilla armor layer, no double
            // reduction) and the real 90-armour custom layer is applied once per
            // hit by GameManager.applySessionArmorRules (EntityDamageEvent
            // MONITOR) using CubeSplitRules.megaMagmaArmor(size) under the flat
            // 1.8 rule (90 -> capped 80%; task-40).
            if (kind == ZombieKind.MEGA_MAGMA && finalCubeSize > 0) {
                final AttributeInstance armor = living.getAttribute(Attribute.ARMOR);
                if (armor != null) {
                    armor.setBaseValue(0.0);
                }
            }
            // Task-37 ordinary growing blobs: defense grows with Size
            // (Slime 0 at every stage; Magma 3 + 3×Size -> 30). GameManager's
            // ordinary ARMOR path turns the attribute into flat-1.8 reduction:
            // Size 0 Magma 3 -> 12%, Size 9 Magma 30 -> capped 80%. Mega chain
            // children never pass growingBlob=true and keep their custom layer.
            if (growingBlob) {
                final AttributeInstance armor = living.getAttribute(Attribute.ARMOR);
                if (armor != null) {
                    armor.setBaseValue(CubeSplitRules.growthDefensePoints(kind, finalCubeSize));
                }
            }
            // 2026-12-20 endgame G-01: World Ender carries the archived 20
            // armour (plain vanilla Attribute.ARMOR; not part of the Mega Magma
            // custom-reduction family, so G-07's monitor does not touch it).
            if (kind == ZombieKind.WORLD_ENDER && currentMapRules().endgameEnabled()) {
                final AttributeInstance armor = living.getAttribute(Attribute.ARMOR);
                if (armor != null) {
                    armor.setBaseValue(EndgameRules.WORLD_ENDER_ARMOR);
                }
            }
            // 2026-12-20 task-29: every Giant form (gold / iron / diamond /
            // rainbow) is immune to gun / skill / Puncher knockback for the
            // whole game. KNOCKBACK_RESISTANCE = 1.0 makes vanilla damage
            // knockback zero (this covers the primary melee Puncher hit, whose
            // velocity is applied by the server after our
            // EntityDamageByEntityEvent); GameRuntimeBase.applyKnockback and
            // damageZombieFromSession carry the matching plugin-side guards.
            // The Giant defence points (9/15/20/7) are NOT taken from the
            // ARMOR attribute — GameManager.applySessionArmorRules reads
            // ZombieRoundStats.defensePoints(kind) for these four kinds.
            if (ZombieRoundStats.isGiantKind(kind)) {
                final AttributeInstance knockbackResistance =
                        living.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                if (knockbackResistance != null) {
                    knockbackResistance.setBaseValue(1.0);
                }
            }
            // 2026-12-20 15:5x "检查巨人 铁傀儡是否做好了索敌": vanilla Giant keeps
            // the 0.6 default STEP_HEIGHT (Iron Golem has 1.0). The AA plaza is
            // built from 1-block-high terraces (live block probe: floor y=71 at
            // x=9..11, floor y=72 at x=7..8), and live RCON samples at R58 showed
            // two Giants standing at y=71 with zero horizontal motion while the
            // players were on the y=72 terrace. Give every Giant the Iron Golem's
            // 1.0 step height so it can walk up those single-block steps while
            // chasing. No other attribute is touched: knockback resistance stays
            // 1.0, speed / attack damage keep their ZombieKind values.
            if (isGiantKind(kind)) {
                final AttributeInstance stepHeight = living.getAttribute(Attribute.STEP_HEIGHT);
                if (stepHeight != null) {
                    stepHeight.setBaseValue(1.0);
                }
            }
            // 2026-12-20 15:5x: the heavy chasers use a 64-block aggro range
            // (HEAVY_CHASE_RANGE, enforced by tickHeavyChasers / maintainZombies).
            // Vanilla target goals (Iron Golem's HurtByTargetGoal /
            // NearestAttackableTargetGoal) drop the target once it is farther
            // than FOLLOW_RANGE (Mob default 16), which would clear the forced
            // player target between 16 and 64 blocks; align the attribute with
            // the heavy chase range. Giant has no goals, so this is a no-op for
            // it today and only keeps the two families consistent.
            if (isGiantKind(kind) || kind == ZombieKind.IRON_GOLEM) {
                final AttributeInstance followRange = living.getAttribute(Attribute.FOLLOW_RANGE);
                if (followRange != null) {
                    // Task-22 authoritative Iron Golem Follow Range = 16.0; the
                    // Giants keep their 64-block heavy chase range.
                    followRange.setBaseValue(isGiantKind(kind)
                            ? HEAVY_CHASE_RANGE : IRON_GOLEM_FOLLOW_RANGE);
                }
            }
            if (living instanceof org.bukkit.entity.Ghast ghast) {
                // Original: Ghasts hang upside down in fixed spots and never move
                // on their own (only pushed by a Giant / another Ghast's fireball).
                // 2026-12-20 gap G-05: disabling the vanilla AI also disables the
                // vanilla Ghast fireball goal, so the triple-fireball attack is
                // the plugin's own tickGhastVolleys() (see FireballRules).
                // 2026-12-20 15:0x feedback: the upside-down look comes from the
                // vanilla "Dinnerbone" name-tag easter egg (set after the shared
                // red display name below). 2026-12-20 15:1x clarification: the
                // Ghast DOES face players again; its body yaw is turned every
                // tick by lookGhastAtPlayer() from tickGhastVolleys() while the
                // body itself still never moves / navigates / breaks windows.
                ghast.setGravity(false);
                ghast.setAI(false);
            }
            if (living instanceof org.bukkit.entity.Squid squid) {
                // Chagluglu is a squid hovering in the air in the original
                // (docs/AA僵尸实体与头颅方案表.md §3). Water mobs dry out on
                // land, so let it hover (no gravity) and keep its air topped
                // up in maintainZombies().
                squid.setGravity(false);
            }
            if (CubeMobCompat.isCube(living)) {
                // 2026-12-22 user ("完全重写史莱姆和岩浆怪走路系统 应当类似僵尸
                // 在xy移动 不可跳跃 可上一格台阶"): the vanilla cube controller
                // (CubeMobMoveControl) can only hop. Install the ordinary ground
                // MoveControl used by Zombies instead, keep AI/PathNavigation
                // live, and give every cube the zombie step height (0.6, not
                // 1.0 — a 1.0 step height made vanilla collide() snap a full
                // block in one tick, the "teleport on steps" report). Movement
                // is then the same Pathfinder lane as the other zombies
                // (maintainZombies -> getPathfinder().moveTo every 500 ms);
                // a one-block ledge uses the zombie-style step-up hop from
                // handleEntityJump.
                living.setGravity(true);
                if (!CubeGroundRules.walksLikeZombie(kind)) {
                    // Mega Blob keeps its stationary arena-centre role; the
                    // generic stationary block below disables AI as well.
                    living.setAI(false);
                } else {
                    final CubeGroundMovement.Result groundMovement = CubeGroundMovement.install(living);
                    if (!groundMovement.success()) {
                        plugin.getLogger().warning("[cube] zombie-style ground movement install failed for "
                                + kind.id() + ": " + groundMovement.detail());
                        // Never leave a half-configured cube hopping around:
                        // freeze it until the selftest/deployment issue is fixed.
                        living.setAI(false);
                    }
                }
            }
            living.setRemoveWhenFarAway(false);
            living.setCanPickupItems(false);
            living.setPersistent(true);
            living.setFireTicks(0);
            final EntityEquipment equipment = living.getEquipment();
            if (equipment != null) {
                // Vanilla spawn equipment (random armor pieces, swords, or the
                // new spear/trident variants) must never leak onto our mobs:
                // clear EVERY slot and zero all drop chances, then apply only
                // the intended loadout from the zombie skin table: Alien wears
                // the Green Alien Plushie player head, Eye Hunter the Eye of
                // Ender head plus its bow.
                equipment.clear();
                for (final EquipmentSlot slot : EquipmentSlot.values()) {
                    equipment.setDropChance(slot, 0.0f);
                }
                if (appearance != null) {
                    appearance.applyEquipment(equipment);
                } else if (kind == ZombieKind.ALIEN) {
                    equipment.setHelmet(new ItemStack(Material.LEATHER_HELMET));
                } else {
                    equipment.setItemInMainHand(new ItemStack(Material.BOW));
                }
            }
            // tofix3: round-dependent melee weapon for Alien / Space Grunt
            // (wood axe → R8 stone axe → R9 iron axe; stone sword → R18 iron → R29 diamond).
            // 2026-12-20 task-29: Rainbow Giant golden sword by default, diamond
            // sword for R85's last Giant (wave index 5 / 30 s), R95's last two
            // (wave indices 4–5 / 26 s, 30 s) and all R90/R100 (spawningWave*
            // is the wave context set by spawnWave around its spawn loop).
            // Ordinary Giants keep their empty main hand (no override).
            if (equipment != null) {
                final String weaponName = ZombieRoundStats.mainHandForRound(kind,
                        session == null ? 1 : session.getRound(),
                        spawningWaveIndex, spawningWaveAtSeconds);
                if (weaponName != null) {
                    equipment.setItemInMainHand(new ItemStack(Material.valueOf(weaponName)));
                }
            }
            // 2026-12-20 endgame G-01: the R102-R105 "paper Old One" holds PAPER
            // instead of the appearance's diamond sword (same head/armour/skin).
            if (equipment != null && paperOldOne) {
                equipment.setItemInMainHand(new ItemStack(Material.PAPER));
            }
            // 2026-12-23 combined feedback: a RIP The Old One has a 6.66%
            // chance to hold a diamond axe instead of its usual sword. The
            // R102-R105 paper Old One keeps its PAPER override.
            if (equipment != null && kind == ZombieKind.THE_OLD_ONE && !paperOldOne
                    && session != null
                    && DifficultyRules.oldOneDiamondAxeChance(session.getDifficulty()) > 0.0
                    && ThreadLocalRandom.current().nextDouble()
                            < DifficultyRules.oldOneDiamondAxeChance(session.getDifficulty())) {
                equipment.setItemInMainHand(new ItemStack(Material.DIAMOND_AXE));
            }
            // 彩虹皮革盔甲: these leather pieces are re-dyed every 2 ticks, and
            // each slot change replays the item's vanilla
            // equippable.equip_sound — with several Rainbow Zombies that is a
            // constant machine-gun of equip sounds (xAlign, 2026-12-19 18:14:
            // "没移除掉equippable.equip_sound组件"). Mute the equip sound on the
            // spawn items as well, so even the first frames are silent.
            if (equipment != null && appearance != null && appearance.rainbowArmor()) {
                muteRainbowArmorEquipSounds(equipment);
            }
            // 2026-12-22 user: "彻底移除怪物头上的名字 ... 使用tag".
            // CustomNameVisible=false is NOT enough: MobRenderer still draws a
            // custom-named mob's name tag while it is the crosshair pick. Every
            // monster therefore carries NO custom name; kind / damage-source
            // identity lives in scoreboard tags (see ZombieTags).
            living.customName(null);
            living.setCustomNameVisible(false);
            // 2026-12-20 15:0x feedback ("ghast没有用命名牌之类的方式倒立" +
            // "且恶魂不会看向玩家"): vanilla's Dinnerbone name-tag easter egg
            // renders any LivingEntity whose custom name is exactly "Dinnerbone"
            // (or "Grumm") upside-down (LivingEntityRenderer flips the model
            // 180° around Z). It is the ONE custom name we must keep: the client
            // renderer has no other upside-down switch. The name must be a plain
            // Component; hide its name tag even when aimed at by putting the
            // Ghast in a NameTagVisibility.NEVER scoreboard team.
            if (living instanceof org.bukkit.entity.Ghast ghast) {
                ghast.customName(Component.text("Dinnerbone"));
                ghast.setCustomNameVisible(false);
                hideFloatingNameTag(ghast);
                // Stationary upside-down statue: no awareness and no mob
                // target. No spawn pose is recorded or pinned any more — the
                // Ghast turns to face the nearest living player every tick via
                // lookGhastAtPlayer() (2026-12-20 15:1x clarification "恶魂应当
                // 能够看向玩家"), and that helper keeps pitch at 0 so the body
                // stays level and the Dinnerbone Z-flip is a clean upside-down
                // render (the old spawn-point pitch 180 is deliberately not
                // kept: it never flipped the Ghast and would fight the
                // easter-egg flip if a renderer ever applied pitch).
                ghast.setAware(false);
                ghast.setTarget(null);
            }
            // Task-21 (user 2026-12-21): Blaze behaves like a vanilla Blaze.
            // Gravity/AI/movement/hover stay enabled and a window spawn walks
            // itself out; it is no longer in isStationaryKind, so the generic
            // stationary block below never touches it.
            if (ZombieRoundStats.isStationaryKind(kind) && living instanceof Mob mob) {
                // Stationary kinds: Ghast (hovering statue), Mega Blob
                // (arena-centre king) and World Ender (R101 boss) never
                // self-move. Disable AI / awareness / target here;
                // maintainZombies() and tickSlimeWalking() also skip their
                // navigation, board-breaking and cube-walk drivers.
                // HP, armour, hit-taking, death and special schedulers remain.
                mob.setAI(false);
                mob.setAware(false);
                mob.setTarget(null);
            }
            if (kind == ZombieKind.WORLD_ENDER && currentMapRules().endgameEnabled()) {
                // Keep the R101 boss rooted even while taking weapon damage:
                // 1.0 resistance cancels vanilla damage knockback, while hits
                // still deal damage normally. (Unlike Giants this is only set
                // for the stationary World Ender.)
                final AttributeInstance knockbackResistance =
                        living.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                if (knockbackResistance != null) {
                    knockbackResistance.setBaseValue(1.0);
                }
            }
            if (living instanceof Mob mob && !ZombieRoundStats.isStationaryKind(kind)) {
                if (isGiantKind(kind)) {
                    // 2026-12-23 user: restore normal ground pathfinding. Paper's
                    // Giant registers no goalSelector/targetSelector goals, so
                    // keeping AI + awareness on only ticks the PathNavigation
                    // and its MoveControl; the plugin still owns target choice
                    // (target stays null) and melee in tickHeavyChasers. Walls,
                    // floors, gravity and players collide normally; only the
                    // separate slime team refuses cross-team collisions.
                    mob.setAI(true);
                    mob.setAware(true);
                    mob.setTarget(null);
                } else {
                    mob.setAware(true);
                    if (RangedCombatRules.isRangedShooter(kind)) {
                        // 2026-12-22 user: these ranged kinds must no longer acquire
                        // melee targets. Keep their AI available for the plugin's
                        // own Pathfinder chase, but never hand them a vanilla mob
                        // target (which would start MeleeAttackGoal).
                        mob.setTarget(null);
                    } else if (kind == ZombieKind.BLAZE) {
                        // 2026-12-22 user: a Blaze must break a window board,
                        // walk out of the opening and only then resume normal
                        // target/chase/fire behaviour. Do not hand it a target
                        // at spawn; maintainZombies() supplies one once it is
                        // on the interior side of the window.
                        mob.setTarget(null);
                    } else {
                        final Player target = nearestAlivePlayer(location);
                        if (target != null) {
                            mob.setTarget(target);
                        }
                    }
                }
            }
            living.getPersistentDataContainer().set(zombieKey, PersistentDataType.STRING, session.getId().toString());
            for (final String tag : ZombieTags.monsterTags(kind)) {
                living.addScoreboardTag(tag);
            }
            final UUID trackedId = living.getUniqueId();
            zombies.put(trackedId, new TrackedZombie(living, kind));
            // Same-scoreboard-team soft collision: Giants ignore the hitboxes
            // of Magma/Slime Blobs (and vice versa), but walls, floors and
            // players still collide. No noPhysics/no-gravity is used.
            ZombieCollisionTeams.join(living, kind);
            // Rainbow Zombie / Space Blaster family: first volley only after one
            // full interval, so a freshly spawned zombie does not instantly open
            // fire ("隔一段时间"). Both families share the deadline map.
            if (kind == ZombieKind.RAINBOW_ZOMBIE) {
                rainbowVolleyNextAt.put(trackedId,
                        System.currentTimeMillis() + RangedVolleyRules.VOLLEY_INTERVAL_MILLIS);
            } else if (SpaceBlasterRules.isSpaceBlaster(kind)) {
                rainbowVolleyNextAt.put(trackedId,
                        System.currentTimeMillis() + SpaceBlasterRules.VOLLEY_INTERVAL_MILLIS);
            }
            // Task-37 ordinary growing blobs only: spawn at Size 0 and schedule
            // the first step toward that kind's cap (Slime 8 / Magma 9). Mega
            // chain children and fixed Magma Cubes never enter this branch.
            final int initialCubeSize = CubeMobCompat.isCube(living)
                    ? CubeSplitRules.nbtSize(CubeMobCompat.getApiSize(living)) : -1;
            if (growingBlob && CubeSplitRules.grows(kind)
                    && CubeMobCompat.isCube(living)
                    && CubeSplitRules.nextGrowthSize(kind, initialCubeSize) >= 0) {
                cubeNextGrowAt.put(trackedId, System.currentTimeMillis()
                        + CubeSplitRules.growthDelayMillis(kind, initialCubeSize));
            }
            // 2026-12-20 task-25: Chagluglu is a squid, which cannot pathfind on
            // land. Pair it with a hidden zombie carrier that carries the squid
            // on its head and does the chasing (attachChaglugluCarrier). If no
            // carrier can be created the squid is removed again and the spawn is
            // reported as failed, so the caller's discardRemainingZombie() keeps
            // the remaining-zombie count consistent.
            if (kind == ZombieKind.CHAGLUGLU && living instanceof org.bukkit.entity.Squid squid
                    && !attachChaglugluCarrier(squid, kind, location)) {
                zombies.remove(trackedId);
                if (living.isValid()) {
                    living.remove();
                }
                return null;
            }
            // Task-52: one successful tracked spawn for the round's fixed-round
            // power-up designated-monster table (split children / summoned
            // cubes also pass here and count as tracked spawns of the round).
            m4Runtime.onZombieSpawned(trackedId, round);
            return living;
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "Failed to spawn zombie " + kind + " at " + location, ex);
            ZombieCollisionTeams.leave(spawned);
            if (spawned != null && spawned.isValid() && !zombies.containsKey(spawned.getUniqueId())) {
                // The entity exists but never made it into the tracked map.
                // Remove it immediately so it cannot become an orphan zombie.
                spawned.remove();
            }
            return null;
        }
    }

    // ------------------------------------------ Chagluglu zombie carrier (task-25)
    //
    // 2026-12-20 15:0x feedback ("Changluglu似乎应该套个僵尸移动 总之现在它们
    // 躺平在窗户里 不会移动"): a Squid's pathfinder only navigates in water, so
    // on land the tracked squid never moved from its window spawn point. Each
    // CHAGLUGLU squid now rides a hidden zombie carrier that walks, targets
    // players and melees exactly like any other zombie; the squid follows as
    // its passenger (~2 m above the ground). Carriers are NOT in `zombies`.

    /**
     * Spawns and configures the hidden zombie carrier for a Chagluglu squid and
     * mounts the squid on it. The carrier gets the kind's movement speed and
     * melee attack damage, no equipment, no visible name and a hidden
     * "Chagluglu" display name; it is stamped with {@link #chaglugluCarrierKey}
     * and recorded in {@link #chaglugluCarriers}. On failure the half-created
     * carrier is removed and {@code false} is returned (the caller then undoes
     * the squid spawn so the remaining-zombie count stays consistent).
     */
    private boolean attachChaglugluCarrier(final org.bukkit.entity.Squid squid, final ZombieKind kind,
                                           final Location location) {
        final World world = location.getWorld();
        if (world == null) {
            return false;
        }
        Entity spawnedCarrier = null;
        try {
            // Same randomizeData=false spawn as every tracked monster: a
            // hidden carrier must never randomize into a baby / chicken jockey
            // or receive random vanilla bonuses.
            spawnedCarrier = VanillaMobVariants.spawnUnrandomized(world, location, EntityType.ZOMBIE);
            if (!(spawnedCarrier instanceof Zombie carrier)) {
                if (spawnedCarrier != null) {
                    spawnedCarrier.remove();
                }
                return false;
            }
            // Always an adult: a baby zombie variant (world difficulty / capture
            // state) would carry the squid far lower than the intended ~2 m.
            carrier.setAdult();
            carrier.setShouldBurnInDay(false);
            carrier.setInvisible(true);
            carrier.setSilent(true);
            carrier.setInvulnerable(true);
            carrier.setCanPickupItems(false);
            carrier.setPersistent(true);
            carrier.setRemoveWhenFarAway(false);
            carrier.setAI(true);
            carrier.setAware(true);
            carrier.setGravity(true);
            carrier.setFireTicks(0);
            // 2026-12-22: no custom name (it would render when aimed at); the
            // carrier's attribution identity is the scoreboard-tag pair below.
            carrier.customName(null);
            carrier.setCustomNameVisible(false);
            for (final String tag : ZombieTags.carrierTags(kind)) {
                carrier.addScoreboardTag(tag);
            }
            final EntityEquipment carrierEquipment = carrier.getEquipment();
            if (carrierEquipment != null) {
                carrierEquipment.clear();
                for (final EquipmentSlot slot : EquipmentSlot.values()) {
                    carrierEquipment.setDropChance(slot, 0.0f);
                }
            }
            final AttributeInstance carrierAttack = carrier.getAttribute(Attribute.ATTACK_DAMAGE);
            if (carrierAttack != null) {
                // Task-35 real behaviour: Chagluglu cannot melee — zeroing the
                // carrier's attack damage is independent of the pending ink
                // attack (disabled by default; no ink is scheduled without
                // authoritative values).
                carrierAttack.setBaseValue(SpecialMobRules.isMeleeDisabled(kind) ? 0.0 : kind.attackDamage());
            }
            final AttributeInstance carrierSpeed = carrier.getAttribute(Attribute.MOVEMENT_SPEED);
            if (carrierSpeed != null) {
                carrierSpeed.setBaseValue(ZombieRoundStats.movementSpeed(kind,
                        session == null ? 1 : session.getRound(),
                        spawningWaveIndex, spawningWaveAtSeconds));
            }
            VanillaMobVariants.sanitize(carrier);
            carrier.getPersistentDataContainer().set(chaglugluCarrierKey,
                    PersistentDataType.STRING, squid.getUniqueId().toString());
            // The squid rides on the carrier's head; the zombie's pathfinder then
            // moves the squid for free (passengers follow their vehicle).
            if (!carrier.addPassenger(squid)) {
                carrier.remove();
                return false;
            }
            chaglugluCarriers.put(squid.getUniqueId(), carrier.getUniqueId());
            return true;
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING,
                    "Failed to spawn the hidden Chagluglu carrier at " + location, ex);
            if (spawnedCarrier != null && spawnedCarrier.isValid()) {
                spawnedCarrier.remove();
            }
            return false;
        }
    }

    /** The carrier entity paired with a Chagluglu squid, or null when it is gone / not loaded. */
    private Entity chaglugluCarrierEntity(final UUID squidId) {
        final UUID carrierId = squidId == null ? null : chaglugluCarriers.get(squidId);
        return carrierId == null ? null : Bukkit.getEntity(carrierId);
    }

    /** True while the Chagluglu squid still has a valid, living carrier zombie. */
    private boolean hasValidChaglugluCarrier(final UUID squidId) {
        final Entity carrier = chaglugluCarrierEntity(squidId);
        return carrier != null && carrier.isValid() && !carrier.isDead();
    }

    /** True when {@code entity} is a hidden Chagluglu carrier zombie (live map or PDC marker). */
    private boolean isChaglugluCarrier(final Entity entity) {
        if (entity == null) {
            return false;
        }
        if (chaglugluCarriers.containsValue(entity.getUniqueId())) {
            return true;
        }
        return entity.getPersistentDataContainer().has(chaglugluCarrierKey, PersistentDataType.STRING);
    }

    /**
     * Removes the hidden carrier zombie paired with {@code squidId} (if any)
     * and forgets the pair. Called whenever a tracked Chagluglu squid dies or
     * is removed; a no-op for every other kind and when already cleaned up.
     */
    private void removeChaglugluCarrier(final UUID squidId) {
        if (squidId == null) {
            return;
        }
        final UUID carrierId = chaglugluCarriers.remove(squidId);
        if (carrierId == null) {
            return;
        }
        final Entity carrier = Bukkit.getEntity(carrierId);
        if (carrier != null && carrier.isValid()) {
            carrier.remove();
        }
    }

    /** Removes every paired carrier zombie and clears the map (clearZombies / cleanup finally). */
    private void removeAllChaglugluCarriers() {
        if (chaglugluCarriers.isEmpty()) {
            return;
        }
        final Set<UUID> carrierIds = new HashSet<>(chaglugluCarriers.values());
        chaglugluCarriers.clear();
        for (final UUID carrierId : carrierIds) {
            final Entity carrier = Bukkit.getEntity(carrierId);
            if (carrier != null && carrier.isValid()) {
                carrier.remove();
            }
        }
    }

    /**
     * A hidden carrier zombie died without its squid: the squid is the tracked
     * Chagluglu and must not be left behind. It is killed through the normal
     * EntityDeathEvent flow ({@link #handleEntityDeath}) so drop clearing,
     * remaining-zombie accounting and the round-clear check all run as usual
     * (the no-killer branch discards it: the carrier is invulnerable, so no
     * player ever gets kill credit for it). If the damage does not go through,
     * the next {@link #maintainZombies} pass sees the lost carrier and removes
     * the squid through its invalid-entity branch.
     */
    private void handleChaglugluCarrierDeath(final Entity dead) {
        if (dead == null || dead instanceof Player) {
            return;
        }
        final UUID carrierId = dead.getUniqueId();
        UUID squidId = null;
        for (final Map.Entry<UUID, UUID> pair : chaglugluCarriers.entrySet()) {
            if (pair.getValue().equals(carrierId)) {
                squidId = pair.getKey();
                break;
            }
        }
        if (squidId == null && dead.getPersistentDataContainer()
                .has(chaglugluCarrierKey, PersistentDataType.STRING)) {
            final String tagged = dead.getPersistentDataContainer()
                    .get(chaglugluCarrierKey, PersistentDataType.STRING);
            if (tagged == null) {
                return;
            }
            try {
                squidId = UUID.fromString(tagged);
            } catch (final IllegalArgumentException ignored) {
                return;
            }
        }
        if (squidId == null) {
            return;
        }
        chaglugluCarriers.remove(squidId);
        zombieNavNext.remove(squidId);
        final Entity squid = Bukkit.getEntity(squidId);
        if (!(squid instanceof LivingEntity living) || !living.isValid() || living.isDead()
                || !zombies.containsKey(squidId)) {
            return;
        }
        living.setNoDamageTicks(0);
        living.damage(Math.max(1.0, living.getHealth() + 1.0));
    }

    protected void onRoundCleared() {
        if (session == null || session.getPhase() != GamePhase.RUNNING || roundTransitionPending
                || !session.isRoundClear() || hasPendingWaves()) {
            return;
        }
        roundTransitionPending = true;
        // Task-52: discard this round's still-undropped power-up assignments
        // (an unkilled designated monster must never drop after the round end;
        // this also covers the final-round victory return below).
        m4Runtime.onRoundClearedPowerUps();
        // A cleared round cannot spawn its Giants/UFO drops any more; drop the
        // tail of any shared UFO/Giant warning still pending.
        cancelGiantWarnings();
        cancelMobRangedAttacks();
        clearUfoRoundState();
        // 2026-12-20 endgame G-01: a cleared round can never carry a pending
        // R101 wipe into the intermission / next round.
        resetWorldEnderState();
        final int current = session.getRound();
        if (current >= activeMap.maxRound(session.getDifficulty())) {
            if (session.markGameOver(true)) {
                handleGameOverAfterState(true);
            }
            return;
        }
        // 2026-12-20 user feedback: rounds now chain directly — the old
        // "ROUND N CLEAR / Next round in Ns" title and chat were removed and
        // the next round starts on the next tick. roundGapSeconds is kept for
        // config compatibility only and no longer delays the transition.
        broadcastRoundClearTime(current);
        roundTask = Bukkit.getScheduler().runTask(plugin, this::startNextRound);
        updateHud();
    }

    /**
     * Every 10th cleared round (10, 20, ... — never the final victory round,
     * which returns from {@link #onRoundCleared()} before this is reached)
     * announces the cumulative time of all rounds cleared so far: from the
     * start of round 1 of this game until round {@code round} was cleared
     * (2026-12-20 15:0x feedback: "每 10 回合汇报用时是前面所有回合的用时，
     * 而不是当前这一个回合的用时"). Chat is used instead of a title because
     * the next round's red ROUND banner shows one tick later and would
     * overwrite a title immediately.
     */
    private void broadcastRoundClearTime(final int round) {
        if (round <= 0 || round % 10 != 0 || roundsClockStartedAtMillis <= 0L) {
            return;
        }
        // Math.max guards a wall clock that jumped backwards (e.g. NTP): never
        // report a negative duration. The cumulative clock is started in
        // spawnRound and cleared by resetWaveState().
        final String time = formatRoundClearTime(
                Math.max(0L, System.currentTimeMillis() - roundsClockStartedAtMillis));
        for (final Player player : onlineParticipants()) {
            final String language = GameIntroText.languageFor(player.locale());
            final String message = GameIntroText.isChinese(language)
                    ? "第" + round + "回合用时: " + time
                    : "Round " + round + " clear time: " + time;
            player.sendMessage(Component.text(message, NamedTextColor.GOLD));
        }
    }

    /** Formats an elapsed duration as {@code M:SS} or {@code MM:SS} (e.g. {@code 6:28}). */
    private static String formatRoundClearTime(final long elapsedMillis) {
        final long totalSeconds = Math.max(0L, elapsedMillis) / 1000L;
        return String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60L, totalSeconds % 60L);
    }

    protected void startNextRound() {
        roundTask = null;
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        roundTransitionPending = false;
        final int next = DifficultyRoundRules.nextSourceRound(activeMap.id(),
                session.getDifficulty(), session.getRound(), activeMap.maxRound(session.getDifficulty()));
        if (next < 1) {
            if (session.markGameOver(true)) {
                handleGameOverAfterState(true);
            }
            return;
        }
        final RoundDefinition round = activeMap.round(next, session.getDifficulty()).orElse(null);
        if (round == null) {
            if (session.markGameOver(true)) {
                handleGameOverAfterState(true);
            }
            return;
        }
        spawnRound(next);
    }

    /**
     * Debug/acceptance helper: abandon the current round and start
     * {@code roundNumber} immediately through the normal
     * {@link #spawnRound(int)} path (which resets the remaining-zombie counter
     * and schedules every wave). Existing zombies and pending wave tasks are
     * cleared; no gold or kill is credited.
     */
    protected boolean jumpToRound(final int roundNumber) {
        if (session == null || session.getPhase() != GamePhase.RUNNING || activeMap == null) {
            return false;
        }
        final RoundDefinition target = activeMap.round(roundNumber, session.getDifficulty()).orElse(null);
        if (target == null) {
            return false;
        }
        // Task-52: the skipped round's power-up assignments are discarded; the
        // destination round's spawnRound(target) below prepares a fresh table.
        m4Runtime.onRoundSkippedPowerUps();
        cancelWaveTasks();
        cancelTask(roundTask);
        roundTask = null;
        waveGeneration++;
        roundTransitionPending = false;
        clearZombies();
        spawnRound(target.number());
        return session != null && session.getPhase() == GamePhase.RUNNING
                && session.getRound() == target.number();
    }

    // -------------------------------------------------------------- game over

    /**
     * Red round-start banner in each player's client language plus the Wither
     * spawn roar (1.0 volume / 0.5 pitch) for the whole team. 2026-12-20
     * feedback ("跨回合字的时间提升至 4s"): the title now lives for 4.0 s
     * (500 ms fade-in / 3000 ms stay / 500 ms fade-out), matching the door
     * title timing.
     */
    private void showRoundBanner(final int roundNumber) {
        final Title.Times times = Title.Times.times(Duration.ofMillis(500),
                Duration.ofMillis(3000), Duration.ofMillis(500));
        for (final Player player : onlineParticipants()) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            final String language = GameIntroText.languageFor(player.locale());
            final Title title = Title.title(
                    Component.text(MapInterfaceText.roundTitle(roundNumber, language), NamedTextColor.RED),
                    Component.empty(), times);
            player.showTitle(title);
            player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.5f);
        }
    }

    /**
     * Game-over banner: {@code GAME OVER!} / {@code 游戏结束！} over
     * {@code You survived to round <N>!} / {@code 你坚持到了第<N>回合！}, plus
     * the Ender Dragon death sound (1.0 volume / 1.0 pitch) for the whole team.
     * {@code reachedRounds} is the completed-round count (current round - 1 on
     * defeat, 2026-12-23 user).
     */
    private void showGameOverBanner(final int reachedRounds) {
        // 2026-12-21 20:1x user: every settlement title stays 4 s.
        final Title.Times times = Title.Times.times(Duration.ofMillis(150),
                Duration.ofMillis(EndgameRules.SETTLEMENT_TITLE_STAY_MILLIS), Duration.ofMillis(300));
        for (final Player player : onlineParticipants()) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            final String language = GameIntroText.languageFor(player.locale());
            final Title title = Title.title(
                    Component.text(MapInterfaceText.gameOverTitle(language), NamedTextColor.RED),
                    Component.text(MapInterfaceText.gameOverSubtitle(reachedRounds, language),
                            NamedTextColor.WHITE),
                    times);
            player.showTitle(title);
            player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_DEATH, 1.0f, 1.0f);
        }
    }

    protected void handleGameOverAfterState(final boolean victory) {
        if (session == null || session.getPhase() != GamePhase.GAME_OVER || gameOverTask != null) {
            return;
        }
        cancelTask(countdownTask);
        countdownTask = null;
        cancelTask(roundTask);
        roundTask = null;
        waveGeneration++;
        resetWaveState();
        roundTransitionPending = false;
        clearZombies();
        if (victory) {
            final int rounds = activeMap == null ? 0
                    : DifficultyRoundRules.maxDisplayRound(activeMap.id(),
                            session.getDifficulty(), activeMap.maxRound(session.getDifficulty()));
            // 2026-12-20 endgame G-01 (R105): the final victory banner is
            // "You Win!" (gold bold) over the cleared-round subtitle; the
            // VICTORY sidebar status, chat broadcast, cleanup delay and lobby
            // return flow are unchanged.
            // task-49: banner and victory broadcast render in each player's
            // own language (You Win! / 你赢了！ etc.), colours/timing unchanged.
            // 2026-12-21 20:1x user: victory banner = "&aYou Win!" (green) over
            // "&7You made it to Round 105!" (gray), stays 4 s, and the victory
            // settlement plays the SAME Ender Dragon death sound as a loss.
            final Title.Times winTimes = Title.Times.times(Duration.ofMillis(150),
                    Duration.ofMillis(EndgameRules.SETTLEMENT_TITLE_STAY_MILLIS),
                    Duration.ofMillis(250));
            for (final Player player : onlineParticipants()) {
                if (player == null || !player.isOnline()) {
                    continue;
                }
                final String lang = LocalizedText.lang(player);
                player.showTitle(Title.title(
                        Component.text(EndgameRules.victoryTitle(lang), NamedTextColor.GREEN, TextDecoration.BOLD),
                        Component.text(EndgameRules.victorySubtitle(rounds, lang), NamedTextColor.GRAY),
                        winTimes));
                player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_DEATH, 1.0f, 1.0f);
            }
            broadcast(lang -> Component.text(EndgameRules.victoryBroadcast(rounds, lang),
                    NamedTextColor.GOLD));
        } else {
            // 2026-12-23 user: both victory and defeat settlements use
            // "坚持到了第 N 回合"; on defeat N = current display round - 1
            // (only completed rounds count). Screenshot 01_11.49.16 showed
            // "游戏结束！" + "你坚持到了第6回合！" (current round was 7).
            final int reachedRounds = EndgameRules.settlementRounds(session.getDisplayRound(), false);
            showGameOverBanner(reachedRounds);
            broadcast(lang -> Component.text(EndgameRules.gameOverBroadcast(reachedRounds, lang),
                    NamedTextColor.RED));
        }
        updateHud();
        // 2026-12-21 20:1x user: the game-over / victory phase must last until
        // the Ender Dragon death sound finishes playing (both outcomes now play
        // it). Keep the configured delay as a floor, but never return to the
        // lobby before the sound is done.
        final int delayTicks = Math.max(Math.max(0, gameOverDelaySeconds) * 20,
                EndgameRules.ENDER_DRAGON_DEATH_SOUND_TICKS + 10);
        gameOverTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            gameOverTask = null;
            cleanupSession("game over");
        }, delayTicks);
    }

    // --------------------------------------------------------------- zombies

    protected void maintainZombies(final long now) {
        if (zombies.isEmpty()) {
            return;
        }
        // 2026-12-20 endgame G-01: R101 World Ender wipe countdown on the actionbar.
        tickWorldEnderWarning(now);
        boolean removed = false;
        final Iterator<Map.Entry<UUID, TrackedZombie>> iterator = zombies.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, TrackedZombie> entry = iterator.next();
            final UUID id = entry.getKey();
            final LivingEntity entity = entry.getValue().entity();
            // 2026-12-20 task-25: Chagluglu is a squid riding a hidden zombie
            // carrier (see attachChaglugluCarrier). The squid's own pathfinder
            // does nothing on land; the carrier does the walking. If the
            // carrier died or vanished without a death event, the squid must
            // not be left behind as a "lying flat" orphan: settle the pair
            // through this invalid branch (no kill credit / drops).
            final boolean chagluglu = entry.getValue().kind() == ZombieKind.CHAGLUGLU;
            final boolean carrierLost = chagluglu && !hasValidChaglugluCarrier(id);
            // 2026-12-19 18:31: one blob fell out of the map (y=-27) and soft-
            // locked the round at ZOMBIES_LEFT=1. Any tracked zombie below the
            // arena safe floor is recycled through the normal death accounting
            // (discardRemainingZombie, no kill credit / drops) instead of living
            // forever off-map.
            final boolean fallen = entity.isValid() && !entity.isDead()
                    && CubeSpawnSafety.isFallen(entity.getLocation().getY(),
                            CubeSpawnSafety.DEFAULT_SAFE_MIN_Y);
            if (!entity.isValid() || entity.isDead() || fallen || carrierLost) {
                clearUfoDropState(entity);
                releaseFloatingNameTag(entity);
                ZombieCollisionTeams.leave(entity);
                if ((fallen || carrierLost) && entity.isValid()) {
                    entity.remove();
                }
                // Drop the paired hidden carrier as well (no-op for every other
                // kind and when the death event already removed it).
                removeChaglugluCarrier(id);
                iterator.remove();
                nextWindowBreak.remove(id);
                burnUntil.remove(id);
                zombieNavNext.remove(id);
                giantNextAttackAt.remove(id);
                pigZombieBaseSpeed.remove(id);
                spawnWaveContext.remove(id);
                cubeNextGrowAt.remove(id);
                cubeGrowAttempts.remove(id);
                megaChainCubes.remove(id);
                fixedMagmaCubes.remove(id);
                chainLineageRoot.remove(id);
                clearRainbowVolleyState(id);
                clearMobRangedState(id, entry.getValue().kind());
                if (session.getPhase() == GamePhase.RUNNING && session.discardRemainingZombie()) {
                    removed = true;
                }
                continue;
            }
            // 2026-12-20 task-25: self-heal a separated pair. If the squid ever
            // got dismounted while its carrier is still alive it would float in
            // place again ("lying flat"), so re-seat it on the carrier's head.
            if (chagluglu && entity instanceof org.bukkit.entity.Squid squid
                    && squid.getVehicle() == null) {
                final Entity carrier = chaglugluCarrierEntity(id);
                if (carrier instanceof Mob carrierMob) {
                    if (carrier instanceof Zombie carrierZombie) {
                        VanillaMobVariants.stripIllegalMount(carrierZombie);
                    }
                    carrierMob.addPassenger(squid);
                }
            }
            // Belt-and-braces every maintenance pass: never let a tracked
            // zombie keep a vanilla jockey mount (e.g. a chicken spawned by a
            // legacy entity / external plugin while it was already alive).
            if (entity instanceof Zombie trackedZombie) {
                VanillaMobVariants.stripIllegalMount(trackedZombie);
            }
            // 2026-12-23 user ruling: anger/attack and movement speed are
            // separate. Pig Zombies are always angry in every difficulty so
            // vanilla's target/melee goals run and they retaliate when shot
            // (no PigZombieAngerEvent suppression). The RIP-only half-health
            // special effect is a +0.05 BASE speed bump; the vanilla angry
            // modifier (minecraft:attacking +0.05) applies on its own.
            if (entry.getValue().kind() == ZombieKind.PIG_ZOMBIE
                    && entity instanceof PigZombie pig) {
                // Top up before the 400-tick anger timer expires so the pig
                // never loses vanilla's angry modifier (and our compensation
                // never sits alone) between 500 ms maintenance passes.
                if (pig.getAnger() < 200) {
                    pig.setAngry(true);
                }
                final boolean ripEnraged = DifficultyRules.pigZombieEnragesAtHalfHealth(
                        session.getDifficulty())
                        && pig.getHealth() <= pig.getMaxHealth() * 0.5;
                final AttributeInstance pigSpeed = pig.getAttribute(Attribute.MOVEMENT_SPEED);
                if (pigSpeed != null) {
                    final double base = pigZombieBaseSpeed.getOrDefault(
                            id, pigSpeed.getBaseValue());
                    final double targetBase = base
                            + (ripEnraged ? ZombieRoundStats.PIG_ZOMBIE_RIP_ENRAGE_BASE_SPEED_BONUS : 0.0);
                    if (Math.abs(pigSpeed.getBaseValue() - targetBase) > 1e-9) {
                        pigSpeed.setBaseValue(targetBase);
                    }
                    // 2026-12-23 user: non-RIP must NOT carry the +0.05 angry
                    // movement modifier. Anger is mandatory for attacking, so
                    // cancel vanilla's minecraft:attacking +0.05 with our own
                    // -0.05 ADD_VALUE modifier. Effective speed = CSV base in
                    // EZ/Normal and RIP above half; RIP <= 50% = CSV base + 0.05.
                    if (pigSpeed.getModifier(pigZombieSpeedCompensationKey) == null) {
                        pigSpeed.addTransientModifier(new AttributeModifier(
                                pigZombieSpeedCompensationKey,
                                -ZombieRoundStats.PIG_ZOMBIE_VANILLA_ANGRY_SPEED_MODIFIER,
                                AttributeModifier.Operation.ADD_NUMBER));
                    }
                }
            }
            // 2026-12-23 combined feedback: when a Magma Cube / Slime / Magma
            // Blob splits, moves or steps up and ends up inside a block, the
            // official server does NOT rescue or teleport it. Even if it
            // suffocates in the wall, it must stay where it is. The old
            // roof/stuck-in-block street relocation has therefore been removed;
            // spawn-time placement validation (not a mid-life teleport) and
            // the split bookkeeping above remain untouched.
            if (ZombieRoundStats.isFireImmune(entry.getValue().kind())) {
                // Task-36: Pig Zombie and ordinary Magma Blob (incl. fixed
                // Magma Cubes / chain children sharing kind MAGMA_BLOB) never
                // stay ignited. Clear any pre-existing/foreign fire ticks and
                // drop a stale burnUntil window even if a caller bypassed the
                // GameManager.applyBurn immunity override.
                burnUntil.remove(id);
                if (entity.getFireTicks() > 0) {
                    entity.setFireTicks(0);
                }
            } else {
                final long burnDeadline = burnUntil.getOrDefault(id, 0L);
                if (burnDeadline > 0L) {
                    if (now >= burnDeadline) {
                        burnUntil.remove(id);
                        if (entity.getFireTicks() > 0) {
                            entity.setFireTicks(0);
                        }
                    }
                } else if (entity.getFireTicks() > 0) {
                    // Legacy guard: only unconditionally clear fire when it was
                    // not applied by our Flamethrower (daylight/burning hazards).
                    entity.setFireTicks(0);
                }
            }
            // 2026-12-20 15:0x feedback + 15:1x clarification ("恶魂应当能够看向
            // 玩家"): a Ghast is a stationary, upside-down statue that DOES face
            // the nearest living player. Skip ALL window-breaking,
            // retargetToPlayer() and getPathfinder().moveTo() logic below so it
            // never moves, navigates or breaks boards; it keeps no mob target
            // (setTarget(null) at spawn). Its body yaw is turned every tick in
            // tickGhastVolleys() -> lookGhastAtPlayer() (this HUD-period loop
            // is too coarse for a smooth turn). Its only attack stays the
            // plugin's own triple volley (fireGhastFireball aims with an
            // eye -> target vector and never reads the entity rotation).
            if (entity instanceof org.bukkit.entity.Ghast) {
                continue;
            }
            // 2026-12-20 task-51: Blaze, Mega Blob and World Ender are
            // stationary like the Ghast above. Skip window breaking, target
            // selection, navigation and the cube walk driver; their damage
            // handling, HP/armour, growth/split hooks and the R101 wipe
            // warning (ticked at the top of maintainZombies) are unaffected.
            if (ZombieRoundStats.isStationaryKind(entry.getValue().kind())) {
                continue;
            }
            if (entity instanceof org.bukkit.entity.Squid squid
                    && (squid.getRemainingAir() < squid.getMaximumAir() || squid.hasGravity())) {
                // Chagluglu hovers on land (a squid floating at ~2m in the
                // original): keep its air full so a water mob cannot dry out
                // and die on its own, and keep gravity off so it stays afloat.
                squid.setRemainingAir(squid.getMaximumAir());
                squid.setGravity(false);
            }
            // M5: small blobs grow slowly (size 1→2→4→9, full Size 9 captured
            // 2026-12-20). Handled before the window-break cooldown so a blob
            // waiting on a board still grows.
            final Long cubeGrowAt = cubeNextGrowAt.get(id);
            if (cubeGrowAt != null && now >= cubeGrowAt) {
                growCube(entry.getValue(), entity, now);
            }
            // Task-39 UFO airdrop: clear the literal ufo_drop tag/PDC, restore
            // FALL_DAMAGE_MULTIPLIER and remove Slow Falling on landing. The
            // one-tick tickUfoDropStates() path normally wins the race; this
            // maintain pass is the 500 ms backup. Generic Slow Falling without
            // our tag is still cleared as before.
            final boolean ufoUnitLanded = entity.isOnGround()
                    || (entity.getVehicle() != null && entity.getVehicle().isOnGround());
            if (isUfoDropEntity(entity) && ufoUnitLanded) {
                clearUfoDropState(entity);
            } else if (entity.hasPotionEffect(PotionEffectType.SLOW_FALLING) && entity.isOnGround()) {
                entity.removePotionEffect(PotionEffectType.SLOW_FALLING);
            }
            // Hit-scan ranged volleys: Rainbow Zombie (3-bolt volley) and
            // Space Blaster / Mini Space Blaster (single high-damage bullet).
            // Independent of the window-break cooldown below, so they keep
            // firing while they wait on a board.
            maintainRangedVolley(entry.getValue(), entity, now);
            // 2026-12-22 user: Rainbow Zombie, Space Blaster / Mini Space
            // Blaster and Clown never melee-target. When one has a visible
            // participant inside its own ranged attack range, it holds its
            // ground and keeps shooting; otherwise the existing window /
            // chase lane below is allowed to move it closer. Vanilla target
            // acquisition is suppressed in handleEntityTarget and never set
            // here, so only the plugin's Pathfinder performs the chase.
            final ZombieKind engagementKind = entry.getValue().kind();
            if (entity instanceof org.bukkit.entity.Mob engagementMob
                    && RangedCombatRules.isRangedShooter(engagementKind)) {
                final Player shootTarget = nearestVolleyTarget(entity,
                        RangedCombatRules.attackRange(engagementKind));
                if (shootTarget != null) {
                    if (engagementMob.getTarget() != null) {
                        engagementMob.setTarget(null);
                    }
                    if (engagementMob.getPathfinder().hasPath()) {
                        engagementMob.getPathfinder().stopPathfinding();
                    }
                    continue;
                }
            }
            // 2026-12-20 15:5x "检查巨人 铁傀儡是否做好了索敌": the four Giant kinds
            // and the Iron Golem are street-only heavy chasers. They must never
            // break boards or walk to a window, so they skip the ENTIRE window
            // block below. Since 2026-12-23 Giants use the normal ground
            // PathNavigation again (Paper's Giant has no vanilla goals): issue
            // one ordinary path every 500 ms to the same nearest participant
            // that tickHeavyChasers looks at. No direct velocity is written.
            // Iron Golem keeps its vanilla nav lane here.
            final ZombieKind chaserKind = entry.getValue().kind();
            if (isGiantKind(chaserKind)) {
                if (entity instanceof org.bukkit.entity.Mob mob) {
                    if (mob.getTarget() != null) {
                        mob.setTarget(null);
                    }
                    final Player chase = nearestAlivePlayerWithin(entity.getLocation(), HEAVY_CHASE_RANGE);
                    if (chase == null) {
                        if (mob.getPathfinder().hasPath()) {
                            mob.getPathfinder().stopPathfinding();
                        }
                    } else if (now >= zombieNavNext.getOrDefault(id, 0L)) {
                        final double horizontalSq = horizontalDistanceSquared(
                                entity.getLocation(), chase.getLocation());
                        if (horizontalSq <= GIANT_STOP_DISTANCE * GIANT_STOP_DISTANCE) {
                            if (mob.getPathfinder().hasPath()) {
                                mob.getPathfinder().stopPathfinding();
                            }
                        } else {
                            // Normal block-aware ground path. If no route exists
                            // the navigator leaves us pathless; we never fall
                            // back to straight-line driving or teleporting.
                            mob.getPathfinder().moveTo(chase.getLocation(), 1.0);
                        }
                        zombieNavNext.put(id, now + 500L);
                    }
                }
                continue;
            }
            if (chaserKind == ZombieKind.IRON_GOLEM) {
                if (entity instanceof org.bukkit.entity.Mob mob) {
                    final Location chaseLoc = entity.getLocation();
                    final Player chase = nearestAlivePlayerWithin(chaseLoc, IRON_GOLEM_FOLLOW_RANGE);
                    if (chase == null) {
                        // Nobody inside the Golem's range: drop the target and hold.
                        if (mob.getTarget() != null) {
                            mob.setTarget(null);
                        }
                        if (now >= zombieNavNext.getOrDefault(id, 0L)) {
                            mob.getPathfinder().stopPathfinding();
                            zombieNavNext.put(id, now + 500L);
                        }
                    } else {
                        if (!chase.equals(mob.getTarget())) {
                            mob.setTarget(chase);
                        }
                        if (now >= zombieNavNext.getOrDefault(id, 0L)) {
                            mob.getPathfinder().moveTo(chase.getLocation(), 1.0);
                            zombieNavNext.put(id, now + 500L);
                        }
                    }
                }
                continue;
            }
            if (now < nextWindowBreak.getOrDefault(id, 0L)) {
                continue;
            }
            final Location zombieLoc = entity.getLocation();
            WindowRuntime nearest = null;
            double bestDistance = windowBreakRadius * windowBreakRadius;
            for (final WindowRuntime runtime : windowRuntimes.values()) {
                if (runtime.remainingIntact() == 0) {
                    continue;
                }
                final int index = runtime.nearestIntact(zombieLoc);
                if (index < 0) {
                    continue;
                }
                final BlockPos pos = runtime.positions.get(index);
                // 2026-12-20 NamuWiki rule, shared with the repair blocker
                // (MapRuntime.windowUnderAttack / WindowRepairRules): "can break
                // this window" = zombie NOT on the interior side and within
                // windowBreakRadius of an intact board. Interior zombies chase
                // players and no longer break (or block) the window.
                if (!WindowRepairRules.canBreakBoard(isInteriorSide(runtime, zombieLoc),
                        zombieLoc.getX(), zombieLoc.getY(), zombieLoc.getZ(), pos, windowBreakRadius)) {
                    continue;
                }
                final double distance = WindowRepairRules.distanceSqToBoard(
                        zombieLoc.getX(), zombieLoc.getY(), zombieLoc.getZ(), pos);
                if (distance <= bestDistance) {
                    bestDistance = distance;
                    nearest = runtime;
                }
            }
            if (nearest != null) {
                final int index = nearest.nearestIntact(entity.getLocation());
                if (index >= 0 && breakWindowBoardAt(nearest, index)) {
                    nextWindowBreak.put(id, now + windowBreakIntervalMillis);
                    removed = true;
                }
            } else if (entity instanceof org.bukkit.entity.Mob mob) {
                // 2026-12-22: Slime / MagmaCube kinds now use the ordinary
                // ground MoveControl + PathNavigation (see CubeGroundMovement),
                // so they take exactly the same window-approach / chase lane as
                // every other zombie. The shared board-breaking block above is
                // unchanged; tickSlimeWalking only performs their manual melee.
                // 2026-12-20 task-25: for Chagluglu the squid is only a rider —
                // the hidden zombie carrier is the entity that navigates and
                // targets (the squid's own getPathfinder().moveTo() is never
                // called: a squid's pathfinder only works in water). Everything
                // below is the same logic as for any other zombie, just applied
                // to the carrier and from the carrier's own feet position.
                final Mob navigator;
                final Location navLoc;
                if (chagluglu) {
                    final Entity carrierEntity = chaglugluCarrierEntity(id);
                    if (!(carrierEntity instanceof Mob carrierMob) || !carrierMob.isValid()
                            || carrierMob.isDead()) {
                        // Carrier just vanished; the invalid branch above settles
                        // the pair on the next pass. Never drive the squid itself.
                        continue;
                    }
                    navigator = carrierMob;
                    navLoc = carrierMob.getLocation();
                } else {
                    navigator = mob;
                    navLoc = entity.getLocation();
                }
                // Not touching an intact board right now. Decide by which side of
                // the nearest window the monster is on:
                //  * outside  -> walk to the nearest intact board to break it; once
                //               the window is fully broken, walk through the opening
                //               to the interior trigger (pathfinding only -- never
                //               teleport the monster into the doorway);
                //  * inside   -> hunt the nearest player.
                final WindowRuntime nearWin = nearestWindowTo(navLoc,
                        entry.getValue().kind() == ZombieKind.BLAZE
                                ? BLAZE_WINDOW_EXIT_SEARCH_RADIUS : 16.0);
                if (nearWin != null && !isInteriorSide(nearWin, navLoc)) {
                    if (now >= zombieNavNext.getOrDefault(id, 0L)) {
                        if (nearWin.remainingIntact() == 0) {
                            final Location inside = interiorWindowSpot(nearWin);
                            if (inside != null) {
                                navigator.getPathfinder().moveTo(inside, 1.0);
                                zombieNavNext.put(id, now + 500L);
                            }
                        } else {
                            final int idx = nearWin.nearestIntact(navLoc);
                            if (idx >= 0) {
                                final BlockPos bp = nearWin.positions.get(idx);
                                navigator.getPathfinder().moveTo(
                                        new Location(activeWorld, bp.centerX(), bp.y(), bp.centerZ()), 1.0);
                                zombieNavNext.put(id, now + 500L);
                            }
                        }
                    }
                } else {
                    retargetToPlayer(navigator, navLoc);
                    final Player chase = nearestAlivePlayer(navLoc);
                    if (chase != null && now >= zombieNavNext.getOrDefault(id, 0L)) {
                        navigator.getPathfinder().moveTo(chase.getLocation(), 1.0);
                        zombieNavNext.put(id, now + 500L);
                    }
                }
            }
        }
        if (removed && session != null && session.getPhase() == GamePhase.RUNNING && session.isRoundClear()) {
            onRoundCleared();
        }
    }

    /**
     * Keeps a melee monster's target on a live player instead of another mob.
     * Ranged shooters stay deliberately target-less: they only use the
     * plugin's Pathfinder for movement and their own ranged target helper for
     * attacks, so a mob target can never re-enable vanilla MeleeAttackGoal.
     */
    protected void retargetToPlayer(final Mob mob, final Location loc) {
        // Stationary kinds (task-51: Ghast / Blaze / Mega Blob / World Ender)
        // are never given a mob target. maintainZombies() already skips them
        // before this call; this guard keeps that invariant if the helper is
        // ever reused. (Ghast facing is done separately by lookGhastAtPlayer.)
        if (mob == null || mob instanceof org.bukkit.entity.Ghast) {
            return;
        }
        final TrackedZombie tracked = zombies.get(mob.getUniqueId());
        if (tracked != null && ZombieRoundStats.isStationaryKind(tracked.kind())) {
            return;
        }
        if (tracked != null && RangedCombatRules.isRangedShooter(tracked.kind())) {
            return;
        }
        final Entity current = mob.getTarget();
        if (!(current instanceof Player player) || !player.isOnline() || player.isDead()) {
            final Player next = nearestAlivePlayer(loc);
            if (next != null) {
                mob.setTarget(next);
            }
        }
    }

    // ------------------------- Giant / Iron Golem street chasers (2026-12-20 15:5x)

    /** Squared horizontal (XZ) centre distance between two locations in the same world. */
    private static double horizontalDistanceSquared(final Location a, final Location b) {
        final double dx = a.getX() - b.getX();
        final double dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    /**
     * Nearest living, not-downed participant within {@code maxDistance} blocks
     * of {@code from}, or null. {@link #nearestAlivePlayer(Location)} has no
     * distance cap; the heavy chasers use this 64-block aggro range instead
     * (see {@link #HEAVY_CHASE_RANGE}).
     */
    private Player nearestAlivePlayerWithin(final Location from, final double maxDistance) {
        final Player nearest = nearestAlivePlayer(from);
        if (nearest == null) {
            return null;
        }
        return nearest.getLocation().distanceSquared(from) <= maxDistance * maxDistance ? nearest : null;
    }

    /**
     * Iron Golem target acquisition with the 2026-12-21 y-axis limit
     * ({@link #IRON_GOLEM_TARGET_MAX_Y_DELTA}): the nearest living, not-downed
     * participant inside the Recognition range (16.0, 3-D centre distance)
     * whose {@code |Δy|} against the golem is within the vertical band, or
     * {@code null} when nobody qualifies (the caller then clears the target and
     * stops pathfinding — the existing hold-position path). Uses
     * {@link HeavyMobRules#ironGolemCanTargetPlayer(double, double, double, double, double)}.
     */
    private Player nearestIronGolemTarget(final Location from) {
        if (session == null || from == null || from.getWorld() == null) {
            return null;
        }
        Player best = null;
        double bestDistanceSq = Double.MAX_VALUE;
        for (final GamePlayer gp : session.getPlayers()) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.isDead()
                    || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)
                    || player.getWorld() != from.getWorld()) {
                continue;
            }
            final Location loc = player.getLocation();
            final double dx = loc.getX() - from.getX();
            final double dy = loc.getY() - from.getY();
            final double dz = loc.getZ() - from.getZ();
            if (!HeavyMobRules.ironGolemCanTargetPlayer(dx, dy, dz,
                    IRON_GOLEM_FOLLOW_RANGE, IRON_GOLEM_TARGET_MAX_Y_DELTA)) {
                continue;
            }
            final double distanceSq = dx * dx + dy * dy + dz * dz;
            if (distanceSq < bestDistanceSq) {
                bestDistanceSq = distanceSq;
                best = player;
            }
        }
        return best;
    }

    /**
     * 1-tick driver for the street-only heavy melee chasers: the four Giant
     * kinds (GIANT / GIANT_IRON / GIANT_DIAMOND / RAINBOW_GIANT) and IRON_GOLEM.
     *
     * <p>2026-12-20 15:5x user feedback "检查巨人 铁傀儡是否做好了索敌". Both
     * families are spawned on the street, never at a window, and hunt the
     * nearest living participant inside {@link #HEAVY_CHASE_RANGE}. Giant
     * movement is normal ground PathNavigation issued from maintainZombies()
     * (2026-12-23 user: restore pathfinding; no wall-ignoring direct drive);
     * this 1-tick pass still owns looking at the player's eyes/head (not legs),
     * stopping an in-progress path at the melee stop distance, and manual
     * melee. Slimes/Magma Cubes are in their own team and do not collide with
     * Giants; walls, floors, blocks and players still collide normally. Iron
     * Golem keeps its vanilla pathfinding lane from maintainZombies().</p>
     *
     * <ul>
     *   <li><b>Iron Golem</b> — task-22: vanilla chase AI is kept (Follow Range
     *       16.0), but the hit itself is manual so the authoritative numbers
     *       apply exactly: 2.2-block reach, 1.5 s cooldown, damage
     *       {@code max(1.0, Strength/100)} = 1.0–2.0 HP from the
     *       user-authoritative 18-row per-round / per-wave carry-forward table
     *       (2026-12-21 18:30)
     *       ({@link StrengthRules#ironGolemMeleeDamage(int, int, int)}) and
     *       knockback Vy 0.8 / Vxz 0.4 blocks/tick. The {@code ATTACK_DAMAGE}
     *       attribute stays 0.0 (xAlign Attack Power 0.0), so the vanilla
     *       MeleeAttackGoal cannot duplicate the hit. The target is forced here
     *       every tick because the vanilla
     *       {@code NearestAttackableTargetGoal<Mob>} would otherwise switch the
     *       target to a nearby hostile mob.</li>
     *   <li><b>Giant</b> — no vanilla target, but ground PathNavigation is
     *       active again (Paper's Giant registers no goals). The navigator
     *       follows walkable nodes around walls and other blocks; there is no
     *       straight-line velocity override and no teleport fallback when no
     *       path exists. Only collision with the separate slime/Magma Cube
     *       team is removed via {@link ZombieCollisionTeams}; normal gravity
     *       and block collision always apply. The Giant's own vanilla
     *       MOVEMENT_SPEED attribute (0.5) is not inherited from the zombie
     *       staircase. Its look yaw/pitch is set toward the player's
     *       eye/head location every tick — never the feet/legs. Inside
     *       {@link #GIANT_ATTACK_RANGE}
     *       (horizontal centre distance, 4.5 blocks) it lands a manual hit for
     *       {@link ZombieRoundStats#GIANT_MELEE_DAMAGE} (18.0 = 50.0 base
     *       Attack Power − 8 × 4.0 Weakness) once per
     *       {@link #GIANT_ATTACK_COOLDOWN_MILLIS} on <b>every</b> surviving
     *       participant in range whose chest-to-eye ray is unobstructed
     *       (task-38 multi-target; candidates filtered by the pure
     *       {@link HeavyMobRules#giantMeleeTargets}) through
     *       {@code victim.damage(damage, giant)} — the normal player damage
     *       path (armour, knock-down in {@code GameManager.handleEntityDamage},
     *       killer name from the tracked Giant kind). A downed / dead /
     *       spectator / other-world player is never hit, and a wall blocks only
     *       the players behind it.</li>
     * </ul>
     *
     * <p>No player inside range: the target is dropped and the Giant's path is
     * stopped / Golem stops pathing (stays where it is). Never touches Ghast,
     * Chagluglu, cube mobs or ordinary zombies.</p>
     */
    protected void tickHeavyChasers() {
        if (session == null || cleaningUp || session.getPhase() != GamePhase.RUNNING
                || zombies.isEmpty()) {
            return;
        }
        final long now = System.currentTimeMillis();
        // Task-38: snapshot the tracked values. A Giant's multi-target melee
        // sweep can down the last surviving player, which synchronously flips
        // the session to GAME_OVER and calls clearZombies() (zombies.clear());
        // iterating the live map here would throw ConcurrentModificationException.
        for (final TrackedZombie tracked : new ArrayList<>(zombies.values())) {
            if (session == null || session.getPhase() != GamePhase.RUNNING) {
                break;
            }
            final ZombieKind kind = tracked.kind();
            final boolean giant = isGiantKind(kind);
            if (!giant && kind != ZombieKind.IRON_GOLEM) {
                continue;
            }
            final LivingEntity entity = tracked.entity();
            if (!(entity instanceof org.bukkit.entity.Mob mob)
                    || entity.isDead() || !entity.isValid()) {
                continue;
            }
            final Location from = entity.getLocation();
            // Task-22: Iron Golem Follow Range is the authoritative 16.0 (the
            // Giants keep the 64-block heavy chase range). 2026-12-21 21:xx
            // user: the Iron Golem's acquisition also has a vertical (y) band
            // — never lock onto players on another floor / above the ceiling.
            final Player target = giant
                    ? nearestAlivePlayerWithin(from, HEAVY_CHASE_RANGE)
                    : nearestIronGolemTarget(from);
            if (target == null) {
                // No living participant within HEAVY_CHASE_RANGE: drop the
                // target and cancel any path. No manual velocity is written.
                if (mob.getTarget() != null) {
                    mob.setTarget(null);
                }
                if (mob.getPathfinder().hasPath()) {
                    mob.getPathfinder().stopPathfinding();
                }
                continue;
            }
            if (!giant) {
                // Force the nearest living player every tick. The Iron Golem's vanilla
                // targetSelector (NearestAttackableTargetGoal<Mob>) otherwise picks a
                // nearby zombie, and a downed player is a spectator that the plain
                // "is the current target an online player" check would keep.
                if (!target.equals(mob.getTarget())) {
                    mob.setTarget(target);
                }
                // ---- Task-22 Iron Golem manual melee ----
                // Vanilla chase movement stays enabled (MeleeAttackGoal /
                // MoveTowardsTargetGoal); the hit itself is manual so the real
                // 2.2-block reach, 1.5 s cooldown, max(1.0, Strength/100) damage
                // and the authoritative Vy 0.8 / Vxz 0.4 knockback apply exactly.
                // The damage uses the spawn wave context captured in
                // spawnWaveContext and the user-authoritative 18-row
                // carry-forward table (2026-12-21 18:30) via
                // StrengthRules.ironGolemMeleeDamage; without a context the
                // lookup falls back to Wave 1.
                if (!entity.isOnGround()) {
                    continue;
                }
                final double horizontalSq = horizontalDistanceSquared(from, target.getLocation());
                if (horizontalSq > IRON_GOLEM_ATTACK_RANGE * IRON_GOLEM_ATTACK_RANGE) {
                    continue;
                }
                if (!giantMeleeLineOfSight(entity, target)) {
                    continue;
                }
                final long next = giantNextAttackAt.getOrDefault(entity.getUniqueId(), 0L);
                if (now < next) {
                    continue;
                }
                final WaveContext context = spawnWaveContext.get(entity.getUniqueId());
                final double damage = StrengthRules.ironGolemMeleeDamage(
                        session.getRound(),
                        context == null ? -1 : context.waveIndex(),
                        context == null ? -1 : context.waveAtSeconds());
                giantNextAttackAt.put(entity.getUniqueId(),
                        now + IRON_GOLEM_ATTACK_COOLDOWN_MILLIS);
                target.damage(damage, entity);
                if (session != null && session.getPhase() == GamePhase.RUNNING
                        && target.isOnline() && !target.isDead()
                        && target.getGameMode() != GameMode.SPECTATOR && target.getGameMode() != GameMode.CREATIVE
                        && target.getWorld() == entity.getWorld()) {
                    final HeavyMobRules.Velocity pushed = HeavyMobRules.ironGolemKnockbackVelocity(
                            target.getX() - from.getX(), target.getZ() - from.getZ());
                    if (pushed.y() != 0.0) {
                        target.setVelocity(new Vector(pushed.x(), pushed.y(), pushed.z()));
                    }
                }
                continue;
            }
            // ---- Giant: plugin-owned target/melee, normal ground navigation ----
            // Keep the vanilla target unset (the plugin chooses whom to chase
            // and hit). Do NOT clear the PathNavigation here: maintainZombies
            // issues an ordinary block-aware path twice a second.
            if (mob.getTarget() != null) {
                mob.setTarget(null);
            }
            // Look at the player's eyes/head, never the feet/legs. Applied
            // every tick (even while standing still) so the Giant keeps facing
            // the participant it hunts.
            final Location eye = entity.getEyeLocation();
            final Location lookTarget = target.getEyeLocation();
            final HeavyMobRules.GiantLookAngles lookAngles = HeavyMobRules.giantLookAngles(
                    lookTarget.getX() - eye.getX(),
                    lookTarget.getY() - eye.getY(),
                    lookTarget.getZ() - eye.getZ());
            entity.setRotation(lookAngles.yaw(), lookAngles.pitch());
            // Once inside the melee stop distance do not let an old path keep
            // pushing the Giant into the player; the next maintainZombies pass
            // also sees the distance and issues no replacement path. Outside
            // that distance PathNavigation/MoveControl owns all movement.
            final double horizontalSq = horizontalDistanceSquared(from, target.getLocation());
            if (horizontalSq <= GIANT_STOP_DISTANCE * GIANT_STOP_DISTANCE
                    && mob.getPathfinder().hasPath()) {
                mob.getPathfinder().stopPathfinding();
            }
            // ---- Giant: manual melee (vanilla Giant has no attack goal) ----
            // Task-38: multi-target sweep. Every surviving participant inside
            // GIANT_ATTACK_RANGE whose chest->eye ray is unobstructed takes the
            // same 18.0 hit once per swing (the old code damaged only the
            // nearest player). The candidate inputs are gathered up-front and
            // filtered by the pure HeavyMobRules.giantMeleeTargets(...) table.
            // Cooldown check before the per-player ray traces: a Giant that is
            // still cooling down does no candidate work (same outcome as the
            // old order, where the checks only preceded the cooldown gate).
            if (!entity.isOnGround()) {
                continue;
            }
            final long next = giantNextAttackAt.getOrDefault(entity.getUniqueId(), 0L);
            if (now < next) {
                continue;
            }
            final List<HeavyMobRules.GiantMeleeCandidate> candidates = new ArrayList<>();
            final List<Player> candidatePlayers = new ArrayList<>();
            for (final GamePlayer gp : session.getPlayers()) {
                final Player candidate = Bukkit.getPlayer(gp.getUuid());
                if (candidate == null) {
                    continue;
                }
                final boolean alive = !gp.isDowned() && !candidate.isDead() && candidate.isOnline()
                        && candidate.getGameMode() != GameMode.SPECTATOR && candidate.getGameMode() != GameMode.CREATIVE
                        && candidate.getWorld() == entity.getWorld();
                final double dx = candidate.getX() - from.getX();
                final double dz = candidate.getZ() - from.getZ();
                final boolean lineOfSight = alive
                        && HeavyMobRules.withinGiantMeleeRange(dx, dz, GIANT_ATTACK_RANGE)
                        && giantMeleeLineOfSight(entity, candidate);
                candidates.add(new HeavyMobRules.GiantMeleeCandidate(candidatePlayers.size(),
                        dx, dz, alive, lineOfSight));
                candidatePlayers.add(candidate);
            }
            final List<Integer> hitIndexes = HeavyMobRules.giantMeleeTargets(GIANT_ATTACK_RANGE, candidates);
            if (hitIndexes.isEmpty()) {
                continue;
            }
            giantNextAttackAt.put(entity.getUniqueId(), now + GIANT_ATTACK_COOLDOWN_MILLIS);
            // xAlign: base Attack 50.0 with Weakness 8 -> effective 18.0
            // (Weakness is a status level, not flat damage; raw 50 would
            // one-shot players). Each eligible player is damaged once; the
            // list is a snapshot because a hit can down a player, flip the
            // session to GAME_OVER and clear the session state synchronously.
            final GameSession sweepSession = session;
            for (final int hitIndex : hitIndexes) {
                if (session == null || session != sweepSession
                        || session.getPhase() != GamePhase.RUNNING) {
                    break;
                }
                final Player victim = candidatePlayers.get(hitIndex);
                final GamePlayer victimGp = sweepSession.getPlayer(victim.getUniqueId());
                // Re-check the victim after earlier hits in this same swing.
                if (victimGp == null || victimGp.isDowned() || victim.isDead() || !victim.isOnline()
                        || victim.getGameMode() == GameMode.SPECTATOR || victim.getGameMode() == GameMode.CREATIVE
                        || victim.getWorld() != entity.getWorld()) {
                    continue;
                }
                victim.damage(ZombieRoundStats.GIANT_MELEE_DAMAGE, entity);
            }
        }
        giantNextAttackAt.keySet().removeIf(id -> !zombies.containsKey(id));
    }

    /**
     * Line of sight for a Giant's manual melee: a block ray from the Giant's
     * chest ({@link #GIANT_LOS_ORIGIN_HEIGHT} blocks above its feet) to the
     * target's eyes. The vanilla eye-to-eye
     * {@link LivingEntity#hasLineOfSight(Entity)} starts ~8.7 blocks up for a
     * Giant and would let it hit over low walls, so the chest ray is used.
     */
    private static boolean giantMeleeLineOfSight(final LivingEntity giant, final Player target) {
        if (giant.getWorld() != target.getWorld()) {
            return false;
        }
        final Location origin = giant.getLocation().add(0.0, GIANT_LOS_ORIGIN_HEIGHT, 0.0);
        final Vector direction = target.getEyeLocation().toVector().subtract(origin.toVector());
        final double distance = direction.length();
        if (distance < 1.0E-4) {
            return true;
        }
        final RayTraceResult hit = giant.getWorld().rayTraceBlocks(origin,
                direction.multiply(1.0 / distance), distance, org.bukkit.FluidCollisionMode.NEVER, true);
        return hit == null
                || hit.getHitPosition().distanceSquared(origin.toVector()) >= distance * distance - 1.0E-4;
    }

    /**
     * True while {@code where} is on the exterior side of any known window
     * within the generous 64-block exit search radius. A Blaze is held in its
     * board-breaking/walk-out phase until it has genuinely crossed into the
     * building; once inside (or in a debug arena with no window nearby) its
     * normal target, chase and fire behaviour runs.
     */
    private boolean isOutsideWindow(final Location where) {
        if (where == null) {
            return false;
        }
        final WindowRuntime window = nearestWindowTo(where, BLAZE_WINDOW_EXIT_SEARCH_RADIUS);
        return window != null && !isInteriorSide(window, where);
    }

    /**
     * 2026-12-20 15:5x: keeps the heavy chasers' target on a player. A tracked
     * Giant never holds any vanilla target (plugin-owned target/melee), and an
     * Iron Golem may not acquire a non-player target; the 1-tick
     * {@link #tickHeavyChasers()} task finds the nearest participant itself and
     * sets the Iron Golem target. Without this the Iron Golem's vanilla
     * {@code NearestAttackableTargetGoal<Mob>}
     * (randomInterval 5, FOLLOW_RANGE 16) picks a nearby hostile mob and
     * {@code MeleeAttackGoal} briefly chases that mob instead of the player.
     * Stationary kinds (task-51: Ghast / Blaze / Mega Blob / World Ender) also
     * cancel non-null target acquisitions, so no vanilla goal can give them a
     * target after spawn. Rainbow Zombie, Space Blaster / Mini Space Blaster
     * and Clown also cancel every non-null target acquisition (2026-12-22):
     * their movement is plugin-driven via Pathfinder, so vanilla
     * MeleeAttackGoal and target goals must never start. Other zombies,
     * target=null (forget) and target=Player events are untouched.
     */
    public void handleEntityTarget(final EntityTargetEvent event) {
        if (session == null || cleaningUp || event == null) {
            return;
        }
        final TrackedZombie tracked = zombies.get(event.getEntity().getUniqueId());
        if (tracked == null) {
            return;
        }
        final ZombieKind kind = tracked.kind();
        if (ZombieRoundStats.isStationaryKind(kind)) {
            if (event.getTarget() != null) {
                event.setCancelled(true);
            }
            return;
        }
        if (RangedCombatRules.isRangedShooter(kind)) {
            if (event.getTarget() != null) {
                event.setCancelled(true);
            }
            return;
        }
        if (kind == ZombieKind.BLAZE && isOutsideWindow(event.getEntity().getLocation())) {
            // While still outside an intact/broken window, a Blaze may only
            // finish breaking the board and walk out. No target/attack until
            // it is on the interior side.
            if (event.getTarget() != null) {
                event.setCancelled(true);
            }
            return;
        }
        if (isGiantKind(kind)) {
            // Giants use normal PathNavigation but never hold a vanilla mob
            // target. tickHeavyChasers finds the nearest participant itself;
            // target=null (forget) stays allowed so that clearing always works.
            if (event.getTarget() != null) {
                event.setCancelled(true);
            }
            return;
        }
        if (kind != ZombieKind.IRON_GOLEM) {
            return;
        }
        final Entity target = event.getTarget();
        if (target != null && !(target instanceof Player)) {
            event.setCancelled(true);
        }
    }

    /**
     * 2026-12-22 user: remove all vanilla special zombie variants. This event
     * bridge blocks the vanilla spawn reasons that create them while a game
     * world is active: JOCKEY / MOUNT (the chicken a baby zombie mounts) and
     * REINFORCEMENTS (a damaged zombie summoning another zombie). Our own
     * monsters are all spawned with SpawnReason.CUSTOM and are not affected.
     */
    public void handleCreatureSpawn(final CreatureSpawnEvent event) {
        if (event == null || activeWorld == null || event.getLocation() == null
                || event.getLocation().getWorld() != activeWorld) {
            return;
        }
        final CreatureSpawnEvent.SpawnReason reason = event.getSpawnReason();
        final boolean jockeyChicken = event.getEntity() instanceof Chicken chicken
                && chicken.isChickenJockey();
        if (reason == CreatureSpawnEvent.SpawnReason.JOCKEY
                || reason == CreatureSpawnEvent.SpawnReason.REINFORCEMENTS
                || (reason == CreatureSpawnEvent.SpawnReason.MOUNT && jockeyChicken)) {
            event.setCancelled(true);
            plugin.getLogger().fine("[variants] blocked vanilla spawn "
                    + event.getEntityType() + " reason=" + reason);
        }
    }

    /**
     * A zombie must never end up riding a chicken (including an already
     * existing chicken picked by vanilla's jockey logic). Cancelling the mount
     * event is the second layer behind never calling finalizeSpawn.
     */
    public void handleEntityMount(final EntityMountEvent event) {
        if (event == null || activeWorld == null) {
            return;
        }
        final Entity mount = event.getMount();
        if (mount == null || mount.getWorld() != activeWorld) {
            return;
        }
        if (mount instanceof Chicken chicken
                && (chicken.isChickenJockey() || event.getEntity() instanceof Zombie)) {
            event.setCancelled(true);
        }
    }

    /**
     * Keeps the plugin's intended monster bodies: a ZOMBIE must not convert
     * into Drowned while in water and a Skeleton must not turn into a Stray.
     * Those transformations are vanilla special variants not present in the
     * round table.
     */
    public void handleEntityTransform(final EntityTransformEvent event) {
        if (event == null || activeWorld == null) {
            return;
        }
        final Entity entity = event.getEntity();
        if (entity == null || entity.getWorld() != activeWorld) {
            return;
        }
        final EntityTransformEvent.TransformReason reason = event.getTransformReason();
        if ((entity instanceof Zombie && reason == EntityTransformEvent.TransformReason.DROWNED)
                || (entity instanceof AbstractSkeleton
                        && reason == EntityTransformEvent.TransformReason.FROZEN)) {
            event.setCancelled(true);
        }
    }

    /**
     * 2026-12-21 20:4x user: "限制da bomb和the old one的跳跃能力". Both are baby
     * zombie bodies (see {@code ZombieAppearance}) whose vanilla pathfinder
     * hops up 1-block ledges while chasing. Paper fires
     * {@code EntityJumpEvent} right before {@code jumpFromGround()}; cancelling
     * it for a tracked Da Bomb / The Old One removes their jump ability while
     * keeping their normal walking, targeting, melee and all other zombie
     * behaviour untouched.
     *
     * <p><b>2026-12-22 follow-up ("史莱姆/岩浆怪移动上台阶时会瞬移 而正确的应当为
     * 僵尸正常走路那样走上去"):</b> cube kinds are handled here too, but not by
     * freezing them. The first rewrite set STEP_HEIGHT 1.0, so vanilla
     * {@code Entity#collide} auto-stepped a full block in one tick (the
     * teleport). Cubes now keep the zombie step height 0.6 and the ordinary
     * ground MoveControl asks for a jump at a one-block ledge — the same
     * trigger a zombie uses. We cancel the cube's own {@code jumpFromGround}
     * (MagmaCube would add 0.1×Size to the jump power and rocket away) and
     * apply the flat zombie jump velocity ({@link CubeGroundRules#STEP_UP_JUMP_POWER})
     * instead, so Slime and MagmaCube rise over several ticks and land on the
     * step exactly like a walking zombie. Flat ground never fires this event:
     * cubes still never hop-walk. The cube rule also covers untracked cube
     * bodies (e.g. the {@code /zombies debug cubeprobe} entities outside a
     * session), so every Slime / MagmaCube uses the zombie step-up hop.</p>
     */
    public void handleEntityJump(final com.destroystokyo.paper.event.entity.EntityJumpEvent event) {
        if (event == null) {
            return;
        }
        final LivingEntity jumper = event.getEntity();
        if (jumper == null) {
            return;
        }
        final TrackedZombie tracked = session != null && !cleaningUp
                ? zombies.get(jumper.getUniqueId()) : null;
        if (tracked != null) {
            if (tracked.kind() == ZombieKind.DA_BOMB || tracked.kind() == ZombieKind.THE_OLD_ONE) {
                event.setCancelled(true);
                return;
            }
            if (!CubeGroundRules.isCubeKind(tracked.kind())) {
                return;
            }
        } else if (!CubeMobCompat.isCube(jumper)) {
            return;
        }
        // Slime / MagmaCube: suppress the cube's own jumpFromGround (MagmaCube
        // scales it by Size: 0.42 + 0.1×Size) and give the zombie's flat
        // step-up hop in the same tick instead. Tracked or not (probes too).
        event.setCancelled(true);
        CubeGroundMovement.applyZombieStepJump(jumper);
    }

    protected void clearZombies() {
        cancelGiantWarnings();
        cancelMobRangedAttacks();
        clearUfoRoundState();
        // 2026-12-20 endgame G-01: cancel any pending R101 wipe and forget the boss.
        resetWorldEnderState();
        // 2026-12-20 gap G-05: forget all Ghast volley schedules and remove any
        // of our tagged fireballs still in flight so nothing can hurt a player
        // or explode after the round / session (or game over) ended.
        ghastVolleys.clear();
        final List<TrackedZombie> snapshot = new ArrayList<>(zombies.values());
        zombies.clear();
        nextWindowBreak.clear();
        burnUntil.clear();
        internalDamageVictims.clear();
        pendingArmorBypass.clear();
        zombieNavNext.clear();
        giantNextAttackAt.clear();
        pigZombieBaseSpeed.clear();
        spawnWaveContext.clear();
        cubeNextGrowAt.clear();
        cubeGrowAttempts.clear();
        megaChainCubes.clear();
        fixedMagmaCubes.clear();
        chainLineageRoot.clear();
        chainLineageSpawned.clear();
        specialMobNextAt.clear();
        deathKillerNames.clear();
        // Task-52: removed zombies can no longer drop their scheduled power-up;
        // forget every pending designation / bound carrier of the round.
        m4Runtime.onZombiesClearedPowerUps();
        // 2026-12-20 task-25: the hidden Chagluglu carrier zombies are not in
        // `zombies`; remove every pair (even one whose squid already vanished)
        // and forget the mapping before the tracked entities are removed.
        removeAllChaglugluCarriers();
        for (final TrackedZombie tracked : snapshot) {
            if (tracked.entity().isValid()) {
                releaseFloatingNameTag(tracked.entity());
                tracked.entity().remove();
            }
        }
        ZombieCollisionTeams.clearAll();
        // Safety net for a zombie that was spawned but failed before it was
        // registered in `zombies` (or survived a chunk boundary): sweep loaded
        // entities carrying this session's PDC tag.
        if (activeWorld != null && session != null) {
            final String sessionId = session.getId().toString();
            for (final Entity entity : activeWorld.getEntities()) {
                if (entity instanceof LivingEntity living
                        && (sessionId.equals(living.getPersistentDataContainer()
                        .get(zombieKey, PersistentDataType.STRING))
                        // 2026-12-20 task-25: orphaned Chagluglu carriers carry
                        // their own PDC marker (value = squid UUID).
                        || living.getPersistentDataContainer().has(
                                chaglugluCarrierKey, PersistentDataType.STRING))) {
                    releaseFloatingNameTag(living);
                    living.remove();
                }
            }
        }
        // Any vanilla jockey chicken left behind by a zombie that died during
        // this round/session must not survive the round cleanup either.
        if (activeWorld != null) {
            VanillaMobVariants.removeJockeyChickens(activeWorld);
        }
    }

    /** Legacy overload without an attributed killer: uses "Unknown". */
    protected void downPlayer(final Player player) {
        downPlayer(player, "Unknown");
    }

    /**
     * Marks a participant downed: spectator + lying corpse + 25 s revive window.
     * {@code killerName} is the display name shown in the original
     * {@code <player> was knocked down by <killer> in <Area>!} broadcast
     * (tracked zombie kind name, other entity name, or "Unknown"). The
     * broadcast and the personal 25 s lines are sent by
     * {@link io.github.zombiesaa.components.ReviveService#onDown(Player, GamePlayer, String)}.
     */
    protected void downPlayer(final Player player, final String killerName) {
        if (session == null || cleaningUp) {
            return;
        }
        // Task-35: vanilla burning from a Blaze ground-fire patch has no
        // damaging entity, so its knock-down would otherwise read "Unknown".
        // While that fire tick is in effect (or the player is still at the
        // burning patch edge), attribute such an unattributed down to Blaze.
        String attributedKiller = killerName;
        if ((attributedKiller == null || "Unknown".equals(attributedKiller)) && player != null) {
            final Long burnUntil = blazeBurnAttributedUntil.get(player.getUniqueId());
            final boolean recentBlazeBurn = burnUntil != null
                    && System.currentTimeMillis() <= burnUntil;
            if (recentBlazeBurn || (player.getFireTicks() > 0
                    && blazeGroundFireKillerNear(player) != null)) {
                attributedKiller = ZombieKind.BLAZE.displayName();
            }
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null || gp.isDowned()) {
            return;
        }
        final GameSession.DownResult result = session.markPlayerDowned(player.getUniqueId());
        if (!result.justDowned()) {
            return;
        }
        player.setHealth(1.0);
        player.setFireTicks(0);
        // 2026-12-19 feedback ("死了表现应该为横躺的尸体 还原它"): hide the real
        // player in spectator and let ReviveService spawn a lying Mannequin
        // corpse (player skin + armor) at the death spot instead.
        player.setGameMode(GameMode.SPECTATOR);
        m4Runtime.onDown(player, gp, attributedKiller);
        final String downLang = LocalizedText.lang(player);
        player.showTitle(Title.title(
                Component.text(TextLang.pick(downLang, "REVIVE", "等待救援"), NamedTextColor.RED),
                Component.text(TextLang.pick(downLang,
                        "Waiting for your team...", "等待队友救援……"), NamedTextColor.GRAY),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(1), Duration.ofMillis(300))));
        // 2026-12-20 chat restore: ReviveService.onDown sends the original
        // "<player> was knocked down by <killer> in <Area>!" broadcast and the
        // 25 s personal lines; the old "X is down!" line is gone. The REVIVE
        // title itself is kept as before.
        if (result.allDown()) {
            handleGameOverAfterState(false);
        } else {
            updateHud();
        }
    }

    /**
     * Registers a living entity's name tag as hidden on the main board and on
     * every online player's active (per-player HUD) scoreboard. Only the Ghast
     * needs this: its Dinnerbone custom name is kept solely for the vanilla
     * upside-down renderer. See {@link HiddenNameTagTeams} for the full why.
     */
    private static void hideFloatingNameTag(final LivingEntity entity) {
        HiddenNameTagTeams.hide(entity);
    }

    /** Releases the hidden-name-tag team entry when an entity dies or is cleared. */
    private static void releaseFloatingNameTag(final Entity entity) {
        HiddenNameTagTeams.release(entity);
    }

    /**
     * Display name used as the "killer" in the knocked-down chat line.
     * 2026-12-22: mobs no longer carry a custom name; attribution comes from
     * their scoreboard tags first (see {@link ZombieTags}). A split Earthworm
     * carries {@code zombiesaa_name_worm_zombie}, so it keeps "Worm Zombie"
     * here and "蠕虫僵尸" after ReviveService localisation. The tracked-kind
     * fallback uses the same mapping for untagged test / legacy entities; the
     * carrier and Ghast checks remain as belt-and-braces.
     */
    protected String killerDisplayName(final Entity entity) {
        if (entity == null) {
            return "Unknown";
        }
        final String override = deathKillerNames.get(entity.getUniqueId());
        if (override != null) {
            return override;
        }
        final ZombieKind taggedDisplayKind = ZombieTags.displayKindFromTags(entity.getScoreboardTags());
        if (taggedDisplayKind != null) {
            return taggedDisplayKind.displayName();
        }
        final TrackedZombie tracked = zombies.get(entity.getUniqueId());
        if (tracked != null) {
            return ZombieTags.attributionKind(tracked.kind()).displayName();
        }
        // 2026-12-20 task-25: the hidden Chagluglu carrier zombie is not tracked;
        // when its melee knocks a player down the kill must still be attributed
        // to "Chagluglu" rather than the vanilla entity name "Zombie".
        if (isChaglugluCarrier(entity)) {
            return ZombieKind.CHAGLUGLU.displayName();
        }
        // Ghast keeps the Dinnerbone custom name for the vanilla upside-down
        // renderer (hidden by a scoreboard team), so its plain entity name is
        // never used as a killer name. Fireballs whose shooter is already gone
        // still attribute to "Ghast" through this fallback.
        if (entity instanceof org.bukkit.entity.Ghast) {
            return ZombieKind.GHAST.displayName();
        }
        final String name = entity.getName();
        return name == null || name.isBlank() ? "Unknown" : name;
    }

    // ----------------------------------------------------------- zombie death

    /** Called at MONITOR priority for living entity deaths. */
    public void handleEntityDeath(final EntityDeathEvent event) {
        if (session == null || cleaningUp) {
            return;
        }
        final UUID entityId = event.getEntity().getUniqueId();
        releaseFloatingNameTag(event.getEntity());
        ZombieCollisionTeams.leave(event.getEntity());
        final TrackedZombie tracked = zombies.remove(entityId);
        if (tracked == null) {
            // 2026-12-20 task-25: hidden Chagluglu carrier zombies are not in
            // `zombies`. If a carrier dies (void, /kill, ...) its squid must not
            // be left behind: settle the tracked squid through its normal death
            // flow (see handleChaglugluCarrierDeath).
            handleChaglugluCarrierDeath(event.getEntity());
            return;
        }
        // 2026-12-20 task-25: a tracked Chagluglu squid died -> remove its
        // hidden carrier zombie together with it.
        removeChaglugluCarrier(entityId);
        nextWindowBreak.remove(entityId);
        burnUntil.remove(entityId);
        giantNextAttackAt.remove(entityId);
        pigZombieBaseSpeed.remove(entityId);
        spawnWaveContext.remove(entityId);
        cubeNextGrowAt.remove(entityId);
        cubeGrowAttempts.remove(entityId);
        // Keep chainLineageRoot until splitCubeOnDeath: removing it here made
        // every chain child its own lineage root and reset the 126-child budget
        // (the giant-cube infinite multiplication report).
        fixedMagmaCubes.remove(entityId);
        clearRainbowVolleyState(entityId);
        clearMobRangedState(entityId, tracked.kind());
        clearUfoDropState(event.getEntity());
        event.getDrops().clear();
        event.setDroppedExp(0);
        if (session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Player killer = event.getEntity().getKiller();
        if (killer != null && session.getPlayer(killer.getUniqueId()) != null) {
            // Original AA pays gold for damage dealt (one hit-gold award per
            // projectile/pellet in fireShot, or per knife hit). The kill itself
            // only records the kill and decrements the remaining counter here;
            // it must not pay the old M2 +10 G kill bonus on top.
            session.recordZombieKill(killer.getUniqueId(), 0L);
            killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.55f, 1.7f);
        } else {
            session.discardRemainingZombie();
        }
        // 2026-12-20 endgame G-01: R101 World Ender slain before the 5.0 s wipe
        // (cancel the deadline; the normal round-clear below moves to R102);
        // R102's paper Old One grants the team's ammo refill.
        // R2-04: World Ender death handling and the R102 ammo-refill bonus
        // belong to the AA Endgame; Standard30 (endgameEnabled=false) never
        // enters either branch.
        if (tracked.kind() == ZombieKind.WORLD_ENDER && currentMapRules().endgameEnabled()) {
            onWorldEnderSlain();
        } else if (tracked.kind() == ZombieKind.THE_OLD_ONE
                && currentMapRules().endgameEnabled()
                && EndgameRules.isAmmoRefillRound(session.getRound())) {
            final int refilled = session.refillAllAmmoForEndgame();
            broadcast(lang -> Component.text(EndgameRules.ammoRefillMessage(lang),
                    NamedTextColor.GREEN));
            plugin.getLogger().info("[endgame] R102 paper Old One slain -> ammo refilled for "
                    + refilled + " player(s)");
        }
        // Task-52: pass the dying entity's UUID so the fixed-round power-up
        // assigned to a designated monster drops at this death location (the
        // legacy location-only overload stays as the transitional fallback).
        m4Runtime.onZombieKilled(entityId, event.getEntity().getLocation().clone(),
                powerUpDropChance, powerUpDropLifetimeSeconds);
        // G-02 (2026-12-20): Da Bomb death explosion. Accounted before the
        // round-clear check; normal death kill/gold above is not repeated and
        // only players are damaged (no blocks/fire/other zombies).
        detonateDaBomb(tracked.kind(), event.getEntity());
        // M5: Slime / Magma Cube death split. Runs BEFORE the round-clear check
        // so the split children are counted in remainingZombies in the same
        // tick the parent dies (no "round cleared while children are about to
        // spawn" window).
        splitCubeOnDeath(tracked.kind(), event.getEntity());
        // G-02 (2026-12-20): Molten Zombie death -> 3 small magma_blob children.
        spawnMoltenSplit(tracked.kind(), event.getEntity());
        // M5 (16:0x): Worm Zombie → one Earthworm (baby zombie, Sandworm head).
        spawnWormVariant(tracked.kind(), event.getEntity());
        if (session.getPhase() == GamePhase.RUNNING && session.isRoundClear()) {
            onRoundCleared();
        } else {
            updateHud();
        }
    }

    /**
     * 彩虹皮革盔甲 (DYE_AURORA, user attachment 16:59): advance one palette frame
     * (100 ms = 2 ticks) and re-dye the leather armour pieces of every tracked
     * rainbow zombie / rainbow giant. Rainbow Zombie's player head and all
     * hand items are untouched; every LeatherArmor piece gets a new colour,
     * including Rainbow Giant's helmet hat (2026-12-22 user).
     */
    protected void tickRainbowArmor() {
        if (session == null || zombies.isEmpty()) {
            return;
        }
        final org.bukkit.Color dye = org.bukkit.Color.fromRGB(RainbowArmorPalette.colorAt(rainbowArmorFrame++));
        for (final TrackedZombie tracked : zombies.values()) {
            final ZombieAppearance skin = ZombieAppearance.of(tracked.kind());
            if (skin == null || !skin.rainbowArmor()) {
                continue;
            }
            final LivingEntity living = tracked.entity();
            if (living == null || !living.isValid()) {
                continue;
            }
            final EntityEquipment eq = living.getEquipment();
            if (eq == null) {
                continue;
            }
            final ItemStack h = dyedLeather(eq.getHelmet(), dye);
            // silent=true: no equip sound on the every-2-tick slot update (the
            // item also has its equippable.equip_sound muted — belt & braces).
            if (h != null) eq.setHelmet(h, true);
            final ItemStack c = dyedLeather(eq.getChestplate(), dye);
            if (c != null) eq.setChestplate(c, true);
            final ItemStack l = dyedLeather(eq.getLeggings(), dye);
            if (l != null) eq.setLeggings(l, true);
            final ItemStack b = dyedLeather(eq.getBoots(), dye);
            if (b != null) eq.setBoots(b, true);
        }
    }

    /** Sets the leather-armour dye colour on a copy-safe item; returns null when the item is not a leather piece. */
    private static ItemStack dyedLeather(final ItemStack item, final org.bukkit.Color dye) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        final org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof org.bukkit.inventory.meta.LeatherArmorMeta leather)) {
            return null;
        }
        leather.setColor(dye);
        // Strip the vanilla equippable.equip_sound so the every-2-tick re-dye
        // does not replay an armour-equip sound on each slot change.
        muteEquipSound(leather);
        item.setItemMeta(leather);
        return item;
    }

    // -------------------------------------------------- hit-scan volley helpers

    /**
     * Parameters of one hit-scan volley family. Rainbow Zombie reads its
     * numbers from {@link RangedVolleyRules}, the Space Blaster family from
     * {@link SpaceBlasterRules}; the scheduler/ray-trace code below is shared.
     */
    private record VolleySpec(long intervalMillis, int volleySize, int shotIntervalTicks,
                              double shotDamage, double spreadDegrees, double maxDistance) {
        int shotDelayTicks(final int shotIndex) {
            return Math.max(0, shotIndex) * shotIntervalTicks;
        }
    }

    /** Rainbow Zombie volley parameters (unchanged: 5.0 s, 3 bolts, 4 ticks, 3.0 dmg, 2°, 12 blocks). */
    private static final VolleySpec RAINBOW_VOLLEY_SPEC = new VolleySpec(
            RangedVolleyRules.VOLLEY_INTERVAL_MILLIS, RangedVolleyRules.VOLLEY_SIZE,
            RangedVolleyRules.SHOT_INTERVAL_TICKS, RangedVolleyRules.SHOT_DAMAGE,
            RangedVolleyRules.SPREAD_DEGREES, RangedVolleyRules.MAX_TARGET_DISTANCE);

    /**
     * Volley parameters for {@code kind}, or null when the kind does not use
     * the hit-scan volley engine (Rainbow Zombie, Space Blaster, Mini Space
     * Blaster only).
     */
    private static VolleySpec volleySpec(final ZombieKind kind) {
        if (kind == ZombieKind.RAINBOW_ZOMBIE) {
            return RAINBOW_VOLLEY_SPEC;
        }
        if (SpaceBlasterRules.isSpaceBlaster(kind)) {
            return new VolleySpec(SpaceBlasterRules.VOLLEY_INTERVAL_MILLIS, SpaceBlasterRules.VOLLEY_SIZE,
                    SpaceBlasterRules.SHOT_INTERVAL_TICKS, SpaceBlasterRules.shotDamage(kind),
                    SpaceBlasterRules.SPREAD_DEGREES, SpaceBlasterRules.MAX_TARGET_DISTANCE);
        }
        return null;
    }

    /**
     * One pass of the hit-scan volley state machine for Rainbow Zombie, Space
     * Blaster and Mini Space Blaster: when the zombie's cooldown has elapsed,
     * one volley is started at the nearest living participant within its
     * effective range with a clear line of sight. No-op for every other kind,
     * and never re-enters while a volley is still in flight. The actual shot
     * is delivered from a scheduled task (see {@link #startRainbowVolley}), so
     * a hit can never run while {@code maintainZombies} is iterating the
     * tracked zombies.
     */
    protected void maintainRangedVolley(final TrackedZombie tracked, final LivingEntity entity,
                                        final long now) {
        if (tracked == null || entity == null) {
            return;
        }
        final VolleySpec spec = volleySpec(tracked.kind());
        if (spec == null) {
            return;
        }
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final UUID id = entity.getUniqueId();
        if (rainbowVolleyInFlight.contains(id)) {
            return; // one volley in flight per zombie (token guard against duplicates)
        }
        if (!RangedVolleyRules.ready(rainbowVolleyNextAt.getOrDefault(id, 0L), now)) {
            return;
        }
        // Move the deadline forward even if there is no target this tick, so a
        // zombie without line of sight waits a full interval instead of
        // re-checking (and potentially firing late) every 10 ticks.
        rainbowVolleyNextAt.put(id, now + spec.intervalMillis());
        final Player target = nearestVolleyTarget(entity, spec.maxDistance());
        if (target == null) {
            return;
        }
        startRainbowVolley(entity, target, id, spec, tracked.kind());
    }

    /**
     * Nearest living participant within {@code maxDistance} blocks of
     * {@code shooter} that it has a clear line of sight to, or null.
     */
    private Player nearestVolleyTarget(final LivingEntity shooter, final double maxDistance) {
        if (session == null || shooter == null) {
            return null;
        }
        final Location from = shooter.getLocation();
        final double maxDistanceSq = maxDistance * maxDistance;
        Player best = null;
        double bestDistanceSq = Double.MAX_VALUE;
        for (final GamePlayer gp : session.getPlayers()) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.isDead()
                    || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)) {
                continue;
            }
            if (player.getWorld() != from.getWorld()) {
                continue;
            }
            final double distanceSq = player.getLocation().distanceSquared(from);
            if (!(distanceSq <= maxDistanceSq) || distanceSq >= bestDistanceSq) {
                continue;
            }
            if (!shooter.hasLineOfSight(player)) {
                continue;
            }
            bestDistanceSq = distanceSq;
            best = player;
        }
        return best;
    }

    /**
     * Starts one volley against {@code target}: {@code spec.volleySize()} bolts,
     * each scheduled {@code spec.shotIntervalTicks()} ticks after the previous
     * one (Rainbow Zombie: 3 rainbow bolts, 4 ticks apart; Space Blaster /
     * Mini Space Blaster: 1 bullet, 0 tick delay). A per-zombie token
     * invalidates every pending shot when the zombie dies / the round changes
     * / the session is cleaned up, and the tracked-entity check in the task
     * makes sure a dead or removed Space Blaster never fires posthumously.
     */
    private void startRainbowVolley(final LivingEntity shooter, final Player target, final UUID id,
                                    final VolleySpec spec, final ZombieKind kind) {
        rainbowVolleyInFlight.add(id);
        final int token = ++rainbowVolleySequence;
        rainbowVolleyTokens.put(id, token);
        final int generation = waveGeneration;
        // [remake] light visual/audio cue for the Rainbow volley start. The
        // Space Blaster family has no wind-up: its muzzle spark and blaster
        // sound play with the single shot in fireSpaceBlasterBolt().
        if (kind == ZombieKind.RAINBOW_ZOMBIE) {
            final Location eye = shooter.getEyeLocation();
            shooter.getWorld().spawnParticle(Particle.DUST, eye, 10, 0.25, 0.25, 0.25,
                    new Particle.DustOptions(
                            Color.fromRGB(RainbowArmorPalette.colorAt(rainbowArmorFrame)), 1.0f));
            playWorldSound(eye, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.45f, 1.6f);
        }
        for (int i = 0; i < spec.volleySize(); i++) {
            final int shotIndex = i;
            final BukkitTask[] holder = new BukkitTask[1];
            holder[0] = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                rainbowVolleyTasks.remove(holder[0]);
                if (generation != waveGeneration) {
                    finishRainbowVolley(id, token);
                    return;
                }
                final TrackedZombie tracked = zombies.get(id);
                if (tracked == null || !tracked.entity().isValid() || tracked.entity().isDead()) {
                    finishRainbowVolley(id, token);
                    return;
                }
                final Integer current = rainbowVolleyTokens.get(id);
                if (current == null || current.intValue() != token) {
                    return;
                }
                if (!target.isOnline() || target.isDead()
                        || target.getGameMode() == GameMode.SPECTATOR || target.getGameMode() == GameMode.CREATIVE
                        || tracked.entity().getWorld() != target.getWorld()) {
                    finishRainbowVolley(id, token);
                    return;
                }
                if (kind == ZombieKind.RAINBOW_ZOMBIE) {
                    fireRainbowBolt(tracked.entity(), target, shotIndex);
                } else {
                    fireSpaceBlasterBolt(tracked.entity(), target, spec);
                }
                if (shotIndex >= spec.volleySize() - 1) {
                    finishRainbowVolley(id, token);
                }
            }, spec.shotDelayTicks(i));
            rainbowVolleyTasks.add(holder[0]);
        }
    }

    /** Result of one hit-scan ray: where the bolt ended and which participant (if any) it hit. */
    private record BoltTrace(Location impact, Player hitPlayer, boolean hitBlock) {
    }

    /**
     * Traces one hit-scan bolt from {@code shooter}'s eyes toward {@code target}'s
     * eyes with {@code spreadDegrees} of random spread. The ray stops at the
     * first solid block; the first live session participant within 0.45 blocks
     * of the remaining line is the one hit (so a player standing in the bullet
     * path takes the hit, as the Space Blaster source describes). Returns null
     * only when the aim vector is degenerate. Shared by the Rainbow Zombie
     * bolt and the Space Blaster / Mini Space Blaster bullet.
     */
    private BoltTrace traceHitScanBolt(final LivingEntity shooter, final Player target,
                                       final double spreadDegrees, final double maxDistance) {
        final World world = shooter.getWorld();
        final Location eye = shooter.getEyeLocation();
        final Vector aim = target.getEyeLocation().toVector().subtract(eye.toVector());
        if (aim.lengthSquared() < 1.0E-6) {
            return null;
        }
        final Vector direction = spreadDirection(aim.normalize(), spreadDegrees);
        final RayTraceResult blockHit = world.rayTraceBlocks(eye, direction, maxDistance,
                FluidCollisionMode.NEVER, true);
        final double reach = blockHit == null ? maxDistance
                : Math.max(0.0, blockHit.getHitPosition().distance(eye.toVector()));
        final RayTraceResult playerHit = world.rayTraceEntities(eye, direction, reach, 0.45,
                entity -> entity instanceof Player candidate && isVolleyTarget(candidate));
        if (playerHit != null && playerHit.getHitEntity() instanceof Player hit
                && isVolleyTarget(hit)) {
            return new BoltTrace(playerHit.getHitPosition().toLocation(world), hit, false);
        }
        if (blockHit != null) {
            return new BoltTrace(blockHit.getHitPosition().toLocation(world), null, true);
        }
        return new BoltTrace(eye.clone().add(direction.clone().multiply(maxDistance)), null, false);
    }

    /**
     * Fires one rainbow bolt. 2026-12-19 feedback ("彩虹僵尸应射出类似玩家的
     * 特效 而不是箭矢"): the volley is now a player-rifle-style hit-scan with a
     * rainbow dust streak instead of a visible {@code Arrow} entity.
     *
     * <p>The bolt ray travels from the zombie's eyes toward the target, stops
     * at the first solid block, and hits the first session participant on the
     * line. Damage goes through {@link Player#damage(double, org.bukkit.entity.Entity)}
     * with the zombie as damager, so the normal player-damage pipeline (armor,
     * downing, damage feedback) is unchanged.</p>
     */
    private void fireRainbowBolt(final LivingEntity shooter, final Player target, final int shotIndex) {
        final BoltTrace bolt = traceHitScanBolt(shooter, target,
                RangedVolleyRules.SPREAD_DEGREES, RangedVolleyRules.MAX_TARGET_DISTANCE);
        if (bolt == null) {
            return;
        }
        final Location eye = shooter.getEyeLocation();
        if (bolt.hitPlayer() != null) {
            bolt.hitPlayer().damage(RangedVolleyRules.SHOT_DAMAGE, shooter);
            spawnRainbowBoltBurst(bolt.impact());
        } else if (bolt.hitBlock()) {
            spawnRainbowBoltBurst(bolt.impact());
        }
        drawRainbowBolt(eye, bolt.impact(), shotIndex);
        playWorldSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.35f, 1.9f);
    }

    /**
     * Fires one Space Blaster / Mini Space Blaster bullet (2026-12-20 16:0x
     * feedback: same bullet style as the Rainbow Zombie but higher single-hit
     * damage). Hit-scan with no projectile entity, {@link SpaceBlasterRules#SPREAD_DEGREES}
     * (0°, source: 100% hit rate inside range) and the kind's damage from
     * {@link SpaceBlasterRules#shotDamage(ZombieKind)}. The ray stops at the
     * first solid block and hits the first live session participant on the
     * line (another participant in the bullet path takes the hit); damage goes
     * through {@link Player#damage(double, org.bukkit.entity.Entity)} with the
     * zombie as damager, so armor, downing and the "Space Blaster" / "Mini
     * Space Blaster" knock-down attribution use the normal pipeline. Visuals:
     * cyan-to-white dust streak + END_ROD core, muzzle spark, cyan/white
     * impact burst. Sound: {@link Sound#ENTITY_BLAZE_SHOOT} at a high pitch so
     * it reads as a blaster, distinct from Rainbow's firework blast.
     */
    private void fireSpaceBlasterBolt(final LivingEntity shooter, final Player target,
                                      final VolleySpec spec) {
        final BoltTrace bolt = traceHitScanBolt(shooter, target, spec.spreadDegrees(), spec.maxDistance());
        if (bolt == null) {
            return;
        }
        final World world = shooter.getWorld();
        final Location eye = shooter.getEyeLocation();
        // [remake] muzzle spark at the Space Core's eye.
        world.spawnParticle(Particle.END_ROD, eye, 3, 0.05, 0.05, 0.05, 0.01);
        if (bolt.hitPlayer() != null) {
            bolt.hitPlayer().damage(spec.shotDamage(), shooter);
            spawnSpaceBlasterBurst(bolt.impact());
        } else if (bolt.hitBlock()) {
            spawnSpaceBlasterBurst(bolt.impact());
        }
        drawSpaceBlasterBolt(eye, bolt.impact());
        playWorldSound(eye, Sound.ENTITY_BLAZE_SHOOT, 0.6f, 1.55f);
    }

    /** Whether {@code player} is a live, not-downed participant this volley may hit. */
    private boolean isVolleyTarget(final Player player) {
        if (session == null || player == null || player.isDead() || !player.isOnline()
                || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)) {
            return false;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        return gp != null && !gp.isDowned();
    }

    /** Rainbow rifle-style streak: DUST_COLOR_TRANSITION advancing along the bolt. */
    private void drawRainbowBolt(final Location from, final Location to, final int shotIndex) {
        if (from == null || to == null || from.getWorld() == null || to.getWorld() != from.getWorld()) {
            return;
        }
        final World world = from.getWorld();
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final double spacing = 0.35;
        final Vector step = delta.clone().normalize().multiply(spacing);
        final int count = (int) Math.floor(length / spacing);
        final Location point = from.clone();
        for (int i = 0; i <= count; i++) {
            point.add(step);
            final int frame = rainbowArmorFrame + shotIndex * 20 + i * 6;
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(
                            Color.fromRGB(RainbowArmorPalette.colorAt(frame)),
                            Color.fromRGB(RainbowArmorPalette.colorAt(frame + 8)), 0.9f));
        }
    }

    /** Small rainbow impact burst (no arrow entity, so the hit needs its own cue). */
    private void spawnRainbowBoltBurst(final Location at) {
        if (at == null || at.getWorld() == null) {
            return;
        }
        for (int i = 0; i < 8; i++) {
            final int frame = rainbowArmorFrame + i * 12;
            at.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0.25, 0.25, 0.25, 0.0,
                    new Particle.DustTransition(
                            Color.fromRGB(RainbowArmorPalette.colorAt(frame)),
                            Color.fromRGB(RainbowArmorPalette.colorAt(frame + 10)), 1.0f));
        }
    }

    /** Space-blaster plasma streak: cyan-to-white DUST_COLOR_TRANSITION with an END_ROD core. */
    private void drawSpaceBlasterBolt(final Location from, final Location to) {
        if (from == null || to == null || from.getWorld() == null || to.getWorld() != from.getWorld()) {
            return;
        }
        final World world = from.getWorld();
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final double spacing = 0.25;
        final Vector step = delta.clone().normalize().multiply(spacing);
        final int count = (int) Math.floor(length / spacing);
        final Location point = from.clone();
        for (int i = 0; i <= count; i++) {
            point.add(step);
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x66E0FF), Color.fromRGB(0xFFFFFF), 1.1f));
            if (i % 3 == 0) {
                world.spawnParticle(Particle.END_ROD, point, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
    }

    /** Cyan/white impact burst for a Space Blaster bullet (hit-scan, so the hit needs its own cue). */
    private void spawnSpaceBlasterBurst(final Location at) {
        if (at == null || at.getWorld() == null) {
            return;
        }
        final World world = at.getWorld();
        world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 10, 0.22, 0.22, 0.22, 0.0,
                new Particle.DustTransition(Color.fromRGB(0x66E0FF), Color.fromRGB(0xFFFFFF), 1.0f));
        world.spawnParticle(Particle.END_ROD, at, 5, 0.18, 0.18, 0.18, 0.02);
        world.spawnParticle(Particle.CRIT, at, 4, 0.2, 0.2, 0.2, 0.05);
    }

    /**
     * Manual melee driver for every cube-mob zombie (Slime + MagmaCube kinds).
     *
     * <p><b>2026-12-22 user ("完全重写史莱姆和岩浆怪走路系统 应当类似僵尸 在xy移动
     * 不可跳跃 可上一格台阶"):</b> walking is no longer implemented here. Every
     * cube spawns with the ordinary ground {@code MoveControl} +
     * {@code PathNavigation} (see {@link CubeGroundMovement}) and is driven by
     * the same 500 ms {@code getPathfinder().moveTo(...)} lane as the other
     * zombies in {@link #maintainZombies}; no hop velocity and no positive Y
     * impulse is ever applied. This 1-tick pass keeps only the original cube
     * melee: nearest reachable participant, per-kind reach (hitbox-widened for
     * grown blobs, see {@link #cubeAttackRange(int)}), one hit per second,
     * line-of-sight and the damage / flat-knockback tables.</p>
     *
     * <p>Mega Blob is stationary (task-51) but keeps its in-range manual melee;
     * it is the only cube whose body yaw is written here (facing its target),
     * because it never receives a PathNavigation path.</p>
     */
    protected void tickSlimeWalking() {
        if (session == null || cleaningUp || session.getPhase() != GamePhase.RUNNING
                || zombies.isEmpty()) {
            return;
        }
        final long now = System.currentTimeMillis();
        for (final TrackedZombie tracked : zombies.values()) {
            final LivingEntity entity = tracked.entity();
            if (!CubeMobCompat.isCube(entity) || entity.isDead() || !entity.isValid()) {
                continue;
            }
            final LivingEntity cube = entity;
            final ZombieKind kind = tracked.kind();
            if (!isCubeKind(kind)) {
                continue;
            }
            final boolean stationary = ZombieRoundStats.isStationaryKind(kind);
            final boolean chainCube = megaChainCubes.contains(cube.getUniqueId());
            final boolean fixedMagmaCube = fixedMagmaCubes.contains(cube.getUniqueId());
            final Player target = nearestSlimeTarget(cube);
            if (target == null) {
                continue;
            }
            final Location from = cube.getLocation();
            final Vector delta = target.getLocation().toVector().subtract(from.toVector());
            if (stationary) {
                // Mega Blob never gets a path; keep it facing its target.
                cube.setRotation((float) Math.toDegrees(Math.atan2(-delta.getX(), delta.getZ())), 0.0f);
            }
            // Task-37: grown Slime Blobs also use the hitbox-widened reach so a
            // Size 8 body (half-width 2.295) can still land its manual melee;
            // Mega Blob / chain Slime children keep the old reach/SIZE rules.
            final boolean magma = cube instanceof org.bukkit.entity.MagmaCube;
            final boolean growingSlime = !magma && !stationary && !chainCube
                    && kind == ZombieKind.BLOB;
            final int cubeSize = CubeSplitRules.nbtSize(CubeMobCompat.getApiSize(cube));
            final double attackRange = magma ? cubeAttackRange(cubeSize)
                    : growingSlime ? cubeAttackRange(cubeSize) : SLIME_ATTACK_RANGE;
            if (delta.lengthSquared() > attackRange * attackRange) {
                continue;
            }
            final GamePlayer gp = session.getPlayer(target.getUniqueId());
            if (gp == null || gp.isDowned() || target.isDead() || !target.isOnline()
                    || target.getGameMode() == GameMode.SPECTATOR || target.getGameMode() == GameMode.CREATIVE
                    || !cube.hasLineOfSight(target)) {
                continue;
            }
            final long next = slimeNextAttackAt.getOrDefault(cube.getUniqueId(), 0L);
            if (now < next) {
                continue;
            }
            slimeNextAttackAt.put(cube.getUniqueId(), now + SLIME_ATTACK_COOLDOWN_MILLIS);
            // xAlign gives blob/magma_blob Attack Power 0.0, so manual melee
            // uses the independent cube values. Task-37 grows damage and flat
            // hit knockback per stage for ordinary blobs; fixed Magma Cubes
            // use their fixed 2/3 damage + 0.45 knockback; Mega chain children,
            // Mega Magma and stationary Mega Blob keep their previous values.
            final double damage;
            final double knockback;
            if (fixedMagmaCube) {
                damage = CubeSplitRules.MAGMA_CUBE_MELEE_DAMAGE;
                knockback = CubeSplitRules.MAGMA_CUBE_KNOCKBACK;
            } else if (chainCube || kind == ZombieKind.MEGA_MAGMA || stationary) {
                damage = CubeSplitRules.meleeAttackDamage(kind);
                knockback = 0.0;
            } else {
                damage = CubeSplitRules.growthAttackDamage(kind, cubeSize);
                knockback = CubeSplitRules.growthKnockback(kind, cubeSize);
            }
            target.damage(damage, cube);
            if (knockback > 0.0 && session.getPhase() == GamePhase.RUNNING
                    && target.isOnline() && !target.isDead()
                    && target.getGameMode() != GameMode.SPECTATOR && target.getGameMode() != GameMode.CREATIVE
                    && target.getWorld() == cube.getWorld()) {
                applyCubeKnockback(cube, target, knockback);
            }
        }
        slimeNextAttackAt.keySet().removeIf(id -> !zombies.containsKey(id));
        // Team rule PUSH_OTHER_TEAMS (MC-87984: only same-team collisions)
        // removed the cubes' native collision with players. Apply the bounded
        // outward impulse after the manual melee/knockback above so a newly
        // applied hit knockback is preserved rather than overwritten.
        pushPlayersAwayFromCubes();
    }

    /**
     * Restores the player-facing part of slime/Magma Cube collision that the
     * team rule intentionally removes. Cube-vs-cube collision is native and
     * Cube-vs-Giant is intentionally absent; neither is handled here. Every
     * tick, each living participant overlapping any tracked cube receives a
     * capped horizontal velocity nudge away from it (see
     * {@link SlimePlayerPushRules}). Y velocity is never changed, no teleport
     * or block bypass is used, and existing horizontal velocity (including
     * hit knockback and player input) is kept except for raising its outward
     * component to the small requested speed.
     */
    private void pushPlayersAwayFromCubes() {
        if (session == null || cleaningUp || session.getPhase() != GamePhase.RUNNING
                || zombies.isEmpty()) {
            return;
        }
        final List<LivingEntity> cubes = new ArrayList<>();
        for (final TrackedZombie tracked : zombies.values()) {
            final LivingEntity entity = tracked.entity();
            if (CubeMobCompat.isCube(entity)
                    && CubeGroundRules.isCubeKind(tracked.kind())
                    && entity.isValid() && !entity.isDead()) {
                cubes.add(entity);
            }
        }
        if (cubes.isEmpty()) {
            return;
        }
        for (final GamePlayer gp : session.getPlayers()) {
            if (gp == null || gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.isDead()
                    || !player.isValid()) {
                continue;
            }
            final GameMode mode = player.getGameMode();
            if (mode == GameMode.SPECTATOR || mode == GameMode.CREATIVE) {
                continue;
            }
            final Vector current = player.getVelocity();
            double vx = current.getX();
            double vz = current.getZ();
            boolean changed = false;
            final BoundingBox playerBox = player.getBoundingBox();
            for (final LivingEntity cube : cubes) {
                if (!cube.isValid() || cube.isDead() || cube.getWorld() != player.getWorld()) {
                    continue;
                }
                final SlimePlayerPushRules.Push push = SlimePlayerPushRules.outwardPush(
                        toPushBox(cube.getBoundingBox()), toPushBox(playerBox));
                if (!push.active()) {
                    continue;
                }
                final double[] next = SlimePlayerPushRules.applyPush(vx, vz, push);
                if (next[0] != vx || next[1] != vz) {
                    vx = next[0];
                    vz = next[1];
                    changed = true;
                }
            }
            if (changed) {
                player.setVelocity(new Vector(vx, current.getY(), vz));
            }
        }
    }

    private static SlimePlayerPushRules.Box toPushBox(final BoundingBox box) {
        return new SlimePlayerPushRules.Box(box.getMinX(), box.getMinY(), box.getMinZ(),
                box.getMaxX(), box.getMaxY(), box.getMaxZ());
    }

    /**
     * [remake] Task-37 outgoing flat hit knockback for ordinary growing blobs
     * and fixed Magma Cubes: pushes the struck player horizontally away from
     * the cube by the stage's impulse with zero vertical component (flat, no
     * launch). Strength comes from {@link CubeSplitRules#growthKnockback}
     * (Slime 0.10→0.55, Magma 0.15→0.70) or the fixed Magma Cube 0.45.
     */
    private static void applyCubeKnockback(final LivingEntity cube, final Player target,
                                           final double strength) {
        if (cube == null || target == null || strength <= 0.0) {
            return;
        }
        final Vector away = target.getLocation().toVector().subtract(cube.getLocation().toVector());
        away.setY(0.0);
        if (away.lengthSquared() < 1.0E-6) {
            return;
        }
        away.normalize().multiply(strength);
        target.setVelocity(new Vector(away.getX(), 0.0, away.getZ()));
    }

    /**
     * [remake] Manual melee reach for a grown cube of {@code size}.
     *
     * <p>{@link #SLIME_ATTACK_RANGE} is a centre-to-centre distance tuned on a
     * Size-1 cube (hitbox half-width 0.51). A grown Magma Blob (Size 9, half
     * width 2.55), a grown Slime Blob (Size 8, half width 2.295) or the
     * 12-block Mega Magma (Size 23, half width 6.12) pushes the player so far
     * from its centre that a plain 2.2 check could never pass and the manual
     * melee would never land. The reach is therefore widened by the extra
     * hitbox half-width, keeping the same ~1.4-block surface gap as the Size-1
     * baseline. Fixed Magma Cubes use the same formula at Size 2; Mega Blob,
     * chain Slime children and other non-growing Slime uses keep the plain
     * {@link #SLIME_ATTACK_RANGE}.</p>
     */
    private static double cubeAttackRange(final int size) {
        final double halfWidth = 0.5 * CubeSpawnSafety.HITBOX_PER_SIZE * (Math.max(0, size) + 1);
        final double baselineHalfWidth = CubeSpawnSafety.HITBOX_PER_SIZE; // Size 1: 0.51 * (1 + 1) / 2
        return SLIME_ATTACK_RANGE + Math.max(0.0, halfWidth - baselineHalfWidth);
    }

    /**
     * Nearest live, not-downed participant the walking slime should approach.
     *
     * <p><b>2026-12-21 20:0x user ("史莱姆寻路有问题 修正它"):</b> the glide has no
     * pathfinder (vanilla AI is off) — it only slides in a straight line toward
     * this target. Picking the nearest player by raw 3D distance could lock a
     * slime onto a player on another floor or behind a wall, so it pushed into
     * the wall forever. Now a target the glide can actually reach is preferred:
     * roughly the same level (within one 1-block terrace, ±1.5 y) and in direct
     * line of sight. If no participant satisfies that, the old nearest-player
     * fallback is kept (so a slime never idles when the only player is on a
     * ledge / behind a window — the shared window-breaking still applies).</p>
     */
    private Player nearestSlimeTarget(final LivingEntity slime) {
        if (session == null || slime == null) {
            return null;
        }
        Player best = null;
        double bestDistanceSq = Double.MAX_VALUE;
        Player fallback = null;
        double fallbackDistanceSq = Double.MAX_VALUE;
        for (final GamePlayer gp : session.getPlayers()) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.isDead()
                    || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)
                    || player.getWorld() != slime.getWorld()) {
                continue;
            }
            final double distanceSq = player.getLocation().distanceSquared(slime.getLocation());
            if (distanceSq < fallbackDistanceSq) {
                fallbackDistanceSq = distanceSq;
                fallback = player;
            }
            final double deltaY = player.getLocation().getY() - slime.getLocation().getY();
            if (Math.abs(deltaY) > 1.5) {
                continue; // another floor / unreachable ledge for a straight-line glide
            }
            if (!slime.hasLineOfSight(player)) {
                continue; // wall / closed window in between: don't push at the wall
            }
            if (distanceSq < bestDistanceSq) {
                bestDistanceSq = distanceSq;
                best = player;
            }
        }
        return best != null ? best : fallback;
    }

    /** Rotates {@code direction} by a random offset inside a cone of {@code angleDegrees}. */
    private static Vector spreadDirection(final Vector direction, final double angleDegrees) {
        if (angleDegrees <= 0.0) {
            return direction;
        }
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final double radius = Math.tan(Math.toRadians(angleDegrees)) * Math.sqrt(random.nextDouble());
        final double phi = random.nextDouble() * Math.PI * 2.0;
        final Vector forward = direction.clone().normalize();
        final Vector reference = Math.abs(forward.getY()) < 0.99
                ? new Vector(0.0, 1.0, 0.0) : new Vector(1.0, 0.0, 0.0);
        final Vector right = forward.clone().crossProduct(reference).normalize();
        final Vector up = right.clone().crossProduct(forward).normalize();
        return forward.add(right.multiply(radius * Math.cos(phi)))
                .add(up.multiply(radius * Math.sin(phi))).normalize();
    }

    /** Clears the in-flight token of a volley (Rainbow or Space Blaster family) when its last shot (or an abort) is reached. */
    private void finishRainbowVolley(final UUID id, final int token) {
        final Integer current = rainbowVolleyTokens.get(id);
        if (current != null && current.intValue() == token) {
            rainbowVolleyTokens.remove(id);
            rainbowVolleyInFlight.remove(id);
        }
    }

    /**
     * Drops all volley bookkeeping for a zombie that died / was removed.
     * Covers Rainbow Zombie and the Space Blaster family alike: both store
     * their next-shot deadline in the shared {@link #rainbowVolleyNextAt} map.
     */
    private void clearRainbowVolleyState(final UUID id) {
        rainbowVolleyNextAt.remove(id);
        rainbowVolleyInFlight.remove(id);
        rainbowVolleyTokens.remove(id);
    }

    /**
     * Drops every task-35 ranged/caster state for one zombie that died or was
     * removed, and removes any still-in-flight projectile it owns. Called in
     * addition to {@link #clearRainbowVolleyState(UUID)} from the death /
     * invalid-entity paths so a dead Eye Hunter / Blaze / Clown cannot leave a
     * live arrow, fireball or juggling ball behind.
     */
    private void clearMobRangedState(final UUID id, final ZombieKind kind) {
        specialMobNextAt.remove(id);
        spawnWaveContext.remove(id);
        clownWindupEnds.remove(id);
        clownNextThrowAt.remove(id);
        blazeVolleys.remove(id);
        if (kind == ZombieKind.EYE_HUNTER) {
            eyeHunterSeeTicks.remove(id);
            eyeHunterNextShotAt.remove(id);
            removeTaggedProjectiles(mobArrowKey, id);
        } else if (kind == ZombieKind.BLAZE) {
            removeTaggedProjectiles(blazeFireballKey, id);
            for (final BlazeGroundFire fire : new ArrayList<>(blazeGroundFires)) {
                if (id.equals(fire.ownerId)) {
                    restoreBlazeFireBlock(fire);
                }
            }
            blazeGroundFires.removeIf(fire -> id.equals(fire.ownerId));
            blazeBurnAttributedUntil.clear();
        } else if (kind == ZombieKind.CLOWN) {
            removeClownBallsOwnedBy(id);
        }
    }

    /** True for a tagged task-35 mob projectile (Eye Hunter arrow / Blaze fireball). */
    public boolean isManagedMobProjectile(final Projectile projectile) {
        if (projectile == null) {
            return false;
        }
        final var pdc = projectile.getPersistentDataContainer();
        return pdc.has(mobArrowKey, PersistentDataType.STRING)
                || pdc.has(blazeFireballKey, PersistentDataType.STRING);
    }

    /**
     * Task-21: true for a warp-native Blaze {@code SmallFireball} fired by a
     * tracked Blaze that is NOT one of our tagged fireballs. The vanilla Blaze
     * AI keeps its movement/hover (user: behaves like a vanilla Blaze) but its
     * own fireball attack must be cancelled so only the authoritative 3-shot
     * volley damages players.
     */
    public boolean shouldCancelVanillaBlazeProjectile(final Projectile projectile) {
        if (!(projectile instanceof org.bukkit.entity.SmallFireball smallFireball)) {
            return false;
        }
        if (smallFireball.getPersistentDataContainer()
                .has(blazeFireballKey, PersistentDataType.STRING)) {
            return false;
        }
        final ProjectileSource source = smallFireball.getShooter();
        if (!(source instanceof LivingEntity living)) {
            return false;
        }
        final TrackedZombie tracked = zombies.get(living.getUniqueId());
        return tracked != null && tracked.kind() == ZombieKind.BLAZE;
    }

    /** True when {@code entity} is a tracked Eye Hunter whose vanilla bow shots are replaced by our arrow scheduler. */
    public boolean isCustomBowMob(final Entity entity) {
        if (entity == null) {
            return false;
        }
        final TrackedZombie tracked = zombies.get(entity.getUniqueId());
        return tracked != null && tracked.kind() == ZombieKind.EYE_HUNTER;
    }

    /** GameListener bridge: ProjectileHitEvent for our tagged Blaze fireballs (Clown throws a TNT item, not a projectile). */
    public void handleMobProjectileHit(final Projectile projectile) {
        if (projectile == null) {
            return;
        }
        if (projectile.getPersistentDataContainer()
                .has(blazeFireballKey, PersistentDataType.STRING)) {
            // Task-21: a Blaze fireball landing starts the 4 s ground fire at
            // the first solid floor (deduplicated with the damage bridge).
            igniteBlazeGround(projectile.getLocation().clone(), blazeOwnerIdOf(projectile));
        }
    }

    /**
     * GameListener bridge for EntityDamageByEntityEvent where the damager is a
     * projectile: Blaze fireballs only damage through the controlled
     * ExplosionPrime takeover, and Eye Hunter arrows may hurt only live,
     * non-downed participants (flat armor still applies normally). Clown no
     * longer uses a projectile (it throws a TNT item entity with a custom blast).
     */
    public void handleMobProjectileAttack(final EntityDamageByEntityEvent event,
                                          final Projectile projectile) {
        if (event == null || projectile == null) {
            return;
        }
        final var pdc = projectile.getPersistentDataContainer();
        if (pdc.has(mobArrowKey, PersistentDataType.STRING)) {
            if (!isEligiblePlayerTarget(event.getEntity())) {
                event.setCancelled(true);
            }
            return;
        }
        if (pdc.has(blazeFireballKey, PersistentDataType.STRING)) {
            // Task-21: authoritative Blaze fireball direct hit = 18.0 HP.
            // Overwrite the event damage in place (killer attribution stays the
            // fireball's causing entity = the tracked Blaze) and start the 4 s
            // ground fire at the impact point.
            event.setDamage(FireballRules.blazeFireballDamage());
            igniteBlazeGround(projectile.getLocation().clone(), blazeOwnerIdOf(projectile));
        }
    }

    /** Owner UUID stored on a tagged Blaze fireball, or null. */
    private UUID blazeOwnerIdOf(final Projectile projectile) {
        if (projectile == null) {
            return null;
        }
        final String raw = projectile.getPersistentDataContainer()
                .get(blazeFireballKey, PersistentDataType.STRING);
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (final IllegalArgumentException ignored) {
            return null;
        }
    }

    /** Live tracked Blaze that fired {@code projectile}, or null when it died. */
    private LivingEntity blazeShooterOf(final Projectile projectile) {
        final LivingEntity owner = liveTrackedOwner(blazeOwnerIdOf(projectile), ZombieKind.BLAZE);
        if (owner != null) {
            return owner;
        }
        final ProjectileSource source = projectile == null ? null : projectile.getShooter();
        if (source instanceof LivingEntity living && living.isValid() && !living.isDead()) {
            final TrackedZombie tracked = zombies.get(living.getUniqueId());
            if (tracked != null && tracked.kind() == ZombieKind.BLAZE) {
                return living;
            }
        }
        return null;
    }

    /** True when {@code player} stands inside one of the Blaze ground-fire patches. */
    public boolean isInBlazeGroundFire(final Player player) {
        return isInsideBlazeGroundFire(player);
    }

    /** True when {@code entity} stands inside one of the Blaze ground-fire patches. */
    public boolean isInsideBlazeGroundFire(final Entity entity) {
        if (entity == null || blazeGroundFires.isEmpty()) {
            return false;
        }
        for (final BlazeGroundFire fire : blazeGroundFires) {
            if (fire.center.getWorld() != entity.getWorld()) {
                continue;
            }
            if (FireballRules.isInBlazeGroundFire(entity.getLocation().distance(fire.center))) {
                return true;
            }
        }
        return false;
    }

    /** Live, online, non-downed session participant in the current world. */
    private boolean isEligiblePlayerTarget(final Entity entity) {
        if (!(entity instanceof Player player) || session == null || cleaningUp
                || session.getPhase() != GamePhase.RUNNING || !player.isOnline()
                || player.isDead() || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)) {
            return false;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        return gp != null && !gp.isDowned() && player.getWorld() == activeWorld;
    }

    /**
     * Cancels every task-35 ranged/caster attack artifact: pending hit-scan
     * volleys, tracked arrows / juggling balls / Blaze fireballs (and legacy
     * Ghast fireballs), Clown balls' deadlines, Blaze ground-fire patches and
     * all special-mob timers. Called at round clear and from
     * {@link #clearZombies()} on jump / game over / cleanup.
     */
    protected void cancelMobRangedAttacks() {
        cancelRainbowVolleys();
        eyeHunterSeeTicks.clear();
        eyeHunterNextShotAt.clear();
        for (final BlazeGroundFire fire : new ArrayList<>(blazeGroundFires)) {
            restoreBlazeFireBlock(fire);
        }
        for (final UUID itemId : new ArrayList<>(clownBallExplodeAt.keySet())) {
            removeClownBallHologram(itemId);
            final Entity item = Bukkit.getEntity(itemId);
            if (item != null && item.isValid()) {
                item.remove();
            }
        }
        clownBallExplodeAt.clear();
        clownBallHolograms.clear();
        clownWindupEnds.clear();
        clownNextThrowAt.clear();
        blazeVolleys.clear();
        blazeGroundFires.clear();
        blazeBurnAttributedUntil.clear();
        specialMobNextAt.clear();
        if (activeWorld == null) {
            return;
        }
        for (final Entity entity : new ArrayList<>(activeWorld.getEntities())) {
            if (entity instanceof final Fireball fireball && isGhastFireball(fireball)) {
                fireball.remove();
            } else if (entity instanceof Projectile projectile && isManagedMobProjectile(projectile)) {
                projectile.remove();
            }
        }
    }

    /** Removes tagged projectile entities belonging to {@code ownerId} (or all when null). */
    private void removeTaggedProjectiles(final NamespacedKey key, final UUID ownerId) {
        if (activeWorld == null || key == null) {
            return;
        }
        final String ownerText = ownerId == null ? null : ownerId.toString();
        for (final Entity entity : new ArrayList<>(activeWorld.getEntities())) {
            if (!(entity instanceof Projectile projectile)) {
                continue;
            }
            final var pdc = projectile.getPersistentDataContainer();
            if (!pdc.has(key, PersistentDataType.STRING)) {
                continue;
            }
            if (ownerText != null && !ownerText.equals(pdc.get(key, PersistentDataType.STRING))) {
                continue;
            }
            projectile.remove();
        }
    }

    /** Removes live Clown thrown TNT items owned by {@code ownerId} (or all when null) and their holograms. */
    private void removeClownBallsOwnedBy(final UUID ownerId) {
        final String ownerText = ownerId == null ? null : ownerId.toString();
        final Iterator<UUID> iterator = clownBallExplodeAt.keySet().iterator();
        while (iterator.hasNext()) {
            final UUID itemId = iterator.next();
            final Entity entity = Bukkit.getEntity(itemId);
            if (entity == null) {
                removeClownBallHologram(itemId);
                iterator.remove();
                continue;
            }
            final String rawOwner = entity.getPersistentDataContainer()
                    .get(clownBallKey, PersistentDataType.STRING);
            if (ownerText == null || ownerText.equals(rawOwner)) {
                removeClownBallHologram(itemId);
                if (entity.isValid()) {
                    entity.remove();
                }
                iterator.remove();
            }
        }
    }

    /** Cancels every pending volley shot and forgets all volley state for Rainbow + Space Blaster family (round end / cleanup / stop). */
    protected void cancelRainbowVolleys() {
        for (final BukkitTask task : rainbowVolleyTasks) {
            cancelTask(task);
        }
        rainbowVolleyTasks.clear();
        rainbowVolleyInFlight.clear();
        rainbowVolleyTokens.clear();
        rainbowVolleyNextAt.clear();
    }

    /** Mutes the equip sound of the four armour slots of a rainbow-armoured zombie. */
    private static void muteRainbowArmorEquipSounds(final EntityEquipment equipment) {
        muteEquipSound(equipment, EquipmentSlot.HEAD);
        muteEquipSound(equipment, EquipmentSlot.CHEST);
        muteEquipSound(equipment, EquipmentSlot.LEGS);
        muteEquipSound(equipment, EquipmentSlot.FEET);
    }

    /** Replaces one equipment slot's item with the same item minus its equip sound. */
    private static void muteEquipSound(final EntityEquipment equipment, final EquipmentSlot slot) {
        final ItemStack item = equipment.getItem(slot);
        if (item == null || item.getType().isAir()) {
            return;
        }
        final ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasEquippable()) {
            return;
        }
        muteEquipSound(meta);
        item.setItemMeta(meta);
        equipment.setItem(slot, item);
    }

    /**
     * Silences an item's {@code equippable.equip_sound} using the API-appropriate
     * value from {@link SoundCompat} (intentionally_empty on 26.1.x–26.3, an
     * inlined zombiesaa:silent sound on 26.4+). The item stays a normal, valid
     * armour piece (slot / model / allowed entities untouched).
     */
    private static void muteEquipSound(final ItemMeta meta) {
        if (meta == null || !meta.hasEquippable()) {
            return;
        }
        final EquippableComponent equippable = meta.getEquippable();
        SoundCompat.muteEquipSound(equippable);
        meta.setEquippable(equippable);
    }

    /**
     * Mega Blob / Mega Magma 7-stage death split (user live data 2026-12-19
     * 18:2x, {@code docs/AA_MegaBlob分裂7阶段.md}): NBT Size
     * 23 → 15 → 11 → 7 → 3 → 1 → 0, HP 900 / 324 / 144 / 64 / 16 / 4 / 1,
     * 2–4 children per death, Size 0 is terminal (no further split).
     *
     * <p>Children are spawned as the family kind ({@code BLOB} for Mega Blob,
     * {@code MAGMA_BLOB} for Mega Magma) and flagged in {@link #megaChainCubes}
     * so they continue the chain instead of taking the small-blob growth path.
     * Every child is PDC-tagged by {@link #spawnZombieAt}, tracked, added to
     * {@code remainingZombies} in the same tick (so the round cannot clear
     * early) and removed by {@link #clearZombies()} on cleanup. Mega Magma
     * stages also get the documented {@code (Size+1)×3} armour.</p>
     *
     * <p>Small {@code blob}/{@code magma_blob} and this chain are decoupled: a
     * king's children are flagged and never grow; an ordinary blob grows from
     * Size 0 to its cap (Slime 8 / Magma 9, task-37) and never splits. Paper's
     * own delayed split ({@code SlimeSplitEvent}) is still cancelled for every
     * tagged cube.</p>
    *
    * <p>2026-12-20 15:14 cascade fix: a split child is only spawned at a column
    * validated by {@link #findCubeSpace(Location, int)} — first the preferred
    * ring spot around the dead cube, then {@link #SPLIT_CHILD_SEARCH_RADII}
    * around {@code base} (8 directions). No validated column means the child is
    * skipped completely (no spawn, no {@code remainingZombies} increment, no
    * {@link #megaChainCubes} flag). Kings and chain children that die from an
    * environmental cause (suffocation, cramming, fall, void, fire, ...) never
    * split again; only combat kills continue the 7-stage chain. The children's
    * spawn velocity is horizontal only (Y = 0).</p>
     */
    protected void splitCubeOnDeath(final ZombieKind kind, final LivingEntity dead) {
        if (dead == null) {
            return;
        }
        final UUID deadId = dead.getUniqueId();
        final boolean chainChild = megaChainCubes.remove(deadId);
        // Lineage bookkeeping (2026-12-21 22:2x): for a chain child this is the
        // Mega king's UUID; for the king itself it is null and the king becomes
        // the lineage root. Removed here because this cube is dead either way.
        final UUID previousLineageRoot = chainLineageRoot.remove(deadId);
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        if (!chainChild && !CubeSplitRules.splitsOnDeath(kind)) {
            return; // only the kings + their flagged chain children split
        }
        // 2026-12-20 15:14 incident (17,913 suffocation + 1,506 cramming deaths):
        // a king or chain child that died from the environment must not split
        // again, or every suffocating child spawns 2–4 more children inside the
        // same wall. The chain flag was already removed above. Combat kills
        // (player weapons, Iron Golem melee, projectiles, ...) keep the chain.
        final EntityDamageEvent.DamageCause deathCause = splitDeathCause(dead);
        if (isEnvironmentalDeathCause(deathCause)) {
            plugin.getLogger().fine("[cube] " + kind.id() + " at " + dead.getLocation()
                    + " died from " + deathCause + " (environmental); split skipped");
            return;
        }
        if (!CubeMobCompat.isCube(dead)) {
            return; // covers both Slime and MagmaCube on every supported version
        }
        // The cube getSize() is internal (1..127), i.e. NBT Size + 1 (on
        // 26.1.x Slime#getSize, on 26.2+ AbstractCubeMob#getSize; the compat
        // bridge hides that). Every CubeSplitRules table uses the NBT Size. In
        // particular an NBT Size-0 cube reads back as 1: without this conversion
        // nextSplitSize(1) returned 0 and re-created API-size-1 children forever.
        final int parentSize = CubeSplitRules.nbtSize(CubeMobCompat.getApiSize(dead));
        if (parentSize <= CubeSplitRules.TERMINAL_SIZE) {
            return;
        }
        final int childSize = CubeSplitRules.nextSplitSize(parentSize);
        if (childSize < 0) {
            return; // terminal stage (Size 0), or a size that is not on the chain
        }
        // 2026-12-21 22:2x user: "岩浆怪 史莱姆分裂仍未修复 ... 还在有丝分裂".
        // First the hard lineage budget: every cube ever born from this king
        // (all generations) is counted; once MAX_CHAIN_DESCENDANTS is reached
        // the dying cube simply dies — no child, no remainingZombies change, so
        // the round still clears. This is what actually ends the multiplication
        // (the live-only cap below could never bound the total kills).
        final UUID lineageRoot = previousLineageRoot != null ? previousLineageRoot : deadId;
        final int alreadyBorn = chainLineageSpawned.getOrDefault(lineageRoot, 0);
        final int remainingBudget = CubeSplitRules.MAX_CHAIN_DESCENDANTS - alreadyBorn;
        if (remainingBudget <= 0) {
            plugin.getLogger().fine("[cube] " + kind.id() + " at " + dead.getLocation()
                    + " split skipped: lineage budget "
                    + CubeSplitRules.MAX_CHAIN_DESCENDANTS + " exhausted");
            return;
        }
        // Live-population cap [remake]: once this many chain cubes (king +
        // flagged children) are alive, the remaining splits of this death are
        // skipped and the dying cube just dies normally.
        if (liveChainCubes() >= CubeSplitRules.MAX_LIVE_CHAIN_CUBES) {
            plugin.getLogger().fine("[cube] " + kind.id() + " at " + dead.getLocation()
                    + " split skipped: live chain cube cap "
                    + CubeSplitRules.MAX_LIVE_CHAIN_CUBES + " reached");
            return;
        }
        final boolean magmaFamily = kind == ZombieKind.MEGA_MAGMA || kind == ZombieKind.MAGMA_BLOB;
        final ZombieKind childKind = magmaFamily ? ZombieKind.MAGMA_BLOB : ZombieKind.BLOB;
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        // 2026-12-21 22:2x: fixed 2 children per death (was the vanilla 2–4
        // roll), trimmed by the remaining lineage budget.
        final int count = Math.min(CubeSplitRules.CHILDREN_PER_SPLIT, remainingBudget);
        final Location base = dead.getLocation().clone();
        final double childHealth = CubeSplitRules.splitHealth(childSize);
        final AttributeInstance parentAttackAttr = dead.getAttribute(Attribute.ATTACK_DAMAGE);
        final double parentAttack = parentAttackAttr != null ? parentAttackAttr.getValue() : kind.attackDamage();
        // attackOverride must be > 0 to be applied, so a terminal size-0 child
        // gets a negligible 0.01 instead of falling back to the full kind value.
        final double childAttack = Math.max(0.01,
                CubeSplitRules.scaledAttackDamage(parentAttack, parentSize, childSize));
        int spawned = 0;
        int skipped = 0;
        final Set<String> usedSplitColumns = new HashSet<>();
        for (int i = 0; i < count; i++) {
            final double angle = Math.PI * 2.0 * i / count + random.nextDouble() * 0.6;
            final double radius = 0.3 + random.nextDouble() * 0.6;
            final Location childLocation = base.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);
            // 2026-12-20 15:14 incident: NEVER spawn at an unvalidated location.
            // The preferred ring spot is used when findCubeSpace accepts it;
            // otherwise the search fans out around `base`. No column at all ->
            // skip the child completely: no spawn, no remaining-zombie count and
            // no chain flag, so it can never suffocate and split again.
            final Location safeChild = findSplitChildSpace(base, childLocation, childSize, usedSplitColumns);
            if (safeChild == null) {
                skipped++;
                continue;
            }
            final LivingEntity child = spawnZombieAt(childKind, safeChild, childSize, childHealth, childAttack);
            if (child == null) {
                continue;
            }
            if (liveChainCubes() > CubeSplitRules.MAX_LIVE_CHAIN_CUBES) {
                // Another split in the same tick filled the cap: drop this one.
                zombies.remove(child.getUniqueId());
                if (child.isValid()) {
                    child.remove();
                }
                continue;
            }
            // Flag the chain child and make sure it never takes the growth path.
            megaChainCubes.add(child.getUniqueId());
            chainLineageRoot.put(child.getUniqueId(), lineageRoot);
            cubeNextGrowAt.remove(child.getUniqueId());
            cubeGrowAttempts.remove(child.getUniqueId());
            if (magmaFamily) {
                // G-07: same as the king -- vanilla ARMOR stays 0; the custom
                // (Size+1)×3 armour reduction is applied by
                // GameManager.applySessionArmorRules.
                final AttributeInstance armor = child.getAttribute(Attribute.ARMOR);
                if (armor != null) {
                    armor.setBaseValue(0.0);
                }
            }
            // Count the child FIRST: spawnZombieAt already put it in `zombies`,
            // so an uncounted tracked child would be a leak. If the counter
            // refuses, undo the spawn.
            if (!session.addRemainingZombies(1)) {
                zombies.remove(child.getUniqueId());
                removeChaglugluCarrier(child.getUniqueId());
                megaChainCubes.remove(child.getUniqueId());
                chainLineageRoot.remove(child.getUniqueId());
                if (child.isValid()) {
                    child.remove();
                }
                continue;
            }
            // The child is accepted and counted in remainingZombies -> it uses
            // one unit of the lineage budget.
            chainLineageSpawned.merge(lineageRoot, 1, Integer::sum);
            // Vanilla-like pop, horizontal only: the old +0.22 upward kick pushed
            // children into ceilings/walls (suffocation). Keep the small outward
            // nudge along the ground.
            child.setVelocity(new Vector(Math.cos(angle) * 0.18, 0.0, Math.sin(angle) * 0.18));
            spawned++;
        }
        if (skipped > 0) {
            plugin.getLogger().fine("[cube] split of " + kind.id() + " at " + base + " (child size "
                    + childSize + "): spawned " + spawned + ", skipped " + skipped + " of " + count
                    + " child(ren) — no validated column");
        }
        if (spawned > 0) {
            playWorldSound(base, magmaFamily
                            ? Sound.ENTITY_MAGMA_CUBE_SQUISH_SMALL : Sound.ENTITY_SLIME_SQUISH_SMALL,
                    0.55f, 0.9f + random.nextFloat() * 0.25f);
        }
        if (spawned > 0 || skipped > 0) {
            plugin.getLogger().fine("[cube] split " + kind.id() + " size " + parentSize + " -> "
                    + childSize + ": spawned=" + spawned + " skipped=" + skipped
                    + " live=" + liveChainCubes() + " lineageBorn="
                    + chainLineageSpawned.getOrDefault(lineageRoot, 0));
        }
    }

    /**
     * Number of live Mega-chain cubes (the two kings plus every flagged chain
     * child) currently tracked. Used by the 2026-12-21 server-safety cap in
     * {@link #splitCubeOnDeath}.
     */
    private int liveChainCubes() {
        int count = 0;
        for (final TrackedZombie tracked : zombies.values()) {
            final ZombieKind kind = tracked.kind();
            if (kind == ZombieKind.MEGA_BLOB || kind == ZombieKind.MEGA_MAGMA) {
                count++;
            } else if (megaChainCubes.contains(tracked.entity() == null
                    ? null : tracked.entity().getUniqueId())) {
                count++;
            }
        }
        return count;
    }

    /**
     * Candidate radii (blocks from the dying cube's feet) tried in the eight
     * compass directions when the preferred split spot has no room. 0.5–4.0
     * covers the block columns around {@code base} that still lie inside a Mega
     * king's validated 13×13 footprint for the size-15 children, and further out
     * for the smaller stages.
     */
    private static final double[] SPLIT_CHILD_SEARCH_RADII = {0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 4.0};

    /**
     * Validated spawn column for one split child (2026-12-20 15:14 cascade fix):
     * the preferred ring spot around the dead cube when
     * {@link #findCubeSpace(Location, int)} accepts it, otherwise eight compass
     * directions at {@link #SPLIT_CHILD_SEARCH_RADII}. Columns already handed to
     * an earlier child of the same split are skipped so the 2–4 children do not
     * all pile onto one fallback column. Returns {@code null} when nothing fits
     * — the caller then skips the child instead of spawning it in a wall.
     */
    private Location findSplitChildSpace(final Location base, final Location preferred,
                                         final int childSize, final Set<String> usedColumns) {
        final Location first = findCubeSpace(preferred, childSize);
        if (first != null && usedColumns.add(splitColumnKey(first))) {
            return first;
        }
        for (final double radius : SPLIT_CHILD_SEARCH_RADII) {
            for (int dir = 0; dir < 8; dir++) {
                final double heading = Math.PI * 2.0 * dir / 8.0;
                final Location candidate = base.clone().add(
                        Math.cos(heading) * radius, 0.0, Math.sin(heading) * radius);
                final Location safe = findCubeSpace(candidate, childSize);
                if (safe != null && usedColumns.add(splitColumnKey(safe))) {
                    return safe;
                }
            }
        }
        return null;
    }

    /** Block-column key (block X/Y/Z) used to keep one split's children apart. */
    private static String splitColumnKey(final Location location) {
        return (int) Math.floor(location.getX()) + ":" + (int) Math.floor(location.getY())
                + ":" + (int) Math.floor(location.getZ());
    }

    /** The last damage cause that killed {@code dead}, or null when unknown. */
    private static EntityDamageEvent.DamageCause splitDeathCause(final LivingEntity dead) {
        final EntityDamageEvent last = dead.getLastDamageCause();
        return last == null ? null : last.getCause();
    }

    /**
     * Causes that count as an environmental (non-combat) death: a Mega Blob /
     * Mega Magma king or chain child dying this way must never split (the
     * 2026-12-20 15:14 cascade was driven by SUFFOCATION and CRAMMING deaths).
     * Combat kills (ENTITY_ATTACK, PROJECTILE, ...) and unknown causes keep the
     * normal 7-stage split.
     */
    private static boolean isEnvironmentalDeathCause(final EntityDamageEvent.DamageCause cause) {
        if (cause == null) {
            return false;
        }
        switch (cause) {
            case SUFFOCATION:
            case DROWNING:
            case FALL:
            case VOID:
            case CRAMMING:
            case STARVATION:
            case FIRE_TICK:
            case FIRE:
            case LAVA:
            case HOT_FLOOR:
            case CAMPFIRE:
            case MELTING:
            case FREEZE:
            case DRYOUT:
            case CONTACT:
            case FLY_INTO_WALL:
            case FALLING_BLOCK:
            case WORLD_BORDER:
            case SUICIDE:
            case KILL:
                return true;
            default:
                return false;
        }
    }

    /**
     * Task-37 ordinary small-blob growth: a Slime Blob grows NBT Size
     * 0→1→…→8 (150 HP full) and a Magma Blob 0→1→…→9 (250 HP full, defense
     * 3→30), one size per stage within ~25 s via
     * {@link CubeSplitRules#growthDelayMillis(ZombieKind, int)}. Each stage
     * updates size/hitbox, MAX_HEALTH + current health, ATTACK_DAMAGE,
     * MOVEMENT_SPEED and ARMOR (defense) together; melee knockback is derived
     * from the current size in tickSlimeWalking. Mega chain children and the
     * fixed Molten-summoned Magma Cube are flagged and never grow here. Called
     * from maintainZombies when the scheduled time has come.
     */
    protected void growCube(final TrackedZombie tracked, final LivingEntity entity, final long now) {
        final UUID id = entity.getUniqueId();
        if (!CubeMobCompat.isCube(entity)) {
            cubeNextGrowAt.remove(id);
            return;
        }
        final ZombieKind kind = tracked.kind();
        if (!CubeSplitRules.grows(kind) || megaChainCubes.contains(id) || fixedMagmaCubes.contains(id)) {
            // Chain children and fixed Magma Cubes never follow growth curves.
            cubeNextGrowAt.remove(id);
            cubeGrowAttempts.remove(id);
            return;
        }
        final int currentSize = CubeSplitRules.nbtSize(CubeMobCompat.getApiSize(entity));
        final int next = CubeSplitRules.nextGrowthSize(kind, currentSize);
        if (next < 0) {
            cubeNextGrowAt.remove(id);
            cubeGrowAttempts.remove(id);
            return;
        }
        // 2026-12-22 user rule: the official server has no custom suffocation
        // check, so growth is never delayed/blocked by a footprint scan. The
        // cube simply grows at its current position; the old findCubeSpace +
        // retry-budget path made blobs stop before their maximum size.
        final double healthBefore = entity.getHealth();
        final AttributeInstance oldMaxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
        final double oldMaxHealthValue = oldMaxHealth != null
                ? oldMaxHealth.getBaseValue() : healthBefore;
        cubeGrowAttempts.remove(id);
        // setSize resets vanilla size-derived stats; apply our overrides after it.
        CubeMobCompat.setApiSize(entity, CubeSplitRules.apiSize(next));
        final double maxHp = CubeSplitRules.growthHealth(kind, next);
        final AttributeInstance maxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(maxHp);
        }
        // 2026-12-22: do NOT refill the cube. Keep missing HP and only add the
        // HP gained by this growth step (e.g. 50/100 -> 90/140 for +40 max).
        entity.setHealth(CubeSplitRules.healthAfterGrowth(
                healthBefore, oldMaxHealthValue, maxHp));
        final AttributeInstance attack = entity.getAttribute(Attribute.ATTACK_DAMAGE);
        if (attack != null) {
            attack.setBaseValue(CubeSplitRules.growthAttackDamage(kind, next));
        }
        final AttributeInstance movementSpeed = entity.getAttribute(Attribute.MOVEMENT_SPEED);
        if (movementSpeed != null) {
            movementSpeed.setBaseValue(CubeSplitRules.growthSpeed(kind, next));
        }
        // Task-37 defense: Slime 0 at every stage; Magma 3 + 3×Size -> 30 at
        // Size 9. Ordinary ARMOR path (GameManager.applySessionArmorRules)
        // reads this attribute and applies flat-1.8 reduction (max 80%).
        final AttributeInstance armor = entity.getAttribute(Attribute.ARMOR);
        if (armor != null) {
            armor.setBaseValue(CubeSplitRules.growthDefensePoints(kind, next));
        }
        if (CubeSplitRules.nextGrowthSize(kind, next) >= 0) {
            cubeNextGrowAt.put(id, now + CubeSplitRules.growthDelayMillis(kind, next));
        } else {
            cubeNextGrowAt.remove(id);
            cubeGrowAttempts.remove(id);
        }
        playWorldSound(entity.getLocation(), kind == ZombieKind.MAGMA_BLOB
                        ? Sound.ENTITY_MAGMA_CUBE_SQUISH : Sound.ENTITY_SLIME_SQUISH,
                0.4f, 0.75f + next * 0.12f);
    }

    /**
     * M5 (16:0x): Worm Zombie death → one Earthworm, the small baby-zombie
     * variant with the Sandworm head (appearance id {@code earthworm}).
     * Spawned synchronously at the death location (also when it dies inside a
     * window), tracked with the session PDC and counted in remainingZombies
     * like a split child, so the round cannot clear before it is killed.
     * Earthworms are ordinary tracked zombies and do not spawn anything
     * themselves.
     */
    protected void spawnWormVariant(final ZombieKind kind, final LivingEntity dead) {
        if (session == null || session.getPhase() != GamePhase.RUNNING || dead == null) {
            return;
        }
        if (kind != ZombieKind.WORM_ZOMBIE) {
            return;
        }
        final Location base = dead.getLocation().clone();
        final LivingEntity worm = spawnZombieAt(ZombieKind.EARTHWORM, base, -1, -1.0, -1.0);
        if (worm == null) {
            return;
        }
        if (!session.addRemainingZombies(1)) {
            zombies.remove(worm.getUniqueId());
            removeChaglugluCarrier(worm.getUniqueId());
            if (worm.isValid()) {
                worm.remove();
            }
            return;
        }
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        worm.setVelocity(new Vector((random.nextDouble() - 0.5) * 0.15, 0.12,
                (random.nextDouble() - 0.5) * 0.15));
    }

    /**
     * Paper's own late split ({@code SlimeSplitEvent}, fired ~20 ticks after
     * death from {@code tickDeath} → {@code remove}) must NOT run for our
     * tagged cube mobs: {@link #splitCubeOnDeath(ZombieKind, LivingEntity)}
     * has already spawned this round's tracked children synchronously.
     * Letting vanilla run too would split the same death twice and its
     * children would carry no PDC (untracked by our weapons and cleanup).
     * Checked on the PDC rather than on the {@code zombies} map (the parent is
     * already untracked at split time); this also covers a death that is
     * completed after the session was cleaned up. Non-tagged slimes (if any)
     * are untouched.
     */
    public void handleSlimeSplit(final SlimeSplitEvent event) {
        // Route through EntityEvent#getEntity(): SlimeSplitEvent's own
        // covariant getter returns Slime on 26.1.x but AbstractCubeMob on
        // 26.2+, so its descriptor must not be referenced statically.
        final Entity entity = CubeMobCompat.slimeSplitEntity(event);
        if (entity == null) {
            return;
        }
        if (entity.getPersistentDataContainer().has(zombieKey, PersistentDataType.STRING)) {
            event.setCancelled(true);
        }
    }

    // --------------------------------------- 2026-12-20 G-04 / G-05 explosions
    // Charged Creeper detonation + Ghast triple fireballs. The vanilla
    // explosion is cancelled in ExplosionPrimeEvent, so neither attack can
    // break the fixed AA map or start fires. Player damage is applied with
    // Player#damage(amount, sessionZombie) so it runs through the existing
    // GameManager.handleEntityDamage (lethal -> existing downPlayer, otherwise
    // normal health loss). Every number is an explicit [remake] in
    // FireballRules (no published AA data for either attack).

    /**
     * ExplosionPrimeEvent (HIGHEST): takes over every explosion that belongs
     * to this session.
     * <ul>
     *   <li>A fireball tagged by {@link #tickGhastVolleys()} (PDC): cancel the
     *       vanilla explosion unconditionally — even after its Ghast died, the
     *       session ended or cleanup is running — and while RUNNING apply
     *       {@link FireballRules#ghastFireballDamage} to players around it.</li>
     *   <li>A tracked {@link ZombieKind#CHARGED_CREEPER}: cancel the vanilla
     *       explosion (no blocks, no fire, no uncontrolled entity damage). While
     *       RUNNING it detonates through {@link #detonateChargedCreeper}:
     *       players within {@link FireballRules#CREEPER_EXPLOSION_RADIUS} take
     *       {@link FireballRules#creeperExplosionDamage}, then the creeper is
     *       removed and settled like a no-killer death (never a player kill).
     *       In any other phase the vanilla swell simply resets.</li>
     * </ul>
     * Because the event is cancelled, the vanilla block-destruction, fire and
     * entity-damage stages never run for these two attacks.
     */
    public void handleExplosionPrime(final ExplosionPrimeEvent event) {
        if (event == null || event.getEntity() == null) {
            return;
        }
        final Entity entity = event.getEntity();
        if (entity instanceof final Fireball fireball && isGhastFireball(fireball)) {
            event.setCancelled(true);
            if (session != null && !cleaningUp && session.getPhase() == GamePhase.RUNNING) {
                detonateGhastFireball(fireball);
            }
            return;
        }
        if (entity instanceof final Fireball fireball && isBlazeFireball(fireball)) {
            // Task-35 PENDING_AUTHORITY Blaze path (default OFF): only a
            // tagged Blaze fireball created by the enabled placeholder path
            // reaches here. Still cancel any such vanilla terrain explosion.
            event.setCancelled(true);
            if (session != null && !cleaningUp && session.getPhase() == GamePhase.RUNNING) {
                detonateBlazeFireball(fireball);
            }
            return;
        }
        if (session == null || cleaningUp) {
            return;
        }
        final TrackedZombie tracked = zombies.get(entity.getUniqueId());
        if (tracked == null || tracked.kind() != ZombieKind.CHARGED_CREEPER) {
            return;
        }
        event.setCancelled(true);
        if (session.getPhase() == GamePhase.RUNNING && entity instanceof final LivingEntity creeper) {
            detonateChargedCreeper(creeper);
        }
    }

    /**
     * Belt-and-braces {@code EntityExplodeEvent} (HIGHEST): if an explosion
     * owned by the session (tracked zombie, our tagged Ghast fireball or a
     * tracked-zombie-owned projectile) ever reaches the vanilla block stage,
     * strip its block list and yield. {@link #handleExplosionPrime} already
     * cancels these explosions before this event can fire.
     */
    public void handleEntityExplode(final EntityExplodeEvent event) {
        if (event == null || event.getEntity() == null) {
            return;
        }
        if (isSessionExplosionSource(event.getEntity())) {
            event.blockList().clear();
            event.setYield(0.0f);
        }
    }

    /**
     * Task-36 (2026-12-20): a Charged Creeper struck by a player weapon
     * detonates immediately instead of taking ordinary hit damage. Every
     * firearm / skill / chain / Flamethrower / Puncher-splash route settles
     * through {@link #damageZombieFromSession}; catching both overloads here
     * prevents the base damage, Insta-Kill kill reward and death path from
     * running after the self-detonation. Direct Knife/Puncher melee arrives
     * through {@code GameManager.handleEntityDamageByEntity}, which calls
     * {@link #detonateChargedCreeperOnPlayerHit(LivingEntity)} too.
     */
    @Override
    public void damageZombieFromSession(final LivingEntity target, final Player attacker,
                                        final double amount) {
        if (attacker != null && session != null
                && session.getPlayer(attacker.getUniqueId()) != null
                && detonateChargedCreeperOnPlayerHit(attacker, target)) {
            return;
        }
        super.damageZombieFromSession(target, attacker, amount);
    }

    /** Bypass-carrying overload; see {@link #damageZombieFromSession(LivingEntity, Player, double)}. */
    @Override
    public void damageZombieFromSession(final LivingEntity target, final Player attacker,
                                        final double amount, final double armorBypassAmount) {
        if (attacker != null && session != null
                && session.getPlayer(attacker.getUniqueId()) != null
                && detonateChargedCreeperOnPlayerHit(attacker, target)) {
            return;
        }
        super.damageZombieFromSession(target, attacker, amount, armorBypassAmount);
    }

    /**
     * Triggers the Charged Creeper fuse when {@code target} is a live tracked
     * {@link ZombieKind#CHARGED_CREEPER}; returns true when the hit was taken
     * over by the fuse (RUNNING session, live tracked victim).
     *
     * <p>2026-12-21 20:4x user ("苦力怕不会是瞬爆 而是要执行动画且动画不可像原版
     * 被打断"): a player hit no longer detonates instantly — it lights the
     * uninterruptible vanilla fuse ({@link #igniteChargedCreeper}), the
     * swelling animation plays for 1.5 s and the blast is applied by
     * {@link #detonateChargedCreeper} when the vanilla explosion primes. The
     * hit damage is swallowed for the whole fuse, so shooting the creeper can
     * never interrupt or shorten the animation.</p>
     */
    protected boolean detonateChargedCreeperOnPlayerHit(final LivingEntity target) {
        if (target == null || session == null || cleaningUp
                || session.getPhase() != GamePhase.RUNNING
                || !target.isValid() || target.isDead()) {
            return false;
        }
        final TrackedZombie tracked = zombies.get(target.getUniqueId());
        if (tracked == null || tracked.kind() != ZombieKind.CHARGED_CREEPER) {
            return false;
        }
        igniteChargedCreeper(target);
        return true;
    }

    /**
     * Player-hit entry with the 2026-12-22 knockback rule: the fuse's damage
     * remains swallowed (so killing it can never shorten/cancel the 1.5 s
     * animation), but every subsequent hit while it is lit applies a horizontal
     * push away from the attacker. Fast weapons can therefore kite it without
     * resetting the fuse.
     */
    protected boolean detonateChargedCreeperOnPlayerHit(final Player attacker,
                                                        final LivingEntity target) {
        if (target == null) {
            return false;
        }
        final TrackedZombie tracked = zombies.get(target.getUniqueId());
        if (tracked == null || tracked.kind() != ZombieKind.CHARGED_CREEPER) {
            return false;
        }
        if (attacker != null && isChargedCreeperFuseLit(target)) {
            applyKnockback(attacker, target, CHARGED_CREEPER_REPEL_STRENGTH);
        }
        return detonateChargedCreeperOnPlayerHit(target);
    }

    private static boolean isChargedCreeperFuseLit(final LivingEntity target) {
        return target instanceof org.bukkit.entity.Creeper creeper
                && (creeper.isIgnited() || creeper.getFuseTicks() > 0);
    }

    /**
     * 2026-12-21 20:4x user: lights the Charged Creeper's vanilla swelling fuse
     * (max swell 30 ticks / 1.5 s) once. Already-ignited creepers are left
     * untouched, so the fuse can never be restarted or extended. Vanilla
     * {@code Creeper#ignite()} sets the ignited flag that forces the swell
     * direction to +1 every tick (the fuse runs to the end even if the player
     * walks away), and the swelling sound/visual are the vanilla ones. When
     * the swell reaches max the vanilla explosion primes, which
     * {@link #handleExplosionPrime} cancels and turns into our player-only
     * {@link #detonateChargedCreeper} blast (no blocks, no fire, no chain).</p>
     */
    private void igniteChargedCreeper(final LivingEntity creeper) {
        if (creeper == null || session == null || cleaningUp
                || session.getPhase() != GamePhase.RUNNING
                || !creeper.isValid() || creeper.isDead()) {
            return;
        }
        final TrackedZombie tracked = zombies.get(creeper.getUniqueId());
        if (tracked == null || tracked.kind() != ZombieKind.CHARGED_CREEPER) {
            return;
        }
        if (!(creeper instanceof org.bukkit.entity.Creeper vanillaCreeper)) {
            // Not a vanilla Creeper body (should not happen): fall back to the
            // old immediate blast so a hit can never be lost.
            detonateChargedCreeper(creeper);
            return;
        }
        if (vanillaCreeper.isIgnited()) {
            return; // fuse already lit: never reset / extend / interrupt it
        }
        // A fresh fuse: (re)start the vanilla swell from 0 so the full 1.5 s
        // swelling animation is always shown, then light the uninterruptible
        // fuse (isIgnited() forces swellDir = +1 every tick).
        vanillaCreeper.setMaxFuseTicks(CHARGED_CREEPER_FUSE_TICKS);
        vanillaCreeper.setFuseTicks(0);
        vanillaCreeper.ignite();
        // The swelling animation stays in place: zero its AI movement speed
        // without touching KNOCKBACK_RESISTANCE. Hits while lit are swallowed
        // as damage (uninterruptible fuse) but detonateChargedCreeperOnPlayerHit
        // applies a manual horizontal push, so fast weapons can still move it.
        final AttributeInstance speed = vanillaCreeper.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null) {
            speed.setBaseValue(0.0);
        }
        vanillaCreeper.getPathfinder().stopPathfinding();
        final Vector current = vanillaCreeper.getVelocity();
        vanillaCreeper.setVelocity(new Vector(0.0, current.getY(), 0.0));
    }

    /** True for a tagged Ghast fireball, a tracked zombie or a tracked-zombie-owned projectile. */
    private boolean isSessionExplosionSource(final Entity entity) {
        if (entity == null) {
            return false;
        }
        if (entity instanceof final Fireball fireball && isGhastFireball(fireball)) {
            return true;
        }
        if (zombies.containsKey(entity.getUniqueId()) || isZombieOrOwnedProjectile(entity)) {
            return true;
        }
        return entity instanceof final Projectile projectile
                && projectile.getShooter() instanceof final Entity shooter
                && zombies.containsKey(shooter.getUniqueId());
    }

    /** True for a fireball spawned by {@link #tickGhastVolleys()} (PDC tag survives its shooter's death). */
    protected boolean isGhastFireball(final Projectile projectile) {
        return projectile != null
                && projectile.getPersistentDataContainer().has(ghastFireballKey, PersistentDataType.BYTE);
    }

    /** True for a task-35 Blaze fireball tagged by {@link #fireBlazeFireball}. */
    protected boolean isBlazeFireball(final Projectile projectile) {
        return projectile != null
                && projectile.getPersistentDataContainer().has(blazeFireballKey, PersistentDataType.STRING);
    }

    /**
     * 1-tick Ghast volley scheduler (gap G-05). For every living tracked
     * {@link ZombieKind#GHAST}: when no volley is in progress and its [remake]
     * 4.5 s cooldown elapsed, fire three non-incendiary, PDC-tagged
     * {@link LargeFireball}s 4 ticks apart at the nearest living participant
     * within [remake] 48 blocks. A due volley with no target in range fires
     * nothing and retries after 250 ms. Dead / removed Ghasts are pruned here
     * and in {@link #clearZombies()}; the task itself is cancelled in
     * {@code cleanupSession} / {@code abortSetup} / {@code shutdown}.
     *
     * <p>2026-12-20 15:1x clarification ("恶魂应当能够看向玩家"): the same 1-tick
     * loop also turns every living tracked Ghast's body yaw toward the nearest
     * living player via {@link #lookGhastAtPlayer(org.bukkit.entity.Ghast)},
     * before the volley cooldown checks, so the Ghast keeps facing the player
     * between volleys. Looking does not affect aiming: fireGhastFireball()
     * uses an eye -> target vector, never the entity rotation.</p>
     */
    protected void tickGhastVolleys() {
        if (session == null || cleaningUp || activeWorld == null) {
            return;
        }
        if (session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final long now = System.currentTimeMillis();
        // Task-39: every-tick landing cleanup for UFO drops and green dust at
        // the actual lime-pane positions while the R10+ visuals are active.
        tickUfoDropStates();
        tickUfoVisuals();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        // Drop state of Ghasts that died / were removed / are no longer tracked.
        final Iterator<Map.Entry<UUID, GhastVolleyState>> stateIterator = ghastVolleys.entrySet().iterator();
        while (stateIterator.hasNext()) {
            final Map.Entry<UUID, GhastVolleyState> entry = stateIterator.next();
            final TrackedZombie tracked = zombies.get(entry.getKey());
            final LivingEntity ghast = tracked == null ? null : tracked.entity();
            if (tracked == null || tracked.kind() != ZombieKind.GHAST || ghast == null
                    || !ghast.isValid() || ghast.isDead()) {
                stateIterator.remove();
            }
        }
        for (final Map.Entry<UUID, TrackedZombie> entry : zombies.entrySet()) {
            final TrackedZombie tracked = entry.getValue();
            if (tracked.kind() != ZombieKind.GHAST) {
                continue;
            }
            final LivingEntity ghast = tracked.entity();
            if (ghast == null || !ghast.isValid() || ghast.isDead()) {
                continue;
            }
            // 2026-12-20 15:1x clarification ("恶魂应当能够看向玩家"): this 1-tick
            // task is the tightest loop over tracked Ghasts, so the Ghast turns
            // to face the nearest living player here — BEFORE the volley
            // cooldown check below, so it keeps looking while no shot is due.
            // Looking does not affect aiming: the volley picks its victim from
            // the nearest alive player and fireGhastFireball() aims with an
            // eye -> target vector, never with the entity rotation.
            if (ghast instanceof org.bukkit.entity.Ghast ghastEntity) {
                lookGhastAtPlayer(ghastEntity);
            }
            final GhastVolleyState state = ghastVolleys.computeIfAbsent(entry.getKey(), id -> {
                final GhastVolleyState fresh = new GhastVolleyState();
                // [remake] short grace period after the Ghast is first seen.
                fresh.nextShotAt = now + FireballRules.GHAST_FIRST_VOLLEY_DELAY_MILLIS;
                fresh.nextVolleyAt = fresh.nextShotAt;
                return fresh;
            });
            if (now < state.nextShotAt) {
                continue;
            }
            final Player target = nearestAlivePlayer(ghast.getLocation());
            if (target == null || target.getWorld() != ghast.getWorld()
                    || target.getLocation().distanceSquared(ghast.getLocation())
                    > FireballRules.GHAST_TARGET_RANGE * FireballRules.GHAST_TARGET_RANGE) {
                // No living participant in range: hold fire; an interrupted volley is not resumed as damage.
                state.shotsLeft = 0;
                state.nextShotAt = now + FireballRules.GHAST_RETRY_MILLIS;
                continue;
            }
            if (state.shotsLeft <= 0) {
                if (now < state.nextVolleyAt) {
                    state.nextShotAt = state.nextVolleyAt;
                    continue;
                }
                state.shotsLeft = FireballRules.GHAST_VOLLEY_SIZE;
                state.nextVolleyAt = now + FireballRules.GHAST_VOLLEY_INTERVAL_MILLIS;
            }
            final int shotIndex = FireballRules.GHAST_VOLLEY_SIZE - state.shotsLeft;
            fireGhastFireball(ghast, target, shotIndex);
            state.shotsLeft--;
            state.nextShotAt = state.shotsLeft <= 0 ? state.nextVolleyAt
                    : now + FireballRules.GHAST_SHOT_INTERVAL_MILLIS;
        }
        // G-02 (2026-12-20): Fire Lord aura + Guardian Zombie laser ride this
        // existing 1-tick task (started with the session HUD tasks, cancelled
        // on every cleanup), so no extra Bukkit task is needed.
        tickSpecialMobs(System.currentTimeMillis());
    }

    /**
     * Turns a tracked Ghast's body yaw toward the nearest living player
     * (2026-12-20 15:1x clarification "恶魂应当能够看向玩家"). Called every tick
     * from {@link #tickGhastVolleys()} for every living tracked Ghast, before
     * the volley cooldown check.
     *
     * <p>Target: {@link #nearestAlivePlayer(Location)} — the closest online,
     * non-spectator, non-downed session participant in the Ghast's own world.
     * The look is NOT limited to the 48-block fireball range: the Ghast faces
     * the nearest player at any distance (the volley still only fires inside
     * {@link FireballRules#GHAST_TARGET_RANGE}).</p>
     *
     * <p>Formula: {@code targetYaw = (float) (Math.toDegrees(Math.atan2(
     * target.z - ghast.z, target.x - ghast.x)) - 90.0)} (Minecraft yaw:
     * 0 = +Z, 90 = -X, -90 = +X). [remake] Smooth turn like the vanilla Ghast
     * look goal: the yaw difference is wrapped into [-180, 180) and the body
     * turns at most {@link #GHAST_LOOK_MAX_YAW_STEP_DEGREES} (10°) per tick
     * toward it, then {@code ghast.setRotation(newYaw, 0.0f)}. Pitch is always
     * 0 (the vanilla Ghast look goal only turns the body yaw, and a level body
     * keeps the Dinnerbone Z-flip a clean upside-down render).</p>
     *
     * <p>No target (nobody alive in this world) or a player exactly above /
     * below the Ghast (horizontal delta ~0, yaw undefined): the current
     * facing is kept unchanged.</p>
     */
    private void lookGhastAtPlayer(final org.bukkit.entity.Ghast ghast) {
        final Location from = ghast.getLocation();
        final Player target = nearestAlivePlayer(from);
        if (target == null) {
            return;
        }
        final Location to = target.getLocation();
        final double dx = to.getX() - from.getX();
        final double dz = to.getZ() - from.getZ();
        if (dx * dx + dz * dz < 1.0e-6) {
            return;
        }
        final float targetYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        final float currentYaw = from.getYaw();
        final float delta = wrapDegrees(targetYaw - currentYaw);
        final float step = Math.max(-GHAST_LOOK_MAX_YAW_STEP_DEGREES,
                Math.min(GHAST_LOOK_MAX_YAW_STEP_DEGREES, delta));
        float newYaw = currentYaw + step;
        if (newYaw >= 180.0f) {
            newYaw -= 360.0f;
        } else if (newYaw < -180.0f) {
            newYaw += 360.0f;
        }
        ghast.setRotation(newYaw, 0.0f);
    }

    /** Wraps an angle difference in degrees into [-180, 180) so turns take the short way round. */
    private static float wrapDegrees(final float degrees) {
        float wrapped = degrees % 360.0f;
        if (wrapped >= 180.0f) {
            wrapped -= 360.0f;
        } else if (wrapped < -180.0f) {
            wrapped += 360.0f;
        }
        return wrapped;
    }

    /**
     * Spawns one tagged, non-incendiary {@link LargeFireball} from the Ghast's
     * eye toward {@code target} with the [remake] centred yaw fan of
     * {@link FireballRules#ghastSpreadYawDegrees(int)}. Shooter is the Ghast
     * (so a direct hit on a player is attributed to it and direct hits on
     * tracked zombies are already cancelled as zombie-owned projectile damage).
     */
    private void fireGhastFireball(final LivingEntity ghast, final Player target, final int shotIndex) {
        final Location eye = ghast.getEyeLocation();
        final Location aim = target.getLocation().clone().add(0.0,
                Math.max(0.2, target.getEyeHeight() * 0.5), 0.0);
        Vector direction = aim.toVector().subtract(eye.toVector());
        if (direction.lengthSquared() < 1.0e-6) {
            return;
        }
        direction.normalize();
        // [remake] deterministic yaw fan around the Y axis (-4 deg / 0 / +4 deg for 3 shots).
        final double yaw = Math.toRadians(FireballRules.ghastSpreadYawDegrees(shotIndex));
        final double cos = Math.cos(yaw);
        final double sin = Math.sin(yaw);
        direction = new Vector(direction.getX() * cos - direction.getZ() * sin, direction.getY(),
                direction.getX() * sin + direction.getZ() * cos);
        final Location spawn = eye.clone().add(
                direction.clone().multiply(FireballRules.GHAST_FIREBALL_SPAWN_OFFSET));
        final World world = ghast.getWorld();
        try {
            final LargeFireball fireball = world.spawn(spawn, LargeFireball.class, f -> {
                f.setShooter(ghast);
                f.setIsIncendiary(false);
                f.setYield((float) FireballRules.GHAST_FIREBALL_EXPLOSION_RADIUS);
                f.getPersistentDataContainer().set(ghastFireballKey, PersistentDataType.BYTE, (byte) 1);
            });
            // [remake] initial speed; vanilla fireball drag/acceleration still applies.
            fireball.setVelocity(direction.clone().multiply(FireballRules.GHAST_FIREBALL_SPEED));
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not launch Ghast fireball", ex);
        }
    }

    /**
     * Custom Ghast fireball blast (gap G-05): [remake] linear fall-off damage
     * to living participants only, explosion sound, no blocks, no fire and no
     * damage to other session zombies. The vanilla explosion is never created
     * (see {@link #handleExplosionPrime}); the fireball itself is discarded by
     * vanilla right after the cancelled prime event.
     */
    private void detonateGhastFireball(final Fireball fireball) {
        final Location center = fireball.getLocation().clone();
        final World world = center.getWorld();
        if (world == null) {
            return;
        }
        // Attribute the knock-down to the tracked Ghast while it is still
        // alive (killerDisplayName -> "Ghast"); otherwise use generic damage.
        LivingEntity shooter = null;
        final ProjectileSource source = fireball.getShooter();
        if (source instanceof final LivingEntity living && living.isValid() && !living.isDead()
                && zombies.containsKey(living.getUniqueId())) {
            shooter = living;
        }
        damagePlayersAround(center, FireballRules::ghastFireballDamage, shooter);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.25f);
    }

    /**
     * Custom Charged Creeper detonation (gap G-04 + task-21 authoritative
     * correction): fall-off player damage, explosion sound, then the creeper
     * removes itself. No blocks, no fire, no damage to other session zombies
     * and <b>no chain reaction</b> — user 2026-12-21 11:05: "爆炸时不会引发
     * 周围其他苦力怕的同步链式爆炸". Each creeper only detonates itself, whether
     * it was shot, attacked or simply walked close to a player. Paper 26.2's
     * vanilla creeper explosion ends with {@code discard(EXPLODE)} and never
     * fires EntityDeathEvent, so the accounting is settled here exactly like
     * the no-killer branch of {@link #handleEntityDeath}: remaining zombies is
     * decremented once, no player gets a kill / gold, and no power-up drop roll
     * is made.
     */
    private void detonateChargedCreeper(final LivingEntity creeper) {
        if (creeper == null || session == null || cleaningUp
                || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final UUID creeperId = creeper.getUniqueId();
        final TrackedZombie tracked = zombies.get(creeperId);
        if (tracked == null || tracked.kind() != ZombieKind.CHARGED_CREEPER
                || !creeper.isValid() || creeper.isDead()) {
            return;
        }
        final Location center = creeper.getLocation().clone();
        final World world = center.getWorld();
        if (world == null) {
            return;
        }
        final GameDifficulty difficulty = session.getDifficulty();
        final int hit = damagePlayersAround(center,
                distance -> FireballRules.creeperExplosionDamage(distance, difficulty), creeper);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.9f);
        ZombieCollisionTeams.leave(creeper);
        creeper.remove();
        settleSelfDetonated(creeperId);
        plugin.getLogger().info("[creeper] Charged Creeper detonated at " + center.getBlockX() + ","
                + center.getBlockY() + "," + center.getBlockZ() + " (radius "
                + FireballRules.CREEPER_EXPLOSION_RADIUS + "): " + hit
                + " player(s) hit; no chain reaction, vanilla blocks/fire suppressed");
    }

    /**
     * Applies a plugin-controlled blast to every living participant around
     * {@code center} with the [remake] fall-off {@code damageAt} (0 outside
     * the radius). {@link Player#setNoDamageTicks(int)} is reset to 0 right
     * before each hit so all three fireballs of a volley (4 ticks apart) —
     * and a fireball's vanilla direct hit followed by its explosion — actually
     * land for the remade numbers instead of being swallowed by the vanilla
     * hurt-immunity window. The damage call fires the normal damage events,
     * so GameManager.handleEntityDamage still turns lethal damage into the
     * existing downPlayer path. {@code damager} is the session zombie that
     * gets blamed for a knock-down (null -> generic damage, "Unknown").
     */
    private int damagePlayersAround(final Location center, final java.util.function.DoubleUnaryOperator damageAt,
                                    final Entity damager) {
        return damagePlayersAround(center, damageAt, damager, true);
    }

    /**
     * Shared player-only blast helper. When {@code resetHurtCooldown} is
     * false the normal vanilla hurt-immunity window is respected (used by
     * Clown, which must not bypass i-frames); no hit is forced through and
     * vanilla's higher-hit-replaces-lower logic leaves only the highest blast
     * of the window as the effective damage.
     */
    private int damagePlayersAround(final Location center, final java.util.function.DoubleUnaryOperator damageAt,
                                    final Entity damager, final boolean resetHurtCooldown) {
        final World world = center.getWorld();
        if (world == null || session == null) {
            return 0;
        }
        int hit = 0;
        for (final GamePlayer gp : session.getPlayers()) {
            if (gp.isDowned() || session.getPhase() != GamePhase.RUNNING) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.isDead() || player.getWorld() != world) {
                continue;
            }
            final double distance = player.getLocation().distance(center);
            final double damage = damageAt.applyAsDouble(distance);
            if (damage <= 0.0) {
                continue;
            }
            if (resetHurtCooldown) {
                player.setNoDamageTicks(0);
            }
            if (damager != null) {
                player.damage(damage, damager);
            } else {
                player.damage(damage);
            }
            hit++;
        }
        return hit;
    }

    /**
     * Settles a tracked zombie that removed itself (Charged Creeper
     * detonation): the same bookkeeping as the invalid-entity branch of
     * {@link #maintainZombies} / the no-killer branch of
     * {@link #handleEntityDeath} — drop every per-zombie state entry, decrement
     * remaining zombies while RUNNING and run the round-clear check.
     */
    private void settleSelfDetonated(final UUID zombieId) {
        final TrackedZombie tracked = zombies.remove(zombieId);
        if (tracked == null) {
            return;
        }
        nextWindowBreak.remove(zombieId);
        burnUntil.remove(zombieId);
        zombieNavNext.remove(zombieId);
        cubeNextGrowAt.remove(zombieId);
        cubeGrowAttempts.remove(zombieId);
        megaChainCubes.remove(zombieId);
        fixedMagmaCubes.remove(zombieId);
        chainLineageRoot.remove(zombieId);
        removeChaglugluCarrier(zombieId);
        clearRainbowVolleyState(zombieId);
        clearMobRangedState(zombieId, tracked.kind());
        clearUfoDropState(tracked.entity());
        ghastVolleys.remove(zombieId);
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        session.discardRemainingZombie();
        if (session.isRoundClear()) {
            onRoundCleared();
        } else {
            updateHud();
        }
    }

    // ------------------------------------ R61+ special mobs (G-02, 2026-12-20)
    // Molten Zombie death split, Da Bomb death explosion, Fire Lord burning
    // aura and Guardian Zombie periodic laser. All numbers are [remake] in
    // SpecialMobRules; every player hit goes through Player#damage(amount,
    // sessionZombie) so the existing GameManager.handleEntityDamage down
    // logic and the existing killerDisplayName attribution still apply.

    /**
     * Da Bomb death explosion (G-02; task-36 round scaling): a plugin-controlled
     * radius-4 blast with linear player damage, vanilla explosion sound +
     * smoke/flame particles. R66 baseline is 14 -> 8; damage scales 1×–2× with
     * the round via {@link SpecialMobRules#daBombRoundScale(int)} following
     * the xAlign HP anchors (R66 50 / R86 75 / R96 100 HP), giving 21 -> 12 at
     * R86 and 28 -> 16 at R96+ [remake derivation]. It does NOT create an
     * Explosion, so blocks/fire are never touched, and only participants are
     * damaged (other session zombies are never hurt). Runs after the normal
     * death accounting in {@link #handleEntityDeath}: the bomb's own kill/gold
     * has already been settled and is never repeated here.
     */
    private void detonateDaBomb(final ZombieKind kind, final LivingEntity dead) {
        if (kind != ZombieKind.DA_BOMB || dead == null || session == null
                || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Location center = dead.getLocation().clone();
        final World world = center.getWorld();
        if (world == null) {
            return;
        }
        // The bomb is already removed from `zombies` at the top of
        // handleEntityDeath; keep its display name available synchronously for
        // the knock-down attribution of this blast.
        deathKillerNames.put(dead.getUniqueId(), kind.displayName());
        final int round = session.getRound();
        final double maxDamage = SpecialMobRules.daBombMaxDamage(round);
        final double minDamage = SpecialMobRules.daBombMinDamage(round);
        final int hit;
        try {
            hit = damagePlayersAround(center,
                    distance -> SpecialMobRules.daBombExplosionDamage(distance, round), dead);
        } finally {
            deathKillerNames.remove(dead.getUniqueId());
        }
        world.spawnParticle(Particle.EXPLOSION, center.clone().add(0.0, 0.5, 0.0), 1, 0.0, 0.0, 0.0, 0.0);
        world.spawnParticle(Particle.CLOUD, center.clone().add(0.0, 0.6, 0.0), 14, 1.1, 0.6, 1.1, 0.04);
        world.spawnParticle(Particle.LARGE_SMOKE, center.clone().add(0.0, 0.8, 0.0), 8, 0.9, 0.7, 0.9, 0.03);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE,
                SpecialMobRules.DA_BOMB_SOUND_VOLUME, SpecialMobRules.DA_BOMB_SOUND_PITCH);
        plugin.getLogger().info("[bomb] Da Bomb detonated at " + center.getBlockX() + ","
                + center.getBlockY() + "," + center.getBlockZ() + " (remake radius "
                + SpecialMobRules.DA_BOMB_EXPLOSION_RADIUS + ", round " + round + ", dmg "
                + maxDamage + "->" + minDamage
                + "): " + hit + " player(s) hit; no blocks/fire/zombie damage");
    }

    /**
     * Molten Zombie death split (G-02; task-37 authority): spawn 3 small fixed
     * Magma Cubes. There is no separate {@code magma_cube} kind, so they use
     * {@link ZombieKind#MAGMA_BLOB} at fixed NBT Size 2 [remake] and are
     * flagged in {@link #fixedMagmaCubes}: 60 HP, defense 6, fast movement
     * (0.42), manual melee 2/3 and flat hit knockback 0.45 [remake], never
     * growing and never splitting. They are NOT ordinary growth blobs and NOT
     * Mega chain children. Scattered 0.4-0.8 blocks around the death spot;
     * each successful child is tracked with the session PDC and added to
     * remaining zombies FIRST (rolled back if the counter refuses), so a Molten
     * dying as the last zombie keeps the round alive until all 3 are killed.
     */
    private void spawnMoltenSplit(final ZombieKind kind, final LivingEntity dead) {
        if (kind != ZombieKind.MOLTEN_ZOMBIE || dead == null || session == null
                || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Location base = dead.getLocation().clone();
        if (base.getWorld() == null) {
            return;
        }
        final int size = SpecialMobRules.MOLTEN_SPLIT_SIZE;
        final double childHealth = CubeSplitRules.MAGMA_CUBE_HEALTH;
        final double childAttack = CubeSplitRules.MAGMA_CUBE_MELEE_DAMAGE;
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        int spawned = 0;
        for (int i = 0; i < SpecialMobRules.MOLTEN_SPLIT_COUNT; i++) {
            final double angle = SpecialMobRules.moltenSplitAngleRadians(i) + random.nextDouble() * 0.6;
            final double radius = SpecialMobRules.moltenSplitOffset(random.nextDouble());
            final Location raw = base.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);
            // Best-effort: relocate to a column that fits the child's Size 2 body
            // instead of spawning it inside a wall/window frame.
            final Location safe = findCubeSpace(raw, size);
            final LivingEntity child = spawnZombieAt(ZombieKind.MAGMA_BLOB,
                    safe != null ? safe : raw, size, childHealth, childAttack);
            if (child == null) {
                continue;
            }
            // Count the child FIRST; undo everything if the counter refuses.
            if (!session.addRemainingZombies(1)) {
                zombies.remove(child.getUniqueId());
                removeChaglugluCarrier(child.getUniqueId());
                cubeNextGrowAt.remove(child.getUniqueId());
                cubeGrowAttempts.remove(child.getUniqueId());
                clearRainbowVolleyState(child.getUniqueId());
                if (child.isValid()) {
                    child.remove();
                }
                continue;
            }
            final UUID childId = child.getUniqueId();
            fixedMagmaCubes.add(childId);
            cubeNextGrowAt.remove(childId);
            cubeGrowAttempts.remove(childId);
            // Fixed Magma Cube stats (task-37): 60 HP / defense 6 / fast 0.42.
            final AttributeInstance childSpeed = child.getAttribute(Attribute.MOVEMENT_SPEED);
            if (childSpeed != null) {
                childSpeed.setBaseValue(CubeSplitRules.MAGMA_CUBE_SPEED);
            }
            final AttributeInstance childArmor = child.getAttribute(Attribute.ARMOR);
            if (childArmor != null) {
                childArmor.setBaseValue(CubeSplitRules.MAGMA_CUBE_DEFENSE);
            }
            child.setVelocity(new Vector(Math.cos(angle) * 0.16, 0.20, Math.sin(angle) * 0.16));
            spawned++;
        }
        if (spawned > 0) {
            playWorldSound(base, Sound.ENTITY_MAGMA_CUBE_SQUISH,
                    0.55f, 0.9f + random.nextFloat() * 0.25f);
            plugin.getLogger().fine("[molten] Molten Zombie split into " + spawned + "/"
                    + SpecialMobRules.MOLTEN_SPLIT_COUNT + " fixed Magma Cube (MAGMA_BLOB kind) at Size "
                    + size + " (60 HP, defense 6)");
        }
    }

    /**
     * 1-tick scheduler for the two periodic special-mob effects (G-02), called
     * from the end of {@link #tickGhastVolleys()} so it shares the existing
     * per-session 1-tick task and is cancelled by the existing cleanup paths.
     * A newly seen Fire Lord / Guardian gets one full interval of grace before
     * its first pulse (no instant hit on spawn).
     */
    protected void tickSpecialMobs(final long now) {
        if (session == null || cleaningUp || activeWorld == null
                || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Iterator<Map.Entry<UUID, Long>> stateIterator = specialMobNextAt.entrySet().iterator();
        while (stateIterator.hasNext()) {
            final Map.Entry<UUID, Long> entry = stateIterator.next();
            final TrackedZombie tracked = zombies.get(entry.getKey());
            final LivingEntity entity = tracked == null ? null : tracked.entity();
            final boolean special = tracked != null && isPeriodicSpecialKind(tracked.kind());
            if (!special || entity == null || !entity.isValid() || entity.isDead()) {
                stateIterator.remove();
            }
        }
        // Task-35: Eye Hunter custom 1.8-style bow AI runs every tick.
        tickEyeHunters(now);
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        // Task-21: the three authoritative caster/ranged mobs now run every
        // tick through their own small state machines.
        tickChaglugluInk(now);
        tickBlazeVolleys(now);
        tickClownThrows(now);
        tickChargedCreepers(now);
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        // Snapshot the entries: a damage pulse can down the last player and
        // synchronously clear zombies / timers (game over). Iterating the live
        // map/list there would throw ConcurrentModificationException.
        for (final Map.Entry<UUID, TrackedZombie> entry : new ArrayList<>(zombies.entrySet())) {
            final TrackedZombie tracked = entry.getValue();
            final ZombieKind kind = tracked.kind();
            if (!isPeriodicSpecialKind(kind)) {
                continue;
            }
            final LivingEntity entity = tracked.entity();
            if (entity == null || !entity.isValid() || entity.isDead()) {
                continue;
            }
            final long interval = periodicSpecialIntervalMillis(kind);
            final long nextAt = specialMobNextAt.computeIfAbsent(entry.getKey(), id -> now + interval);
            if (now < nextAt) {
                continue;
            }
            final long nextDeadline;
            if (kind == ZombieKind.FIRE_LORD) {
                fireLordAuraPulse(entity);
                nextDeadline = now + SpecialMobRules.FIRE_LORD_AURA_INTERVAL_MILLIS;
            } else if (kind == ZombieKind.GUARDIAN_ZOMBIE) {
                final boolean fired = guardianLaserPulse(entity);
                nextDeadline = now + (fired
                        ? SpecialMobRules.GUARDIAN_LASER_INTERVAL_MILLIS
                        : SpecialMobRules.GUARDIAN_LASER_RETRY_MILLIS);
            } else {
                continue;
            }
            if (session == null || session.getPhase() != GamePhase.RUNNING) {
                return;
            }
            specialMobNextAt.put(entry.getKey(), nextDeadline);
        }
        tickBlazeGroundFires(now);
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        tickClownBalls(now);
    }

    /** Kinds driven by the shared periodic {@link #specialMobNextAt} timer (Fire Lord / Guardian only). */
    private static boolean isPeriodicSpecialKind(final ZombieKind kind) {
        return kind == ZombieKind.FIRE_LORD || kind == ZombieKind.GUARDIAN_ZOMBIE;
    }

    /** First-pulse grace / retry cadence for the periodic special-mob timer. */
    private static long periodicSpecialIntervalMillis(final ZombieKind kind) {
        if (kind == ZombieKind.FIRE_LORD) {
            return SpecialMobRules.FIRE_LORD_AURA_INTERVAL_MILLIS;
        }
        return SpecialMobRules.GUARDIAN_LASER_INTERVAL_MILLIS;
    }

    /**
     * Task-21 Chagluglu ink loop (every tick): real trigger range 8.0 blocks
     * with LOS, 6.0 s cooldown, damage {@code 3.0×(1+Strength/35)} and the real
     * 0.4–0.7 s blindness window. The squid's hidden carrier has zero melee
     * damage, so ink is its only attack.
     */
    private void tickChaglugluInk(final long now) {
        for (final TrackedZombie tracked : new ArrayList<>(zombies.values())) {
            if (tracked.kind() != ZombieKind.CHAGLUGLU) {
                continue;
            }
            final LivingEntity squid = tracked.entity();
            if (squid == null || !squid.isValid() || squid.isDead()) {
                continue;
            }
            final UUID id = squid.getUniqueId();
            final long nextAt = specialMobNextAt.computeIfAbsent(id,
                    ignored -> now + SpecialMobRules.CHAGLUGLU_INK_INTERVAL_MILLIS);
            if (now < nextAt) {
                continue;
            }
            final boolean fired = chaglugluInkPulse(squid);
            specialMobNextAt.put(id, now + (fired
                    ? SpecialMobRules.CHAGLUGLU_INK_INTERVAL_MILLIS
                    : SpecialMobRules.CHAGLUGLU_INK_RETRY_MILLIS));
            if (session == null || session.getPhase() != GamePhase.RUNNING) {
                return;
            }
        }
    }

    /**
     * Task-21 Blaze volley loop (every tick). Each Blaze fires a 3-shot volley
     * 0.3 s apart with ±12° spread; after the third shot the next volley is
     * 5.0 s away. Range 24.0 blocks, line of sight required. Vanilla Blaze
     * fireballs are cancelled by {@code GameListener} so only this controlled
     * path damages players (18.0 direct hit + 4 s ground fire).
     */
    private void tickBlazeVolleys(final long now) {
        blazeVolleys.keySet().removeIf(id -> {
            final TrackedZombie tracked = zombies.get(id);
            return tracked == null || tracked.kind() != ZombieKind.BLAZE
                    || tracked.entity() == null || !tracked.entity().isValid()
                    || tracked.entity().isDead();
        });
        for (final TrackedZombie tracked : new ArrayList<>(zombies.values())) {
            if (tracked.kind() != ZombieKind.BLAZE) {
                continue;
            }
            final LivingEntity blaze = tracked.entity();
            if (blaze == null || !blaze.isValid() || blaze.isDead()) {
                continue;
            }
            final UUID id = blaze.getUniqueId();
            if (isOutsideWindow(blaze.getLocation())) {
                // Still outside a window: only finish breaking out. Cancel any
                // in-flight volley state; once inside a new state starts after
                // the normal short retry delay.
                blazeVolleys.remove(id);
                continue;
            }
            final BlazeVolleyState state = blazeVolleys.computeIfAbsent(id,
                    ignored -> new BlazeVolleyState());
            if (state.shotsLeft > 0) {
                if (now < state.nextShotAt) {
                    continue;
                }
                final Player target = Bukkit.getPlayer(state.targetId);
                if (!isEligiblePlayerTarget(target) || target.getWorld() != blaze.getWorld()
                        || blaze.getLocation().distanceSquared(target.getLocation())
                        > FireballRules.BLAZE_RANGE * FireballRules.BLAZE_RANGE) {
                    state.shotsLeft = 0;
                    state.targetId = null;
                    state.nextShotAt = now + FireballRules.BLAZE_RETRY_MILLIS;
                    continue;
                }
                final int shotIndex = FireballRules.BLAZE_VOLLEY_SIZE - state.shotsLeft;
                fireBlazeFireball(blaze, target, shotIndex);
                state.shotsLeft--;
                if (state.shotsLeft <= 0) {
                    state.targetId = null;
                    state.nextShotAt = state.nextVolleyAt;
                } else {
                    state.nextShotAt = now + FireballRules.BLAZE_SHOT_INTERVAL_MILLIS;
                }
            } else {
                if (state.nextVolleyAt <= 0L) {
                    state.nextVolleyAt = now + FireballRules.BLAZE_RETRY_MILLIS;
                    continue;
                }
                if (now < state.nextVolleyAt) {
                    continue;
                }
                final Player target = nearestVolleyTarget(blaze, FireballRules.BLAZE_RANGE);
                if (target == null) {
                    state.nextVolleyAt = now + FireballRules.BLAZE_RETRY_MILLIS;
                    continue;
                }
                state.shotsLeft = FireballRules.BLAZE_VOLLEY_SIZE;
                state.targetId = target.getUniqueId();
                state.nextVolleyAt = now + FireballRules.BLAZE_VOLLEY_INTERVAL_MILLIS;
                state.nextShotAt = now;
            }
            if (session == null || session.getPhase() != GamePhase.RUNNING) {
                return;
            }
        }
    }

    /**
     * Task-21 Clown throw loop (every tick): 0.5 s wind-up then one juggling
     * ball, 3.5 s between throws, 14.0 block range / 2.0 block minimum
     * distance, 3.5 block blast with the authoritative Strength falloff.
     */
    private void tickClownThrows(final long now) {
        clownWindupEnds.keySet().removeIf(id -> !zombies.containsKey(id));
        clownNextThrowAt.keySet().removeIf(id -> !zombies.containsKey(id));
        for (final TrackedZombie tracked : new ArrayList<>(zombies.values())) {
            if (tracked.kind() != ZombieKind.CLOWN) {
                continue;
            }
            final LivingEntity clown = tracked.entity();
            if (clown == null || !clown.isValid() || clown.isDead()) {
                continue;
            }
            final UUID id = clown.getUniqueId();
            final Long windupEnd = clownWindupEnds.get(id);
            if (windupEnd != null) {
                if (now < windupEnd) {
                    continue;
                }
                clownWindupEnds.remove(id);
                final Player target = nearestVolleyTarget(clown, SpecialMobRules.CLOWN_THROW_RANGE);
                if (target != null
                        && clown.getLocation().distance(target.getLocation())
                        >= SpecialMobRules.CLOWN_THROW_MIN_DISTANCE) {
                    throwClownBall(clown, target, now);
                }
                clownNextThrowAt.put(id, now + SpecialMobRules.CLOWN_THROW_INTERVAL_MILLIS);
                continue;
            }
            final long nextAt = clownNextThrowAt.computeIfAbsent(id,
                    ignored -> now + SpecialMobRules.CLOWN_THROW_INTERVAL_MILLIS);
            if (now < nextAt) {
                continue;
            }
            final Player target = nearestVolleyTarget(clown, SpecialMobRules.CLOWN_THROW_RANGE);
            if (target == null
                    || clown.getLocation().distance(target.getLocation())
                    < SpecialMobRules.CLOWN_THROW_MIN_DISTANCE) {
                clownNextThrowAt.put(id, now + SpecialMobRules.CLOWN_THROW_RETRY_MILLIS);
                continue;
            }
            clownWindupEnds.put(id, now + SpecialMobRules.CLOWN_THROW_WINDUP_MILLIS);
            if (session == null || session.getPhase() != GamePhase.RUNNING) {
                return;
            }
        }
    }

    /**
     * Task-21 Charged Creeper proximity trigger (every tick): a live tracked
     * Charged Creeper within {@link #CHARGED_CREEPER_TRIGGER_DISTANCE} (3.0
     * blocks, vanilla creeper trigger range) of an eligible participant
     * detonates immediately at its own position. Player weapon/projectile hits
     * are handled elsewhere. No chain reaction.
     */
    private void tickChargedCreepers(final long now) {
        for (final TrackedZombie tracked : new ArrayList<>(zombies.values())) {
            if (tracked.kind() != ZombieKind.CHARGED_CREEPER) {
                continue;
            }
            final LivingEntity creeper = tracked.entity();
            if (creeper == null || !creeper.isValid() || creeper.isDead()) {
                continue;
            }
            final Player near = nearestVolleyTarget(creeper, CHARGED_CREEPER_TRIGGER_DISTANCE);
            if (near == null) {
                continue;
            }
            // 2026-12-21 20:4x: a nearby player lights the uninterruptible
            // 1.5 s swelling fuse instead of an instant detonation.
            igniteChargedCreeper(creeper);
            if (session == null || session.getPhase() != GamePhase.RUNNING) {
                return;
            }
        }
    }

    /**
     * Task-35 Eye Hunter custom 1.8-style bow loop (runs every tick from the
     * existing 1-tick task). A living tracked Eye Hunter that continuously sees
     * a live participant within 15 blocks for 20 ticks stops pathfinding/goals
     * (AI off) and fires plugin-spawned arrows on the distance-scaled 20..60
     * tick cooldown ({@link RangedVolleyRules#eyeHunterCooldownTicks(double)}).
     * Like 1.8 EntityAIArrowAttack, the first cooldown is computed when the
     * target is acquired (so a far target waits up to 60 ticks, not a fixed
     * 20-tick grace) and is restarted after sight/range is lost.
     * When sight/range is lost its AI is restored so the normal
     * {@code maintainZombies} pathfinding walks it closer. Vanilla skeleton
     * bow shots are cancelled by {@code GameListener} -> {@link #isCustomBowMob}.
     */
    private void tickEyeHunters(final long now) {
        if (session == null || cleaningUp || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        for (final TrackedZombie tracked : new ArrayList<>(zombies.values())) {
            if (tracked.kind() != ZombieKind.EYE_HUNTER) {
                continue;
            }
            final LivingEntity shooter = tracked.entity();
            if (shooter == null || !shooter.isValid() || shooter.isDead()) {
                if (shooter != null) {
                    eyeHunterSeeTicks.remove(shooter.getUniqueId());
                    eyeHunterNextShotAt.remove(shooter.getUniqueId());
                }
                continue;
            }
            final UUID id = shooter.getUniqueId();
            final Player target = nearestAlivePlayer(shooter.getLocation());
            final double distanceSq = target == null ? Double.MAX_VALUE
                    : shooter.getLocation().distanceSquared(target.getLocation());
            final boolean sees = target != null && isEligiblePlayerTarget(target)
                    && RangedVolleyRules.eyeHunterInRange(distanceSq)
                    && shooter.hasLineOfSight(target);
            if (!sees) {
                removeEyeHunterSpeedLock(shooter);
                eyeHunterSeeTicks.put(id, 0);
                eyeHunterNextShotAt.remove(id);
                if (shooter instanceof Mob mob) {
                    if (!mob.hasAI()) {
                        mob.setAI(true);
                        mob.setAware(true);
                    }
                    if (target != null && isEligiblePlayerTarget(target)
                            && !target.equals(mob.getTarget())) {
                        mob.setTarget(target);
                    }
                }
                continue;
            }
            // 2026-12-23 combined feedback: clear line of sight + ability to
            // attack grants a -100% MOVEMENT_SPEED attribute modifier using
            // add_multiplied_total (Bukkit's MULTIPLY_SCALAR_1), rooting the
            // Eye Hunter in EZ/Normal. RIP ignores this rule and keeps the
            // normal 1.9+ skeleton strafe/move-and-shoot AI (never rooted, no
            // setAI(false) either).
            if (DifficultyRules.eyeHunterHoldsStillWhenAbleToAttack(session.getDifficulty())) {
                applyEyeHunterSpeedLock(shooter);
            } else {
                removeEyeHunterSpeedLock(shooter);
            }
            final double distance = Math.sqrt(Math.max(0.0, distanceSq));
            if (!eyeHunterNextShotAt.containsKey(id)) {
                // 1.8 EntityAIArrowAttack: rangedAttackTime < 0 -> initial
                // cooldown = floor(distanceRatio * 40 + 20) ticks.
                eyeHunterNextShotAt.put(id, now + RangedVolleyRules.eyeHunterCooldownMillis(distance));
            }
            final int seen = Math.min(RangedVolleyRules.EYE_HUNTER_SEE_TICKS,
                    eyeHunterSeeTicks.getOrDefault(id, 0) + 1);
            eyeHunterSeeTicks.put(id, seen);
            if (shooter instanceof Mob mob) {
                if (!target.equals(mob.getTarget())) {
                    mob.setTarget(target);
                }
                // The hold-still state is expressed by the speed attribute
                // modifier above, not by disabling AI. Keep the AI available
                // so RIP retains the mobile 1.9+ bow movement and EZ/Normal
                // resumes walking immediately when line of sight is lost.
                if (!mob.hasAI()) {
                    mob.setAI(true);
                    mob.setAware(true);
                }
            }
            if (seen < RangedVolleyRules.EYE_HUNTER_SEE_TICKS) {
                continue;
            }
            if (now < eyeHunterNextShotAt.getOrDefault(id, 0L)) {
                continue;
            }
            fireEyeHunterArrow(shooter, target, distance);
            eyeHunterNextShotAt.put(id, now + RangedVolleyRules.eyeHunterCooldownMillis(distance));
        }
    }

    /**
     * Applies the Eye Hunter's -100% movement-speed modifier with
     * {@code add_multiplied_total} semantics. In the Bukkit enum this is
     * {@link AttributeModifier.Operation#MULTIPLY_SCALAR_1}; the total speed
     * becomes {@code speed * (1 - 1.0) = 0}.
     */
    private void applyEyeHunterSpeedLock(final LivingEntity shooter) {
        if (shooter == null) {
            return;
        }
        final AttributeInstance speed = shooter.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed == null || speed.getModifier(eyeHunterSpeedLockKey) != null) {
            return;
        }
        speed.addTransientModifier(new AttributeModifier(eyeHunterSpeedLockKey, -1.0,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1));
    }

    /** Removes only the plugin's hold-still modifier, restoring normal movement. */
    private void removeEyeHunterSpeedLock(final LivingEntity shooter) {
        if (shooter == null) {
            return;
        }
        final AttributeInstance speed = shooter.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(eyeHunterSpeedLockKey) != null) {
            speed.removeModifier(eyeHunterSpeedLockKey);
        }
    }

    /**
     * Spawns one tagged, non-pickup Eye Hunter arrow toward {@code target}:
     * real 1.8 skeleton launch speed 1.6 with no plugin-added spread. The
     * vanilla 1.8 skeleton base damage 2.0 * charge factor is passed to
     * {@code setDamage}; the server resolves the actual arrow hit using real
     * arrow physics and the existing flat armor formula. No special
     * armor-specific reduction is applied.
     */
    private void fireEyeHunterArrow(final LivingEntity shooter, final Player target,
                                    final double distance) {
        final World world = shooter.getWorld();
        final Location eye = shooter.getEyeLocation();
        final Location aim = target.getEyeLocation().clone().add(0.0,
                RangedVolleyRules.eyeHunterAimLift(distance), 0.0);
        Vector direction = aim.toVector().subtract(eye.toVector());
        if (direction.lengthSquared() < 1.0E-6) {
            return;
        }
        direction.normalize();
        try {
            final org.bukkit.entity.Arrow arrow = world.spawnArrow(
                    eye.clone(), direction,
                    (float) RangedVolleyRules.EYE_HUNTER_ARROW_SPEED, 0.0f,
                    org.bukkit.entity.Arrow.class);
            arrow.setShooter(shooter);
            arrow.setDamage(RangedVolleyRules.eyeHunterArrowBaseDamage(distance));
            arrow.setCritical(false);
            arrow.setKnockbackStrength(0);
            arrow.setPickupStatus(org.bukkit.entity.AbstractArrow.PickupStatus.DISALLOWED);
            arrow.getPersistentDataContainer().set(mobArrowKey, PersistentDataType.STRING,
                    shooter.getUniqueId().toString());
            world.playSound(eye, Sound.ENTITY_SKELETON_SHOOT, 1.0f,
                    0.95f + ThreadLocalRandom.current().nextFloat() * 0.1f);
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not launch Eye Hunter arrow", ex);
        }
    }

    /**
     * One PENDING_AUTHORITY Chagluglu ink pulse: the whole ink hit is disabled
     * by default because damage / cooldown / range / hit method have no
     * authoritative values in the sources. When the placeholder flag is
     * explicitly enabled for future tuning, it draws an ink streak to the
     * nearest visible participant in range, applies blindness for a duration
     * rolled from the REAL source window 0.4-0.7 s (8..14 ticks; never shortens
     * a longer existing blindness), and deals one direct hit attributed to the
     * tracked Chagluglu squid. The non-numeric rule that the carrier has zero
     * melee damage stays active even while this pending attack is off.
     */
    private boolean chaglugluInkPulse(final LivingEntity squid) {
        final World world = squid.getWorld();
        final Player target = nearestVolleyTarget(squid, SpecialMobRules.CHAGLUGLU_INK_RANGE);
        if (target == null || target.getWorld() != world) {
            return false;
        }
        final Location from = squid.getEyeLocation();
        final Vector delta = target.getEyeLocation().toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length > 0.05) {
            final Vector step = delta.clone().normalize().multiply(0.45);
            final Location point = from.clone();
            final int count = Math.min(32, (int) Math.ceil(length / 0.45));
            for (int i = 0; i < count; i++) {
                point.add(step);
                world.spawnParticle(Particle.SQUID_INK, point, 2, 0.06, 0.06, 0.06, 0.01);
            }
        }
        world.playSound(from, Sound.ENTITY_SQUID_SQUIRT, 1.0f, 0.85f);
        final int ticks = SpecialMobRules.chaglugluInkBlindnessTicks(ThreadLocalRandom.current());
        final PotionEffect current = target.getPotionEffect(PotionEffectType.BLINDNESS);
        if (current == null || current.getDuration() < ticks) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS,
                    ticks, 0, false, true, true));
        }
        final int round = session == null ? 1 : session.getRound();
        final double damage = StrengthRules.chaglugluInkDamage(round);
        target.setNoDamageTicks(0);
        target.damage(damage, squid);
        plugin.getLogger().fine("[chagluglu] ink hit " + target.getName() + " for "
                + String.format(Locale.ROOT, "%.1f", damage)
                + " (3.0*(1+Strength/35), round " + round + ") + blindness "
                + (ticks * 50) + "ms (real 0.4-0.7 s window)");
        return true;
    }

    /**
     * Task-21 Clown TNT throw (user 2026-12-21 20:1x "向玩家方向丢出TNT掉落物
     * 过约1s后爆炸"; corrected 2026-12-22 to a real TNT item entity, not a
     * primed TNT): spawns one unpickupable {@link org.bukkit.entity.Item}
     * showing a vanilla TNT item and launches it toward {@code target} (the
     * caller already validated the 14.0 block range / 2.0 block minimum
     * distance and the 0.5 s wind-up). Only the plugin's deadline explodes it
     * after {@link SpecialMobRules#CLOWN_TNT_FUSE_TICKS} ticks through
     * {@link #explodeClownBallItem}, so no primed-TNT entity or vanilla
     * explosion is involved. A {@code TextDisplay} hologram follows the item.
     */
    private boolean throwClownBall(final LivingEntity clown, final Player target, final long now) {
        final World world = clown.getWorld();
        if (target == null || target.getWorld() != world) {
            return false;
        }
        final Location eye = clown.getEyeLocation();
        final Location aim = target.getLocation().clone().add(0.0,
                Math.max(0.2, target.getHeight() * 0.5), 0.0);
        final Vector delta = aim.toVector().subtract(eye.toVector());
        if (delta.length() < 0.25) {
            return false;
        }
        final Location spawn = eye.clone().add(delta.clone().normalize().multiply(0.7));
        final Vector velocity = clownTntVelocity(spawn, aim);
        final UUID ownerId = clown.getUniqueId();
        final ItemStack tntStack = new ItemStack(Material.TNT);
        final ItemMeta tntMeta = tntStack.getItemMeta();
        tntMeta.getPersistentDataContainer().set(clownBallKey,
                PersistentDataType.STRING, ownerId.toString());
        tntStack.setItemMeta(tntMeta);
        try {
            final org.bukkit.entity.Item tnt = world.spawn(spawn,
                    org.bukkit.entity.Item.class, item -> {
                        item.setItemStack(tntStack);
                        item.setPickupDelay(Short.MAX_VALUE);
                        item.setCanPlayerPickup(false);
                        item.setCanMobPickup(false);
                        item.setWillAge(false);
                        item.setUnlimitedLifetime(true);
                        item.getPersistentDataContainer().set(clownBallKey,
                                PersistentDataType.STRING, ownerId.toString());
                    });
            tnt.setVelocity(velocity);
            clownBallExplodeAt.put(tnt.getUniqueId(),
                    now + SpecialMobRules.CLOWN_TNT_FUSE_TICKS * 50L);
            spawnClownBallHologram(tnt);
            return true;
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not launch Clown thrown TNT item", ex);
            return false;
        }
    }

    /**
     * Ballistic launch velocity that lands a thrown item (per-tick drag 0.98
     * and gravity 0.04) from {@code spawn} at {@code aim} in exactly
     * {@link SpecialMobRules#CLOWN_TNT_FUSE_TICKS} ticks, so the fuse detonates
     * right at the player. Horizontal speed comes from the closed-form per-tick
     * drag sum; the vertical component is found by a short bisection against the
     * exact per-tick integration. [remake] — the user gave no numeric throw data.
     */
    private Vector clownTntVelocity(final Location spawn, final Location aim) {
        final int ticks = SpecialMobRules.CLOWN_TNT_FUSE_TICKS;
        final double drag = 0.98;
        final double gravity = 0.04;
        final double dx = aim.getX() - spawn.getX();
        final double dy = aim.getY() - spawn.getY();
        final double dz = aim.getZ() - spawn.getZ();
        double dragSum = 0.0;
        double factor = 1.0;
        for (int i = 0; i < ticks; i++) {
            dragSum += factor;
            factor *= drag;
        }
        final double horizontal = dragSum <= 0.0 ? 0.0 : 1.0 / dragSum;
        final double vx = dx * horizontal;
        final double vz = dz * horizontal;
        double low = -4.0;
        double high = 4.0;
        for (int iteration = 0; iteration < 40; iteration++) {
            final double mid = (low + high) * 0.5;
            if (tntVerticalTravel(mid, ticks, drag, gravity) < dy) {
                low = mid;
            } else {
                high = mid;
            }
        }
        final double vy = (low + high) * 0.5;
        return new Vector(vx, vy, vz);
    }

    /** Vertical distance a body launched at {@code vy} travels over {@code ticks} (drag + gravity). */
    private static double tntVerticalTravel(final double vy, final int ticks,
                                            final double drag, final double gravity) {
        double velocity = vy;
        double travelled = 0.0;
        for (int i = 0; i < ticks; i++) {
            velocity *= drag;
            velocity -= gravity;
            travelled += velocity;
        }
        return travelled;
    }

    /** Spawns the quiet hologram symbol that follows one thrown TNT item. */
    private void spawnClownBallHologram(final Entity ball) {
        if (ball == null) {
            return;
        }
        try {
            final org.bukkit.entity.TextDisplay display = ball.getWorld().spawn(
                    ball.getLocation().clone().add(0.0, 0.8, 0.0),
                    org.bukkit.entity.TextDisplay.class, d -> {
                        d.text(Component.text(SpecialMobRules.CLOWN_BALL_HOLOGRAM_TEXT,
                                NamedTextColor.RED));
                        d.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
                        d.setSeeThrough(true);
                        d.setGravity(false);
                        d.setInvulnerable(true);
                        d.setPersistent(false);
                    });
            clownBallHolograms.put(ball.getUniqueId(), display.getUniqueId());
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.FINE, "Could not spawn Clown TNT hologram", ex);
        }
    }

    /** Keeps one ball's hologram above the ball; removes it when the ball is gone. */
    private void followClownBallHologram(final UUID ballId, final Entity ball) {
        final UUID hologramId = clownBallHolograms.get(ballId);
        if (hologramId == null) {
            return;
        }
        final Entity hologram = Bukkit.getEntity(hologramId);
        if (hologram == null || !hologram.isValid()) {
            clownBallHolograms.remove(ballId);
            return;
        }
        if (ball == null || !ball.isValid()) {
            hologram.remove();
            clownBallHolograms.remove(ballId);
            return;
        }
        hologram.teleport(ball.getLocation().clone().add(0.0, 0.8, 0.0));
    }

    /** Removes the hologram attached to one ball (detonation / cleanup). */
    private void removeClownBallHologram(final UUID ballId) {
        final UUID hologramId = clownBallHolograms.remove(ballId);
        if (hologramId == null) {
            return;
        }
        final Entity hologram = Bukkit.getEntity(hologramId);
        if (hologram != null && hologram.isValid()) {
            hologram.remove();
        }
    }

    /**
     * Detonates one tagged Clown thrown TNT item: authoritative radius 3.5
     * with {@code max × max(0.3, 1 − d/3.5)} player-only damage (max =
     * {@code 3.0×(1+Strength/20)} for the current round), explosion
     * particles/sound, no block damage and no damage to other session zombies.
     * Called by {@link #tickClownBalls} when the item's 20-tick countdown
     * expires. The item entity is removed and the blast is fully custom — no
     * primed TNT or vanilla explosion event is involved.
     */
    private void explodeClownBallItem(final org.bukkit.entity.Item tntItem) {
        if (tntItem == null) {
            return;
        }
        final UUID itemId = tntItem.getUniqueId();
        clownBallExplodeAt.remove(itemId);
        removeClownBallHologram(itemId);
        final World world = tntItem.getWorld();
        final Location center = tntItem.getLocation().clone();
        final String rawOwner = tntItem.getPersistentDataContainer()
                .get(clownBallKey, PersistentDataType.STRING);
        LivingEntity owner = null;
        if (rawOwner != null) {
            try {
                final UUID ownerId = UUID.fromString(rawOwner);
                final Entity ownerEntity = Bukkit.getEntity(ownerId);
                final TrackedZombie ownerTracked = zombies.get(ownerId);
                if (ownerEntity instanceof LivingEntity living && living.isValid() && !living.isDead()
                        && ownerTracked != null && ownerTracked.kind() == ZombieKind.CLOWN) {
                    owner = living;
                }
            } catch (final IllegalArgumentException ignored) {
                owner = null;
            }
        }
        if (tntItem.isValid()) {
            tntItem.remove();
        }
        if (owner == null || world == null || session == null
                || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final int round = session.getRound();
        // 2026-12-22 user: Clown blasts no longer ignore invulnerability
        // frames. Do NOT reset noDamageTicks here: vanilla then keeps the
        // strongest blast inside the window and drops weaker/equal ones,
        // while any unrelated damage source's i-frames also stay intact.
        damagePlayersAround(center, d -> StrengthRules.clownBallDamage(d, round), owner, false);
        world.spawnParticle(Particle.EXPLOSION, center.clone().add(0.0, 0.3, 0.0), 1, 0.0, 0.0, 0.0, 0.0);
        world.spawnParticle(Particle.FLAME, center, 12, 1.0, 0.35, 1.0, 0.03);
        world.spawnParticle(Particle.LARGE_SMOKE, center, 8, 0.8, 0.35, 0.8, 0.025);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.05f);
        plugin.getLogger().fine("[clown] thrown TNT item exploded at " + center.getBlockX() + ","
                + center.getBlockY() + "," + center.getBlockZ()
                + " (radius " + StrengthRules.CLOWN_BALL_RADIUS + ", max "
                + String.format(Locale.ROOT, "%.2f", StrengthRules.clownBallMaxDamage(round))
                + " at round " + round + ", player-only)");
    }

    /**
     * Per-tick Clown TNT item driver: once a thrown item's countdown expires,
     * detonate it through the custom player-only blast and remove it. Between
     * launch and detonation (and for cleanup of missing/invalid items) the
     * hologram follows the item entity.
     */
    private void tickClownBalls(final long now) {
        if (clownBallExplodeAt.isEmpty() || session == null
                || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        for (final UUID itemId : new ArrayList<>(clownBallExplodeAt.keySet())) {
            final Entity entity = Bukkit.getEntity(itemId);
            if (!(entity instanceof org.bukkit.entity.Item tntItem)
                    || !tntItem.isValid() || tntItem.isDead()) {
                clownBallExplodeAt.remove(itemId);
                removeClownBallHologram(itemId);
                continue;
            }
            if (now >= clownBallExplodeAt.getOrDefault(itemId, Long.MAX_VALUE)) {
                explodeClownBallItem(tntItem);
                continue;
            }
            followClownBallHologram(itemId, tntItem);
        }
    }

    /**
     * Tracks one live tracked zombie owner of {@code kind}, or null when it is
     * dead/gone. Used to stop fireballs/hazards immediately with their owner.
     */
    private LivingEntity liveTrackedOwner(final UUID id, final ZombieKind kind) {
        if (id == null) {
            return null;
        }
        final TrackedZombie tracked = zombies.get(id);
        if (tracked == null || tracked.kind() != kind) {
            return null;
        }
        final LivingEntity living = tracked.entity();
        return living != null && living.isValid() && !living.isDead() ? living : null;
    }

    /**
     * One Blaze fireball launch (task-21 authoritative): a vanilla-style
     * {@code SmallFireball} (tagged, non-incendiary, yield 0) aimed at
     * {@code target} with the ±12° spread. Vanilla block/fire explosion is
     * suppressed; {@link #handleExplosionPrime} routes it to
     * {@link #detonateBlazeFireball} (ground fire only). Direct player hits are
     * resolved at 18.0 HP by the projectile bridge.
     */
    private boolean fireBlazeFireball(final LivingEntity blaze, final Player target,
                                      final int shotIndex) {
        final World world = blaze.getWorld();
        if (target == null || target.getWorld() != world) {
            return false;
        }
        final Location eye = blaze.getEyeLocation();
        final Location aim = target.getLocation().clone().add(0.0,
                Math.max(0.2, target.getHeight() * 0.55), 0.0);
        Vector direction = aim.toVector().subtract(eye.toVector());
        if (direction.lengthSquared() < 1.0E-6) {
            return false;
        }
        direction.normalize();
        direction = spreadDirection(direction, FireballRules.BLAZE_SPREAD_DEGREES);
        final Location spawn = eye.clone().add(direction.clone().multiply(0.8));
        try {
            final org.bukkit.entity.SmallFireball fireball = world.spawn(spawn,
                    org.bukkit.entity.SmallFireball.class, f -> {
                f.setShooter(blaze);
                f.setIsIncendiary(false);
                f.setYield(0.0f);
                f.getPersistentDataContainer().set(blazeFireballKey,
                        PersistentDataType.STRING, blaze.getUniqueId().toString());
            });
            fireball.setVelocity(direction.clone().multiply(FireballRules.BLAZE_FIREBALL_SPEED));
            world.playSound(eye, Sound.ENTITY_BLAZE_SHOOT, 1.0f,
                    0.95f + ThreadLocalRandom.current().nextFloat() * 0.1f);
            return true;
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not launch Blaze fireball", ex);
            return false;
        }
    }

    /**
     * Controlled Blaze fireball impact (task-21): no block-breaking explosion
     * (vanilla prime cancelled) and no monster damage; the impact starts the
     * authoritative 4.0 s ground fire below the hit point. Player direct hits
     * are handled at 18.0 HP in {@code handleMobProjectileAttack}.
     */
    private void detonateBlazeFireball(final Fireball fireball) {
        if (fireball == null) {
            return;
        }
        final Location center = fireball.getLocation().clone();
        final World world = center.getWorld();
        if (world == null) {
            return;
        }
        final String rawOwner = fireball.getPersistentDataContainer()
                .get(blazeFireballKey, PersistentDataType.STRING);
        UUID ownerId = null;
        if (rawOwner != null) {
            try {
                ownerId = UUID.fromString(rawOwner);
            } catch (final IllegalArgumentException ignored) {
                ownerId = null;
            }
        }
        LivingEntity shooter = liveTrackedOwner(ownerId, ZombieKind.BLAZE);
        if (shooter == null) {
            final ProjectileSource source = fireball.getShooter();
            if (source instanceof LivingEntity living && living.isValid() && !living.isDead()) {
                final TrackedZombie tracked = zombies.get(living.getUniqueId());
                if (tracked != null && tracked.kind() == ZombieKind.BLAZE) {
                    shooter = living;
                    if (ownerId == null) {
                        ownerId = living.getUniqueId();
                    }
                }
            }
        }
        if (shooter == null) {
            // Owner died / round no longer has it: no post-death blast.
            return;
        }
        if (ownerId == null) {
            ownerId = shooter.getUniqueId();
        }
        igniteBlazeGround(center, ownerId);
        world.spawnParticle(Particle.SMALL_FLAME, center, 8, 0.35, 0.25, 0.35, 0.02);
        world.spawnParticle(Particle.SMOKE, center, 5, 0.3, 0.2, 0.3, 0.02);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.3f);
        plugin.getLogger().fine("[blaze] fireball landed at " + center.getBlockX() + ","
                + center.getBlockY() + "," + center.getBlockZ()
                + " (ground fire " + FireballRules.BLAZE_GROUND_FIRE_DURATION_MILLIS
                + " ms, 1.0 HP/0.5 s, player-only)");
    }

    /**
     * Starts the authoritative 4.0 s ground fire at the first solid floor
     * below {@code impact}: a <b>real {@code Material.FIRE} block</b> is placed
     * through {@code setSessionBlock} (so it is restored at expiry and by the
     * global session rollback) and tracked for the 2.0 HP/s (1.0 per 0.5 s)
     * player-only burn pulse. Expiry removes the fire block.
     */
    private void igniteBlazeGround(final Location impact, final UUID ownerId) {
        if (impact == null || impact.getWorld() == null || ownerId == null || activeWorld == null) {
            return;
        }
        for (final BlazeGroundFire existing : blazeGroundFires) {
            if (ownerId.equals(existing.ownerId)
                    && existing.center.getWorld() == impact.getWorld()
                    && existing.center.distance(impact) <= 2.0) {
                return; // same fireball hit resolves via multiple events; keep one patch
            }
        }
        final World world = impact.getWorld();
        final int x = (int) Math.floor(impact.getX());
        final int z = (int) Math.floor(impact.getZ());
        final int startY = (int) Math.floor(impact.getY());
        for (int y = startY; y >= startY - 5; y--) {
            final Block below = world.getBlockAt(x, y - 1, z);
            final Block at = world.getBlockAt(x, y, z);
            final Block above = world.getBlockAt(x, y + 1, z);
            if (below.getType().isSolid() && !at.getType().isSolid() && !above.getType().isSolid()) {
                final long now = System.currentTimeMillis();
                final Location center = new Location(world, x + 0.5, y, z + 0.5);
                final BlockPos firePos = new BlockPos(x, y, z);
                // Place the real Fire block (recorded for restoration). If
                // another owner already recorded this position (window / door
                // / task-53), do not steal it and do not create a patch there.
                if (recordedChanges.contains(firePos)) {
                    return;
                }
                setSessionBlock(at, Material.FIRE.createBlockData());
                blazeGroundFires.add(new BlazeGroundFire(center, ownerId,
                        now + FireballRules.BLAZE_GROUND_FIRE_DURATION_MILLIS, firePos, now));
                return;
            }
        }
    }

    /**
     * Ticks Blaze ground-fire patches: every 0.5 s each living participant
     * inside the 1.0-block fire footprint takes 1.0 HP (2.0 HP/s) attributed to
     * the owning Blaze; at 4.0 s the placed Fire block is restored/extinguished.
     * A patch whose Blaze died / left tracking is cleared immediately.
     */
    private void tickBlazeGroundFires(final long now) {
        if (blazeGroundFires.isEmpty()) {
            return;
        }
        for (final BlazeGroundFire fire : new ArrayList<>(blazeGroundFires)) {
            if (!blazeGroundFires.contains(fire)) {
                continue;
            }
            if (now >= fire.expiresAt || session == null
                    || session.getPhase() != GamePhase.RUNNING) {
                restoreBlazeFireBlock(fire);
                blazeGroundFires.remove(fire);
                continue;
            }
            final LivingEntity owner = liveTrackedOwner(fire.ownerId, ZombieKind.BLAZE);
            final World world = fire.center.getWorld();
            if (owner == null || world == null) {
                restoreBlazeFireBlock(fire);
                blazeGroundFires.remove(fire);
                continue;
            }
            if (now >= fire.nextPulseAt) {
                fire.nextPulseAt = now + FireballRules.BLAZE_GROUND_FIRE_PULSE_MILLIS;
                for (final GamePlayer gp : session.getPlayers()) {
                    if (gp.isDowned()) {
                        continue;
                    }
                    final Player player = Bukkit.getPlayer(gp.getUuid());
                    if (player == null || !player.isOnline() || player.isDead()
                            || player.getWorld() != world
                            || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)) {
                        continue;
                    }
                    if (!FireballRules.isInBlazeGroundFire(
                            player.getLocation().distance(fire.center))) {
                        continue;
                    }
                    player.setNoDamageTicks(0);
                    player.setFireTicks(Math.max(player.getFireTicks(),
                            FireballRules.BLAZE_GROUND_FIRE_FIRE_TICKS));
                    blazeBurnAttributedUntil.put(player.getUniqueId(),
                            now + FireballRules.BLAZE_GROUND_FIRE_FIRE_TICKS * 50L + 500L);
                    player.damage(FireballRules.BLAZE_GROUND_FIRE_DAMAGE, owner);
                    if (session == null || session.getPhase() != GamePhase.RUNNING) {
                        return;
                    }
                }
            }
        }
    }

    /** Restores a ground-fire patch's Fire block through the selective session rollback. */
    private void restoreBlazeFireBlock(final BlazeGroundFire fire) {
        if (fire == null || fire.fireBlock == null || activeWorld == null) {
            return;
        }
        try {
            restoreSessionBlocks(Set.of(fire.fireBlock));
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.FINE, "Could not extinguish Blaze ground fire at "
                    + fire.fireBlock, ex);
        }
    }

    /**
     * Display name of the Blaze whose ground fire is burning/covering
     * {@code player} (within the patch radius plus a small exit margin), or
     * null. Used only to attribute an otherwise "Unknown" fire-tick down.
     */
    private String blazeGroundFireKillerNear(final Player player) {
        if (player == null || blazeGroundFires.isEmpty()) {
            return null;
        }
        final Location location = player.getLocation();
        for (final BlazeGroundFire fire : blazeGroundFires) {
            if (fire.center.getWorld() != location.getWorld()) {
                continue;
            }
            if (liveTrackedOwner(fire.ownerId, ZombieKind.BLAZE) == null) {
                continue;
            }
            if (location.distance(fire.center)
                    <= FireballRules.BLAZE_GROUND_FIRE_RADIUS + 0.75) {
                return ZombieKind.BLAZE.displayName();
            }
        }
        return null;
    }

    /**
     * One Fire Lord aura pulse (G-02, [remake] every 1 s): flame/lava ring at
     * radius 3.5, then every living participant inside the radius gets 60 fire
     * ticks and 1.0 direct damage attributed to the Fire Lord. Damage uses
     * {@code Player#damage(amount, fireLord)} so lethal hits follow the normal
     * downPlayer path. Task-36 confirmation: the 60 fire ticks are the ignition
     * burn (vanilla 1 HP/s while burning, refreshed each pulse), in addition to
     * the 1.0 direct hit; the effect is not gated by the map's doFireTick=false
     * block-spread rule. No per-pulse log (avoids chat/log spam).
     */
    private void fireLordAuraPulse(final LivingEntity fireLord) {
        final Location center = fireLord.getLocation();
        final World world = center.getWorld();
        if (world == null || session == null) {
            return;
        }
        final double radius = SpecialMobRules.FIRE_LORD_AURA_RADIUS;
        final int points = Math.max(4, SpecialMobRules.FIRE_LORD_AURA_PARTICLE_POINTS);
        for (int i = 0; i < points; i++) {
            final double angle = 2.0 * Math.PI * i / points;
            final double lift = 0.35 + (i % 2) * 0.35;
            final Location ring = center.clone().add(Math.cos(angle) * radius, lift, Math.sin(angle) * radius);
            world.spawnParticle(Particle.FLAME, ring, 1, 0.05, 0.05, 0.05, 0.0);
            if (i % 3 == 0) {
                world.spawnParticle(Particle.LAVA, ring, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
        world.spawnParticle(Particle.FLAME, center.clone().add(0.0, 1.0, 0.0), 5, 0.25, 0.35, 0.25, 0.01);
        int hit = 0;
        for (final GamePlayer gp : session.getPlayers()) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.isDead()
                    || player.getWorld() != world || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)) {
                continue;
            }
            if (!SpecialMobRules.isInFireLordAura(player.getLocation().distance(center))) {
                continue;
            }
            player.setFireTicks(Math.max(player.getFireTicks(), SpecialMobRules.FIRE_LORD_AURA_FIRE_TICKS));
            // Reset hurt immunity so the once-per-second aura tick lands even
            // if something else hit the player in the same second.
            player.setNoDamageTicks(0);
            player.damage(SpecialMobRules.FIRE_LORD_AURA_DAMAGE, fireLord);
            hit++;
            if (session.getPhase() != GamePhase.RUNNING) {
                break;
            }
        }
        if (hit > 0) {
            plugin.getLogger().fine("[fire_lord] aura pulse hit " + hit
                    + " player(s) within " + SpecialMobRules.FIRE_LORD_AURA_RADIUS + " blocks");
        }
    }

    /**
     * One Guardian Zombie laser attempt (G-02, [remake] every 3.5 s): targets
     * the nearest living participant within 12 blocks, checks a simple block
     * ray trace (a wall closer than the player blocks the beam), draws an
     * END_ROD beam from the Guardian's eyes to the target, plays the Guardian
     * attack sound and deals 5.0 damage attributed to the Guardian. Returns
     * true only when a shot actually fired (otherwise the scheduler retries
     * shortly instead of waiting the full interval).
     */
    private boolean guardianLaserPulse(final LivingEntity guardian) {
        final Location from = guardian.getLocation();
        final World world = from.getWorld();
        if (world == null || session == null) {
            return false;
        }
        final Player target = nearestAlivePlayer(from);
        if (target == null || target.getWorld() != world || target.isDead()
                || target.getGameMode() == GameMode.SPECTATOR || target.getGameMode() == GameMode.CREATIVE
                || !SpecialMobRules.isInGuardianRange(from.distance(target.getLocation()))) {
            return false;
        }
        final Location eye = guardian.getEyeLocation();
        final Location aim = target.getLocation().clone().add(0.0,
                Math.max(0.2, target.getEyeHeight() * 0.55), 0.0);
        final Vector delta = aim.toVector().subtract(eye.toVector());
        final double distance = delta.length();
        if (distance < 1.0e-4) {
            return false;
        }
        final Vector direction = delta.clone().multiply(1.0 / distance);
        final RayTraceResult blockHit = world.rayTraceBlocks(eye, direction, distance,
                FluidCollisionMode.NEVER, true);
        if (blockHit != null && blockHit.getHitPosition().distance(eye.toVector())
                < distance - SpecialMobRules.GUARDIAN_LASER_BLOCK_MARGIN) {
            return false; // solid wall/window blocks line of sight [remake]
        }
        final int steps = SpecialMobRules.guardianBeamSteps(distance);
        for (int i = 0; i <= steps; i++) {
            final Location point = eye.clone().add(direction.clone().multiply(distance * i / (double) steps));
            world.spawnParticle(Particle.END_ROD, point, 1, 0.0, 0.0, 0.0, 0.0);
            if (i % 4 == 0) {
                world.spawnParticle(Particle.CRIT, point, 1, 0.04, 0.04, 0.04, 0.0);
            }
        }
        world.spawnParticle(Particle.END_ROD, aim, 6, 0.16, 0.20, 0.16, 0.01);
        world.playSound(eye, Sound.ENTITY_GUARDIAN_ATTACK,
                SpecialMobRules.GUARDIAN_LASER_SOUND_VOLUME, SpecialMobRules.GUARDIAN_LASER_SOUND_PITCH);
        target.setNoDamageTicks(0);
        target.damage(SpecialMobRules.GUARDIAN_LASER_DAMAGE, guardian);
        plugin.getLogger().fine("[guardian] laser hit " + target.getName() + " for "
                + SpecialMobRules.GUARDIAN_LASER_DAMAGE + " (remake, range "
                + SpecialMobRules.GUARDIAN_LASER_RANGE + ")");
        return true;
    }

    // ---------------------------------------- R101-R105 endgame (G-01, 2026-12-20)
    // World Ender (R101) fixed red-carpet/midfield spawn + 5.0 s team wipe,
    // paper Old One (R102-R105) stat/hand overrides + R102 ammo refill and
    // the R105 "You Win!" banner. Numbers/messages live in EndgameRules.

    /** Cancels any pending R101 wipe task and forgets the World Ender; safe at any time / phase. */
    protected void resetWorldEnderState() {
        cancelTask(worldEnderWipeTask);
        worldEnderWipeTask = null;
        worldEnderId = null;
        worldEnderDeadlineAt = 0L;
    }

    /** Fixed R101 World Ender spawn: the midfield plaza centre (see EndgameRules for the red-carpet evidence). */
    protected Location worldEnderSpawnLocation() {
        return new Location(activeWorld, EndgameRules.WORLD_ENDER_SPAWN_X, EndgameRules.WORLD_ENDER_SPAWN_Y,
                EndgameRules.WORLD_ENDER_SPAWN_Z, EndgameRules.WORLD_ENDER_SPAWN_YAW, 0.0f);
    }

    /**
     * Starts the R101 World Ender wipe deadline right after the boss spawned
     * at the fixed midfield point. One-shot task after the archived 5.0 s
     * ({@link EndgameRules#WORLD_ENDER_WIPE_DELAY_TICKS} ticks); guarded by the
     * wave generation so a replaced round's stale task never fires.
     */
    private void onWorldEnderSpawned(final LivingEntity boss) {
        // R2-04 defensive gate: never arm the R101 wipe deadline (or its
        // scheduled task) on a map whose rules disable the Endgame.
        if (!currentMapRules().endgameEnabled()) {
            resetWorldEnderState();
            return;
        }
        resetWorldEnderState();
        final UUID bossId = boss.getUniqueId();
        worldEnderId = bossId;
        worldEnderDeadlineAt = System.currentTimeMillis() + EndgameRules.WORLD_ENDER_WIPE_DELAY_MILLIS;
        final int generation = waveGeneration;
        worldEnderWipeTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            worldEnderWipeTask = null;
            if (generation != waveGeneration) {
                return;
            }
            triggerWorldEnderWipe(bossId);
        }, EndgameRules.WORLD_ENDER_WIPE_DELAY_TICKS);
        final Location at = boss.getLocation();
        plugin.getLogger().info("[endgame] World Ender spawned at " + at.getBlockX() + "," + at.getBlockY()
                + "," + at.getBlockZ() + " (round " + session.getRound() + "); wipe in "
                + EndgameRules.WORLD_ENDER_WIPE_DELAY_MILLIS + "ms unless slain");
        showTitleAll(lang -> Component.text(EndgameRules.worldEnderName(lang), NamedTextColor.RED),
                lang -> Component.text(EndgameRules.worldEnderSpawnSubtitle(lang), NamedTextColor.YELLOW),
                NamedTextColor.RED, NamedTextColor.YELLOW);
    }

    /**
     * R101 wipe deadline reached while the World Ender is still alive:
     * lightning effect + thunder sound on every online participant, then every
     * still-alive participant is knocked down through the existing
     * {@link #downPlayer(Player, String)} (killer "World Ender"): the last one
     * flips the session to GAME_OVER via the normal all-down path
     * ({@code handleGameOverAfterState(false)}), preserving GAME OVER chat,
     * sidebar status and the cleanup countdown. No blocks are affected
     * ({@code strikeLightningEffect} is visual/sound only).
     */
    private void triggerWorldEnderWipe(final UUID bossId) {
        if (session == null || cleaningUp || session.getPhase() != GamePhase.RUNNING
                || !bossId.equals(worldEnderId)) {
            resetWorldEnderState();
            return;
        }
        final TrackedZombie tracked = zombies.get(bossId);
        final LivingEntity boss = tracked == null ? null : tracked.entity();
        if (tracked == null || tracked.kind() != ZombieKind.WORLD_ENDER || boss == null
                || !boss.isValid() || boss.isDead()) {
            resetWorldEnderState();
            return;
        }
        final Location at = boss.getLocation().clone();
        worldEnderDeadlineAt = 0L; // stop the actionbar countdown
        plugin.getLogger().info("[endgame] World Ender wipe -> all players downed at " + at.getBlockX()
                + "," + at.getBlockY() + "," + at.getBlockZ() + " (5.0s ran out)");
        final List<Player> online = onlineParticipants();
        for (final Player player : online) {
            final World world = player.getWorld();
            if (world != null) {
                world.strikeLightningEffect(player.getLocation());
            }
            player.playSound(player.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 0.75f);
            player.playSound(player.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 1.0f, 0.9f);
        }
        broadcast(lang -> Component.text(EndgameRules.worldEnderWipeBroadcast(lang),
                NamedTextColor.RED));
        // Existing all-down -> GAME_OVER flow: down every still-alive participant;
        // the last downPlayer() flips the session to GAME_OVER and runs
        // handleGameOverAfterState(false) (GAME OVER chat/sidebar + cleanup timer).
        for (final GamePlayer gp : new ArrayList<>(session.getPlayers())) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline()) {
                continue;
            }
            downPlayer(player, EndgameRules.WORLD_ENDER_NAME);
        }
        // The wipe banner is shown AFTER downPlayer so the last title the team
        // sees is the lightning one (downPlayer shows REVIVE, and the final
        // all-down GAME OVER title would otherwise overwrite it); the GAME OVER
        // broadcast and sidebar "Status: GAME OVER" still carry the outcome.
        final Title.Times wipeTimes = Title.Times.times(Duration.ofMillis(200),
                Duration.ofMillis(1200), Duration.ofMillis(400));
        for (final Player player : online) {
            if (player != null && player.isOnline()) {
                final String lang = LocalizedText.lang(player);
                player.showTitle(Title.title(
                        Component.text(EndgameRules.worldEnderName(lang),
                                NamedTextColor.RED, TextDecoration.BOLD),
                        Component.text(EndgameRules.worldEnderWipeSubtitle(lang), NamedTextColor.GRAY),
                        wipeTimes));
            }
        }
        if (session != null && session.getPhase() == GamePhase.RUNNING) {
            updateHud();
        }
        resetWorldEnderState();
    }

    /**
     * R101 countdown hint, driven by the existing HUD tick ({@link #maintainZombies})
     * so no extra repeating task is needed: while the wipe deadline is pending
     * and its World Ender is alive, every online participant sees the
     * remaining seconds on the actionbar ({@code "World Ender — 4.2s"}).
     */
    protected void tickWorldEnderWarning(final long now) {
        if (session == null || cleaningUp || session.getPhase() != GamePhase.RUNNING
                || worldEnderDeadlineAt <= 0L || worldEnderId == null) {
            return;
        }
        final TrackedZombie tracked = zombies.get(worldEnderId);
        if (tracked == null || tracked.kind() != ZombieKind.WORLD_ENDER || tracked.entity() == null
                || !tracked.entity().isValid() || tracked.entity().isDead()) {
            return;
        }
        final long remaining = EndgameRules.remainingWipeMillis(worldEnderDeadlineAt, now);
        for (final Player player : onlineParticipants()) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            final String lang = LocalizedText.lang(player);
            player.sendActionBar(Component.text(EndgameRules.worldEnderName(lang), NamedTextColor.RED)
                    .append(Component.text(" — " + EndgameRules.wipeCountdownLabel(remaining, lang),
                            NamedTextColor.YELLOW)));
        }
    }

    /**
     * R101 World Ender killed before the 5.0 s deadline: cancel the pending
     * wipe and log it. The normal {@link #handleEntityDeath} round-clear path
     * then runs the normal round-clear path and moves to R102 (paper Old One).
     */
    private void onWorldEnderSlain() {
        final long remaining = EndgameRules.remainingWipeMillis(worldEnderDeadlineAt, System.currentTimeMillis());
        final boolean pending = worldEnderWipeTask != null && worldEnderDeadlineAt > 0L;
        resetWorldEnderState();
        plugin.getLogger().info("[endgame] World Ender slain in time"
                + (pending ? " (" + remaining + "ms before the wipe)" : "")
                + " -> round " + (session == null ? "?" : session.getRound()) + " clear");
    }

    // --------------------------------------------------------------- cleanup

    protected void abortSetup() {
        cleaningUp = true;
        try {
            m4Runtime.onSessionEnd();
            cancelTask(hudTask);
            hudTask = null;
            cancelTask(reloadBarTask);
            reloadBarTask = null;
            // 2026-12-20: merged power-up bossbar 2-tick refresh task.
            cancelTask(powerUpBarTask);
            powerUpBarTask = null;
            cancelBurstTasks();
            cancelTask(countdownTask);
            countdownTask = null;
            cancelTask(roundTask);
            roundTask = null;
            cancelWaveTasks();
            waveGeneration++;
            cancelTask(windowRepairTask);
            windowRepairTask = null;
            cancelTask(slimeWalkTask);
            slimeWalkTask = null;
            cancelTask(ghastVolleyTask);
            ghastVolleyTask = null;
            cancelTask(heavyChaserTask);
            heavyChaserTask = null;
            clearDoorHolograms();
            sneakRepairNextAt.clear();
            clearComponentDisplays();
            clearZombies();
            restoreBlocks();
            final Set<UUID> restored = new HashSet<>();
            for (final UUID id : new ArrayList<>(snapshots.keySet())) {
                final PlayerSnapshot snapshot = snapshots.remove(id);
                final Player online = Bukkit.getPlayer(id);
                if (snapshot != null && online != null) {
                    try {
                        snapshot.restore(online, null);
                    } catch (final RuntimeException ex) {
                        plugin.getLogger().log(Level.WARNING, "Rollback restore failed for " + online.getName(), ex);
                    }
                    restored.add(id);
                }
                huds.remove(id);
            }
            for (final Map.Entry<UUID, PlayerHud> entry : huds.entrySet()) {
                final Player online = Bukkit.getPlayer(entry.getKey());
                if (online != null && !restored.contains(entry.getKey())) {
                    online.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                    online.sendActionBar(Component.empty());
                    online.resetTitle();
                    online.setExp(0.0f);
                    online.setLevel(0);
                }
            }
        } finally {
            clearPowerUpBars();
            huds.clear();
            windowRuntimes.clear();
            nextWindowBreak.clear();
            burnUntil.clear();
            internalDamageVictims.clear();
            pendingArmorBypass.clear();
            actionBarUntil.clear();
            removeAllChaglugluCarriers();
            recordedChanges.clear();
            blockChanges.clear();
            session = null;
            activeMap = null;
            activeWorld = null;
            activeSpawn = null;
            roundTransitionPending = false;
            countdownLeft = 0;
            resetWaveState();
            waveGeneration++;
            cleaningUp = false;
        }
    }

    protected void cleanupSession(final String reason) {
        if (session == null || cleaningUp) {
            return;
        }
        cleaningUp = true;
        final List<Player> online = onlineParticipants();
        try {
            m4Runtime.onSessionEnd();
            cancelTask(countdownTask);
            countdownTask = null;
            cancelTask(hudTask);
            hudTask = null;
            cancelTask(reloadBarTask);
            reloadBarTask = null;
            // 2026-12-20: merged power-up bossbar 2-tick refresh task.
            cancelTask(powerUpBarTask);
            powerUpBarTask = null;
            cancelBurstTasks();
            cancelTask(roundTask);
            roundTask = null;
            cancelWaveTasks();
            waveGeneration++;
            cancelTask(gameOverTask);
            gameOverTask = null;
            cancelTask(windowRepairTask);
            windowRepairTask = null;
            cancelTask(slimeWalkTask);
            slimeWalkTask = null;
            cancelTask(ghastVolleyTask);
            ghastVolleyTask = null;
            cancelTask(heavyChaserTask);
            heavyChaserTask = null;
            clearDoorHolograms();
            sneakRepairNextAt.clear();
            clearComponentDisplays();
            clearZombies();
            restoreBlocks();

            Location lobby = worldManager.getSpawn("lobby");
            if (lobby == null && !Bukkit.getWorlds().isEmpty()) {
                lobby = Bukkit.getWorlds().get(0).getSpawnLocation();
            }
            final Set<UUID> restored = new HashSet<>();
            for (final UUID id : new ArrayList<>(snapshots.keySet())) {
                final PlayerSnapshot snapshot = snapshots.remove(id);
                final Player player = Bukkit.getPlayer(id);
                if (player == null) {
                    continue;
                }
                try {
                    snapshot.restore(player, lobby);
                } catch (final RuntimeException ex) {
                    plugin.getLogger().log(Level.WARNING, "Restore failed for " + player.getName(), ex);
                    player.getInventory().clear();
                    player.setGameMode(GameMode.ADVENTURE);
                    player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                    if (lobby != null) {
                        player.teleport(lobby);
                    }
                }
                restored.add(id);
            }
            // Snapshot.restore() already puts back each restored player's original
            // scoreboard. Only players that reconnected after quitting (their snapshot
            // was restored and removed at quit time) can still have a runtime HUD
            // without a snapshot; reset exactly those to the main board.
            for (final Map.Entry<UUID, PlayerHud> entry : huds.entrySet()) {
                final Player player = Bukkit.getPlayer(entry.getKey());
                if (player != null && !restored.contains(entry.getKey())) {
                    player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                    player.sendActionBar(Component.empty());
                    player.resetTitle();
                }
            }
            huds.clear();
            for (final Player player : online) {
                if (player.isOnline()) {
                    final String lang = LocalizedText.lang(player);
                    player.sendMessage(Component.text(TextLang.fmt(lang,
                            "Returned to the lobby. ({0})", "已返回大厅。（{0}）",
                            cleanupReasonText(reason, lang)), NamedTextColor.GRAY));
                }
            }
            plugin.getLogger().info("M2 session cleaned up (" + reason + ")");
        } finally {
            // 2026-12-20: also hide the merged power-up bossbar on a normal
            // session end (previously only abortSetup called this) so the bar
            // can never outlive the session it belongs to.
            clearPowerUpBars();
            windowRuntimes.clear();
            nextWindowBreak.clear();
            burnUntil.clear();
            internalDamageVictims.clear();
            pendingArmorBypass.clear();
            actionBarUntil.clear();
            slimeNextAttackAt.clear();
            chainLineageRoot.clear();
            chainLineageSpawned.clear();
            giantNextAttackAt.clear();
            pigZombieBaseSpeed.clear();
            spawnWaveContext.clear();
            removeAllChaglugluCarriers();
            recordedChanges.clear();
            blockChanges.clear();
            session = null;
            activeMap = null;
            activeWorld = null;
            activeSpawn = null;
            roundTransitionPending = false;
            countdownLeft = 0;
            resetWaveState();
            waveGeneration++;
            cleaningUp = false;
        }
    }

    /**
     * task-49: localised display form of an internal cleanup reason (IDs such
     * as {@code "admin stop"} stay unchanged as the method argument).
     */
    private static String cleanupReasonText(final String reason, final String lang) {
        if (!TextLang.isChinese(lang)) {
            return reason == null ? "session ended" : reason;
        }
        if (reason == null) {
            return "对局已结束";
        }
        return switch (reason) {
            case "admin stop" -> "管理员停止";
            case "plugin disable" -> "插件停用";
            case "player quit during countdown" -> "玩家在倒计时期间退出";
            case "last player quit" -> "最后一名玩家退出";
            case "game over" -> "游戏结束";
            case "player quit" -> "玩家退出";
            default -> reason;
        };
    }

    // ------------------------------------------------- task-49 language helpers

    private static String nearestTieKey(final Player player) {
        return player == null ? "" : player.getUniqueId().toString();
    }

    /** Nearer wins; distance ties (<=1e-6) break by UUID for a deterministic pick. */
    private static boolean isPreferredNearest(final Player candidate, final double candidateDistSq,
                                              final Player current, final double currentDistSq) {
        if (current == null) {
            return true;
        }
        if (candidateDistSq < currentDistSq - 1.0e-6) {
            return true;
        }
        if (Math.abs(candidateDistSq - currentDistSq) <= 1.0e-6) {
            return nearestTieKey(candidate).compareTo(nearestTieKey(current)) < 0;
        }
        return false;
    }

    /**
     * task-49: language of the nearest online session participant to a shared
     * world entity (mob nameplate) at spawn; English when none is online/near
     * or there is no session.
     */
    private String nearestParticipantLanguage(final Location at) {
        if (session == null || at == null || at.getWorld() == null) {
            return TextLang.EN;
        }
        Player nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        for (final GamePlayer gp : session.getPlayers()) {
            final Player candidate = Bukkit.getPlayer(gp.getUuid());
            if (candidate == null || !candidate.isOnline()
                    || candidate.getWorld() != at.getWorld()) {
                continue;
            }
            final double distSq;
            try {
                distSq = candidate.getLocation().distanceSquared(at);
            } catch (final RuntimeException ignored) {
                continue;
            }
            if (isPreferredNearest(candidate, distSq, nearest, bestDistSq)) {
                nearest = candidate;
                bestDistSq = distSq;
            }
        }
        return nearest == null ? TextLang.EN : LocalizedText.lang(nearest);
    }
}
