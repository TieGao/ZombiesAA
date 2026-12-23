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
import io.github.zombiesaa.weapon.WeaponCombat;
import io.github.zombiesaa.zombie.ZombieManager;

/**
 * Monster layer: round spawning, zombie equipment/loadout, window pathfinding
 * and board breaking, death handling, downing and session cleanup.
 */

    public abstract class ZombieManager extends GameRuntimeBase {

    /** R4-03 safe subslice: focused UFO operations (state lives in ZombieUfoService). Set once by GameManager. */
    private UfoOperations ufoOperations;
    /** R4-03 safe subslice: focused World Ender operations (state lives in ZombieBossService). Set once by GameManager. */
    private BossOperations bossOperations;
    /** R4-03b: ranged / special-mob operations (state lives in ZombieRangedService). Set once by GameManager. */
    private RangedOperations rangedOperations;
    /** R4-03b: cube/slime operations (state lives in ZombieCubeService). Set once by GameManager. */
    private CubeOperations cubeOperations;
    /** R4-03c: spawn operations (state lives in ZombieSpawnService). Set once by GameManager. */
    private SpawnOperations spawnOperations;
    /** R4-03c: lifecycle operations (state lives in ZombieLifecycleService). Set once by GameManager. */
    private LifecycleOperations lifecycleOperations;

    protected ZombieManager(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
        // 2026-12-20 gap G-05: PDC tag on every fireball our Ghast volleys spawn.
        // 2026-12-20 task-25: PDC marker on every hidden Chagluglu carrier zombie (value = squid UUID).
        this.chaglugluCarrierKey = new NamespacedKey(plugin, "aa_chagluglu_carrier");
        // 2026-12-20 task-35: PDC owner tags for our new mob projectiles and ground hazards.
        this.blazeFireballKey = new NamespacedKey(plugin, "aa_blaze_fireball");
        // 2026-12-21 task-39: ownership PDC beside the literal scoreboard tag "ufo_drop".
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

    /**
     * Wave context of the wave currently being released (main thread only;
     * {@code -1} outside {@link #spawnWave}). {@link #spawnWave} sets these
     * around its synchronous spawn loop and {@link #spawnZombieAt} reads them
     * for the Rainbow Giant sword choice: R85's last Giant (wave index 5 /
     * 30 s), R95's last two (wave indices 4–5 / 26 s, 30 s) and every R90 /
     * R100 Rainbow Giant hold a diamond sword instead of the golden sword
     * (see {@link ZombieRoundStats#mainHandForRound(ZombieKind, int, int, int)}).
     */

    /**
     * Growing small blobs (blob / magma_blob) -> epoch ms of their next growth
     * stage (size 1→2→4→9, see {@link CubeSplitRules}). Removed when the zombie
     * dies or is cleared.
     */

    /**
     * Growing small blobs -> number of consecutive growth attempts that were
     * blocked by a lack of space (see {@link CubeSpawnSafety#MAX_GROW_RETRIES}).
     * Keeps a blob wedged in a corner from trying to grow forever.
     */

    /**
     * Split children of a Mega Blob / Mega Magma that are still on the 7-stage
     * chain (sizes 15/11/7/3/1/0). They are ordinary BLOB/MAGMA_BLOB kinds but
     * must keep splitting instead of taking the small-blob growth path.
     */

    /**
     * Fixed small Magma Cubes summoned by Molten Zombie deaths (task-37):
     * ordinary MAGMA_BLOB kind at fixed Size 2, 60 HP / defense 6 / fast
     * (0.42), never growing and never splitting. Flagged so growCube skips
     * them and tickSlimeWalking/melee uses the fixed Magma Cube stats.
     */

    /**
     * 2026-12-20 15:2x user feedback: "巨型史莱姆没有刷在场地中心 刷错了 应当刷在这里
     * /setblock 0 72 12". The two gigantic cube kings (Mega Blob / Mega Magma) now
     * spawn at this fixed arena-centre block (0,72,12): feet = block centre
     * (0.5, 72.0, 12.5). No random street point, no ±1 jitter.
     */

    // -------------------------------------- R61+ special mobs (G-02, 2026-12-20)
    /**
     * Periodic special-mob effect state: tracked {@link ZombieKind#FIRE_LORD}
     * aura / {@link ZombieKind#GUARDIAN_ZOMBIE} laser UUID -> epoch ms of its
     * next pulse. All cadence/radius/damage numbers are [remake] in
     * {@link SpecialMobRules}. Pruned when the zombie dies/is removed and
     * cleared in {@link #clearZombies()}.
     */

    // -------------------------------------- task-35 ranged / caster mob state
    /** Eye Hunter UUID -> consecutive ticks it has continuously seen its target (max 20). */
    /** Eye Hunter UUID -> epoch ms when its next arrow is allowed. */
    /** Clown thrown TNT item UUID -> hologram TextDisplay UUID that follows the item. */
    /** Live Clown thrown TNT item UUID -> epoch ms when the custom blast is due. */
    /** Clown UUID -> epoch ms of the current throw wind-up end (0 = not winding up). */
    /** Clown UUID -> epoch ms of its next allowed throw (real 3.5 s CD). */
    /** Short-lived Blaze ground-fire patches (real Fire block + player-only burn pulses). */
    /** Blaze UUID -> 3-shot volley state (0.3 s apart, 5.0 s volley CD). */
    /** Player UUID -> epoch ms until which an otherwise unattributed fire-tick down is credited to Blaze. */
    private final Map<UUID, Long> blazeBurnAttributedUntil = new HashMap<>();
    /** Per-zombie spawn wave context (Iron Golem HP/speed/Strength rows are wave-sensitive; see StrengthRules). */
    private final Map<UUID, WaveContext> spawnWaveContext = new HashMap<>();





    /** Wave context captured at spawn for wave-sensitive Iron Golem rows (HP / speed / melee Strength). */
    private record WaveContext(int waveIndex, int waveAtSeconds) {
    }

    /** PDC owner key (String UUID) on Eye Hunter arrows. */
    /** Transient MOVEMENT_SPEED -100% ADD_MULTIPLIED_TOTAL key for Eye Hunter hold-still. */
    /** PDC owner key (String UUID) on Blaze fireballs. */
    private final NamespacedKey blazeFireballKey;
    /** PDC owner key (String UUID) on Clown juggling balls. */

    /**
     * Short-lived killer-name overrides for dead-entity burst damage: when a
     * tracked Da Bomb dies in {@link #handleEntityDeath}, it is already gone
     * from {@code zombies} while its synchronous death blast still damages
     * players. {@link #killerDisplayName(Entity)} checks this map first so a
     * knock-down from that blast is attributed to "Da Bomb".
     */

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

    /** Ranged shooters (Rainbow / Space Blaster family) whose current volley is still being delivered (one in flight max). */

    /** Per-zombie volley token; a delayed shot only fires while its token is still current. */

    /** Delayed shots of in-flight volleys (Rainbow + Space Blaster family), cancelled on death / round end / cleanup. */

    // -------------------------------------------------- Slime / cube walking
    /** Slime-kind zombie UUID -> epoch ms of its next manual melee hit. */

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
    /** Mega king UUID -> descendants spawned so far (the king itself is not counted). */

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



    /** Tracked Ghast UUID -> its triple-fireball volley state. Pruned on death/clear. */

    /** 1-tick task driving {@link #tickGhastVolleys()}; started with the session HUD tasks and cancelled on cleanup. */
    protected BukkitTask ghastVolleyTask;

    /** 1-tick task driving {@link #tickHeavyChasers()} (4 Giant kinds + Iron Golem targeting / Giant walk + melee). */
    protected BukkitTask heavyChaserTask;

    /** PDC marker set on every fireball spawned by our Ghast volleys (identifies them even after the Ghast dies). */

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

    // ------------------------------------ R101-R105 endgame (2026-12-20 G-01)
    /** Tracked World Ender UUID while the R101 boss is alive / its wipe is pending, else null. */
    /** Epoch ms at which the R101 World Ender wipe fires while it is alive, else 0. */
    /** One-shot 5.0 s R101 wipe task; cancelled on boss death / round change / clear / cleanup. */

    /** Reach (blocks) at which the manual slime melee lands. */

    // --------------------------- Giant / Iron Golem street chasers (2026-12-20 15:5x)
    /** Centre distance (blocks) within which a Giant / Iron Golem acquires the nearest living participant. */
    public static final double HEAVY_CHASE_RANGE = 64.0;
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
    public static final double IRON_GOLEM_FOLLOW_RANGE = 16.0;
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
    /**
     * 2026-12-21 20:4x user: "苦力怕不会是瞬爆 而是要执行动画且动画不可像原版被打断".
     * The fuse now runs the vanilla swelling animation for the vanilla creeper
     * fuse length (max swell 30 ticks = 1.5 s). Once lit it cannot be reset by
     * the player walking away, by weapon damage or by any other interruption —
     * the blast itself is still our player-only {@code detonateChargedCreeper}.
     */
    /** Horizontal velocity added per hit on an already-lit Charged Creeper (speed 0, knockback allowed). */
    /**
     * A Blaze keeps its break-board-and-exit state while it is anywhere on the
     * exterior side of a known window. The search radius is intentionally
     * generous so a knockback/random drift cannot make it "lose" the window and
     * fall into the ordinary player-chase branch before it has walked inside.
     */
    public static final double BLAZE_WINDOW_EXIT_SEARCH_RADIUS = 64.0;

    /** Monotonic token source for {@link #rainbowVolleyTokens} (also guards round changes). */

    /**
     * Pending warning-sound tasks for the current round. Task-28: two distinct
     * sets share this list for cancellation only — UFO uses
     * {@link ElderGuardianWarningSequence} (15× Elder Guardian curse, pitch 1.4,
     * volume 1.0, 0..170 ticks; R10 only, per user 2026-12-21 19:28) and Giant uses {@link GiantWarningSequence}
     * (6× converted pitch 2.0 + cure pitch 0.5, lead 180 ticks). Cancelled
     * whenever the round ends / the session is cleaned up.
     */

    // ---------------------------------------------------------- M5 UFO airdrop
    // Task-39 (2026-12-21): from round 10 onward the central UFO opens every
    // round; wave0 ordinary monsters airdrop using the existing wave counts,
    // Sentinel is always UFO-only, ordinary drops are tagged ufo_drop + fall-
    // immune, Sentinel uses Slow Falling, and all state is cleared on landing.
    /** First round that uses the central UFO: R10 (task-39; single source {@link UfoDropRules#FROM_ROUND}). */
    protected static final int UFO_FROM_ROUND = UfoDropRules.FROM_ROUND;
    /** Spawn height just below the central UFO (world blocks at y=105..114 over ~(0,12)). */
    /** Landing-column search box in the arena below the central UFO (block coords). */
    /** Slow Falling lasts far longer than the descent; cleared on landing in maintainZombies. */
    /** Literal temporary scoreboard tag on every UFO-dropped zombie (task-39 confirmed). */
    public static final String UFO_DROP_TAG = "ufo_drop";


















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
    public static boolean isGiantKind(final ZombieKind kind) {
        return kind == ZombieKind.GIANT || kind == ZombieKind.GIANT_IRON
                || kind == ZombieKind.GIANT_DIAMOND || kind == ZombieKind.RAINBOW_GIANT;
    }

    /**
     * Kinds that spawn on the open street points instead of the windows.
     * 2026-12-20 11:1x user feedback: "ghast和giant是固定点位刷 golem，slime
     * 这些的只会刷街道" — giants, ghasts, Iron Golems and every cube mob
     * (Slime/Magma Blob, Mega Blob/Mega Magma) never spawn inside a window.
     */
    public static boolean isStreetSpawnKind(final ZombieKind kind) {
        return isGiantKind(kind) || kind == ZombieKind.IRON_GOLEM || isCubeKind(kind);
    }







    // ---------------------------------------------------------- cube safety

    /** The four cube-mob kinds (all use the Slime/MagmaCube block-footprint checks). */
    public static boolean isCubeKind(final ZombieKind kind) {
        return CubeGroundRules.isCubeKind(kind);
    }

    /** The two gigantic cube kings (12-block body; cannot fit at a window). */
    public static boolean isLargeCube(final ZombieKind kind) {
        return kind == ZombieKind.MEGA_BLOB || kind == ZombieKind.MEGA_MAGMA;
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
    public boolean attachChaglugluCarrier(final org.bukkit.entity.Squid squid, final ZombieKind kind,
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
                        spawnOperations.spawningWaveIndex(), spawnOperations.spawningWaveAtSeconds()));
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
    public boolean isChaglugluCarrier(final Entity entity) {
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
    public void removeChaglugluCarrier(final UUID squidId) {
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
    public void removeAllChaglugluCarriers() {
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
    public void handleChaglugluCarrierDeath(final Entity dead) {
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

















    // --------------------------------------------------------------- zombies

    public void maintainZombies(final long now) {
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
                cubeOperations.cubeNextGrowAt().remove(id);
                cubeOperations.cubeGrowAttempts().remove(id);
                cubeOperations.megaChainCubes().remove(id);
                cubeOperations.fixedMagmaCubes().remove(id);
                cubeOperations.chainLineageRoot().remove(id);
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
            final Long cubeGrowAt = cubeOperations.cubeNextGrowAt().get(id);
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







    /**
     * Registers a living entity's name tag as hidden on the main board and on
     * every online player's active (per-player HUD) scoreboard. Only the Ghast
     * needs this: its Dinnerbone custom name is kept solely for the vanilla
     * upside-down renderer. See {@link HiddenNameTagTeams} for the full why.
     */
    public static void hideFloatingNameTag(final LivingEntity entity) {
        HiddenNameTagTeams.hide(entity);
    }

    /** Releases the hidden-name-tag team entry when an entity dies or is cleared. */
    public static void releaseFloatingNameTag(final Entity entity) {
        HiddenNameTagTeams.release(entity);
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















    /** Rotates {@code direction} by a random offset inside a cone of {@code angleDegrees}. */
    public static Vector spreadDirection(final Vector direction, final double angleDegrees) {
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



































    /** Mutes the equip sound of the four armour slots of a rainbow-armoured zombie. */
    public static void muteRainbowArmorEquipSounds(final EntityEquipment equipment) {
        muteEquipSound(equipment, EquipmentSlot.HEAD);
        muteEquipSound(equipment, EquipmentSlot.CHEST);
        muteEquipSound(equipment, EquipmentSlot.LEGS);
        muteEquipSound(equipment, EquipmentSlot.FEET);
    }

    /** Replaces one equipment slot's item with the same item minus its equip sound. */
    public static void muteEquipSound(final EntityEquipment equipment, final EquipmentSlot slot) {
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
    public static void muteEquipSound(final ItemMeta meta) {
        if (meta == null || !meta.hasEquippable()) {
            return;
        }
        final EquippableComponent equippable = meta.getEquippable();
        SoundCompat.muteEquipSound(equippable);
        meta.setEquippable(equippable);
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
            cancelPowerUpBarTask();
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

    public void cleanupSession(final String reason) {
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
            cancelPowerUpBarTask();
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
            cubeOperations.slimeNextAttackAt().clear();
            cubeOperations.chainLineageRoot().clear();
            cubeOperations.chainLineageSpawned().clear();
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

    // ------------------------------------ R4-03 safe subslice: UFO + World Ender
    //
    // The UFO subsystem (21 methods / 10 fields) and the World Ender boss
    // subsystem (6 methods / 3 fields) now live in runtime.zombie services.
    // These one-line delegators keep every old call site (and the source-text
    // wiring gates) unchanged. The services hold the only state; ZombieManager
    // keeps the live host accessors below.

    /** Install the focused zombie services once from the GameManager constructor. */
    protected void installZombieServices(final UfoOperations ufo, final BossOperations boss) {
        if (ufo == null || boss == null) {
            throw new NullPointerException("zombie services");
        }
        this.ufoOperations = ufo;
        this.bossOperations = boss;
    }

    // ---- live host accessors/callbacks used by ZombieUfoService / ZombieBossService
    public Set<BlockPos> recordedChanges() {
        return recordedChanges;
    }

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

    @Override
    public List<Player> onlineParticipants() {
        return super.onlineParticipants();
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

    private boolean isUfoDropEntity(final Entity entity) {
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

    protected void tickWorldEnderWarning(final long now) {
        bossOperations.tickWorldEnderWarning(now);
    }

    public void onWorldEnderSlain() {
        bossOperations.onWorldEnderSlain();
    }

    /** Operations that ZombieManager calls on the focused UFO service (no runtime import needed here). */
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

    /** Operations that ZombieManager calls on the focused World Ender boss service. */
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

    public void playWorldSound(final Location location, final Sound sound, final float volume, final float pitch) {
        super.playWorldSound(location, sound, volume, pitch);
    }

    public void removeSpawnWaveContext(final UUID id) {
        spawnWaveContext.remove(id);
    }

    public int rainbowArmorFrame() {
        return rainbowArmorFrame;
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

    private boolean isOutsideWindow(final Location where) {
        return rangedOperations.isOutsideWindow(where);
    }

    protected void maintainRangedVolley(final TrackedZombie tracked, final LivingEntity entity, final long now) {
        rangedOperations.maintainRangedVolley(tracked, entity, now);
    }

    private Player nearestVolleyTarget(final LivingEntity shooter, final double maxDistance) {
        return rangedOperations.nearestVolleyTarget(shooter, maxDistance);
    }

    public boolean shouldCancelVanillaBlazeProjectile(final Projectile projectile) {
        return rangedOperations.shouldCancelVanillaBlazeProjectile(projectile);
    }

    public void tickSpecialMobs(final long now) {
        rangedOperations.tickSpecialMobs(now);
    }

    /** Operations that ZombieManager calls on the focused ranged/special-mob service. */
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
    protected void growCube(final TrackedZombie tracked, final LivingEntity entity, final long now) {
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

    /** Operations that ZombieManager calls on the focused cube/slime service. */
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
        return chaglugluCarrierKey;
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

    public Map<UUID, Long> burnUntil() {
        return burnUntil;
    }

    public Map<UUID, Long> zombieNavNext() {
        return zombieNavNext;
    }

    public Set<UUID> internalDamageVictims() {
        return internalDamageVictims;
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

    public boolean roundTransitionPending() {
        return roundTransitionPending;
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

    public int powerUpDropLifetimeSeconds() {
        return powerUpDropLifetimeSeconds;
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

    public void applyKnockback(final Player attacker, final LivingEntity target, final double strength) {
        super.applyKnockback(attacker, target, strength);
    }

    public boolean isZombieOrOwnedProjectile(final Entity damager) {
        return super.isZombieOrOwnedProjectile(damager);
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

    public void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount) {
        lifecycleOperations.damageZombieFromSession(target, attacker, amount);
    }

    public void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount, final double armorBypassAmount) {
        lifecycleOperations.damageZombieFromSession(target, attacker, amount, armorBypassAmount);
    }

    public boolean detonateChargedCreeperOnPlayerHit(final LivingEntity target) {
        return lifecycleOperations.detonateChargedCreeperOnPlayerHit(target);
    }

    public boolean detonateChargedCreeperOnPlayerHit(final Player attacker, final LivingEntity target) {
        return lifecycleOperations.detonateChargedCreeperOnPlayerHit(attacker, target);
    }

    public void downPlayer(final Player player) {
        lifecycleOperations.downPlayer(player);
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

    public boolean jumpToRound(final int roundNumber) {
        return lifecycleOperations.jumpToRound(roundNumber);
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

    /** Operations that ZombieManager calls on the focused spawn service. */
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

    /** Operations that ZombieManager calls on the focused lifecycle service. */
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
}
