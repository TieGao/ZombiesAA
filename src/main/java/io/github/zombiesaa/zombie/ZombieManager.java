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
    /** R4-03d: AI/maintenance operations (state lives in ZombieAiService). Set once by GameManager. */
    private AiOperations aiOperations;
    /** R4-03d: Chagluglu carrier operations (state lives in ZombieCarrierService). Set once by GameManager. */
    private CarrierOperations carrierOperations;
    /** R4-03d: cleanup operations (state lives in ZombieCleanupService). Set once by GameManager. */
    private CleanupOperations cleanupOperations;
    /** R4-03d: FX operations (state lives in ZombieFxService). Set once by GameManager. */
    private FxOperations fxOperations;

    protected ZombieManager(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
        // 2026-12-20 gap G-05: PDC tag on every fireball our Ghast volleys spawn.
        // 2026-12-20 task-25: PDC marker on every hidden Chagluglu carrier zombie (value = squid UUID).
        // 2026-12-20 task-35: PDC owner tags for our new mob projectiles and ground hazards.
        this.blazeFireballKey = new NamespacedKey(plugin, "aa_blaze_fireball");
        // 2026-12-21 task-39: ownership PDC beside the literal scoreboard tag "ufo_drop".
        // 2026-12-23: cancels vanilla's +0.05 angry modifier (minecraft:attacking)
        // on Pig Zombies so non-RIP / above-half RIP keep the CSV base speed.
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
    public record WaveContext(int waveIndex, int waveAtSeconds) {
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

    /** PDC marker on every hidden Chagluglu carrier zombie, holding its squid's UUID (safety net for orphaned carriers). */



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
    /** [remake] ms between two manual Giant melee hits (same 1.0 s cadence as the vanilla 20-tick mob attack). */
    /** Horizontal centre distance at which a Giant stops issuing paths and starts using manual melee. */
    /** Height above the Giant's feet used as the melee line-of-sight origin (torso; the vanilla eye is ~8.7 blocks up). */

    // ---------------------- task-22 Iron Golem authoritative melee (user 2026-12-21)
    /** Iron Golem Follow Range (user): 16.0 blocks. */
    public static final double IRON_GOLEM_FOLLOW_RANGE = 16.0;
    /** Iron Golem melee trigger distance (user 2026-12-22): 2.0 blocks (horizontal centre). */
    /** Iron Golem attack cooldown (user): 1.5 s. */
    /**
     * 2026-12-21 21:xx user ("铁傀儡击飞索敌应当有y轴限制"): vertical acquisition
     * band for the Iron Golem. Recognition (Follow Range 16.0) still bounds the
     * 3-D distance, but a player more than this many blocks above / below the
     * golem is never locked as its target (no cross-floor / through-ceiling
     * aggro). [remake]: the user gave no authoritative vertical figure; 4.0
     * blocks (~2 player heights) is a conservative band that still allows
     * normal jumping / 1-block terraces. Giants keep their existing rule.
     */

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

    public List<BlockChange> blockChanges() {
        return blockChanges;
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

    public Map<String, WindowRuntime> windowRuntimes() {
        return windowRuntimes;
    }

    public double windowBreakRadius() {
        return windowBreakRadius;
    }

    public long windowBreakIntervalMillis() {
        return windowBreakIntervalMillis;
    }

    public Location interiorWindowSpot(final WindowRuntime runtime) {
        return super.interiorWindowSpot(runtime);
    }

    public boolean breakWindowBoardAt(final WindowRuntime runtime, final int index) {
        return super.breakWindowBoardAt(runtime, index);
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

    public void handleEntityTarget(final EntityTargetEvent event) {
        aiOperations.handleEntityTarget(event);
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

    /** Operations that ZombieManager calls on the focused AI/maintenance service. */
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

    /** Operations that ZombieManager calls on the focused Chagluglu carrier service. */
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

    // ---- old cleanup method names -> ZombieCleanupService
    public void abortSetup() {
        cleanupOperations.abortSetup();
    }

    public void cleanupSession(final String reason) {
        cleanupOperations.cleanupSession(reason);
    }

    /** Operations that ZombieManager calls on the focused cleanup service. */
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

    public void tickRainbowArmor() {
        fxOperations.tickRainbowArmor();
    }

    /** Operations that ZombieManager calls on the focused FX service. */
    public interface FxOperations {
        void tickRainbowArmor();

        int rainbowArmorFrame();
    }
}
