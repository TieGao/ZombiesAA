package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.runtime.lifecycle.PlayerSummaryChat;
import io.github.zombiesaa.core.session.DifficultyRoundRules;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameIntroText;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.MapInterfaceText;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.zombie.AaDamageRules;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LargeFireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import io.github.zombiesaa.zombie.ZombieManager;
import io.github.zombiesaa.zombie.EndgameRules;
import io.github.zombiesaa.zombie.FireballRules;
import io.github.zombiesaa.zombie.SpecialMobRules;
import io.github.zombiesaa.zombie.VanillaMobVariants;
import io.github.zombiesaa.zombie.ZombieCollisionTeams;
import io.github.zombiesaa.zombie.ZombieTags;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;


/**
 * Zombie lifecycle service (R4-03c): round clear/next round, death/down, explosion/detonation, Ghast/FireLord/Guardian, abort/cleanup.
 * Live runtime is reached through the {@link ZombieManager} host (no state copies).
 */
public final class ZombieLifecycleService implements ZombieOperations.LifecycleOperations {

    private final GameManager host;
    private final DeadEndMobService deadEndMobs;
    private final Map<UUID, String> deathKillerNames = new HashMap<>();
    private final Map<UUID, GhastVolleyState> ghastVolleys = new HashMap<>();
    private final NamespacedKey ghastFireballKey;
    private static final float GHAST_LOOK_MAX_YAW_STEP_DEGREES = 10.0f;
    private static final int CHARGED_CREEPER_FUSE_TICKS = 30;
    private static final double CHARGED_CREEPER_REPEL_STRENGTH = 0.35;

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


    public ZombieLifecycleService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
        this.deadEndMobs = new DeadEndMobService(host);
        this.ghastFireballKey = new NamespacedKey(host.plugin(), "aa_ghast_fireball");
    }

    /** P7 R7-02 hook: forwards an uncancelled, non-downing player hit to the DE profile driver. */
    public void handleDeadEndPlayerHit(final org.bukkit.event.entity.EntityDamageByEntityEvent event,
                                       final org.bukkit.entity.Player player) {
        deadEndMobs.onPlayerHitEvent(event, player);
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


    public void handleGameOverAfterState(final boolean victory) {
        if (host.session() == null || host.session().getPhase() != GamePhase.GAME_OVER || host.gameOverTask() != null) {
            return;
        }
        host.cancelCountdownTask();
        host.cancelRoundTask();
        host.incrementWaveGeneration();
        host.resetWaveState();
        host.setRoundTransitionPending(false);
        clearZombies();
        if (victory) {
            final int rounds = host.activeMap() == null ? 0
                    : DifficultyRoundRules.maxDisplayRound(host.activeMap().id(),
                            host.session().getDifficulty(),
                            host.activeMap().maxRound(host.session().getDifficulty(), host.session().isRipExtendedActive()));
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
            for (final Player player : host.onlineParticipants()) {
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
            host.broadcastLocalized(lang -> Component.text(EndgameRules.victoryBroadcast(rounds, lang),
                    NamedTextColor.GOLD));
        } else {
            // 2026-12-23 user: both victory and defeat settlements use
            // "坚持到了第 N 回合"; on defeat N = current display round - 1
            // (only completed rounds count). Screenshot 01_11.49.16 showed
            // "游戏结束！" + "你坚持到了第6回合！" (current round was 7).
            final int reachedRounds = EndgameRules.settlementRounds(host.session().getDisplayRound(), false);
            showGameOverBanner(reachedRounds);
            host.broadcastLocalized(lang -> Component.text(EndgameRules.gameOverBroadcast(reachedRounds, lang),
                    NamedTextColor.RED));
        }
        // Original Hypixel end-of-game flow: each participant also receives
        // their own "Zombies - mm:ss (Round N)" stat block in chat.
        for (final Player player : host.onlineParticipants()) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            final GamePlayer summaryPlayer = host.session().getPlayer(player.getUniqueId());
            if (summaryPlayer != null) {
                PlayerSummaryChat.send(player, host.session(), summaryPlayer);
            }
        }
        host.updateHud();
        // 2026-12-21 20:1x user: the game-over / victory phase must last until
        // the Ender Dragon death sound finishes playing (both outcomes now play
        // it). Keep the configured delay as a floor, but never return to the
        // lobby before the sound is done.
        final int delayTicks = Math.max(Math.max(0, host.gameOverDelaySeconds()) * 20,
                EndgameRules.ENDER_DRAGON_DEATH_SOUND_TICKS + 110);
        host.setGameOverTask(Bukkit.getScheduler().runTaskLater(host.plugin(), () -> {
            host.setGameOverTask(null);
            host.cleanupSession("game over");
        }, delayTicks));
    }

    public void clearZombies() {
        deadEndMobs.clear();
        host.cancelGiantWarnings();
        host.cancelMobRangedAttacks();
        host.clearUfoRoundState();
        // 2026-12-20 endgame G-01: cancel any pending R101 wipe and forget the boss.
        host.resetWorldEnderState();
        // 2026-12-20 gap G-05: forget all Ghast volley schedules and remove any
        // of our tagged fireballs still in flight so nothing can hurt a player
        // or explode after the round / session() (or game over) ended.
        ghastVolleys.clear();
        final List<TrackedZombie> snapshot = new ArrayList<>(host.zombies().values());
        host.zombies().clear();
        host.nextWindowBreak().clear();
        host.burnUntil().clear();
        host.internalDamageVictims().clear();
        host.pendingArmorBypass().clear();
        host.zombieNavNext().clear();
        host.giantNextAttackAt().clear();
        host.pigZombieBaseSpeed().clear();
        host.clearSpawnWaveContext();
        host.cubeNextGrowAt().clear();
        host.cubeGrowAttempts().clear();
        host.megaChainCubes().clear();
        host.fixedMagmaCubes().clear();
        host.chainLineageRoot().clear();
        host.chainLineageSpawned().clear();
        host.clearSpecialMobNextAt();
        deathKillerNames.clear();
        // Task-52: removed zombies() can no longer drop their scheduled power-up;
        // forget every pending designation / bound carrier of the round.
        host.m4Runtime().onZombiesClearedPowerUps();
        // 2026-12-20 task-25: the hidden Chagluglu carrier zombies() are not in
        // `zombies()`; remove every pair (even one whose squid already vanished)
        // and forget the mapping before the tracked entities are removed.
        host.removeAllChaglugluCarriers();
        for (final TrackedZombie tracked : snapshot) {
            if (tracked.entity().isValid()) {
                ZombieFxService.releaseFloatingNameTag(tracked.entity());
                tracked.entity().remove();
            }
        }
        ZombieCollisionTeams.clearAll();
        // Safety net for a zombie that was spawned but failed before it was
        // registered in `zombies()` (or survived a chunk boundary): sweep loaded
        // entities carrying this session()'s PDC tag.
        if (host.activeWorld() != null && host.session() != null) {
            final String sessionId = host.session().getId().toString();
            for (final Entity entity : host.activeWorld().getEntities()) {
                if (entity instanceof LivingEntity living
                        && (sessionId.equals(living.getPersistentDataContainer()
                        .get(host.zombieKey(), PersistentDataType.STRING))
                        // 2026-12-20 task-25: orphaned Chagluglu carriers carry
                        // their own PDC marker (value = squid UUID).
                        || living.getPersistentDataContainer().has(
                                host.chaglugluCarrierKey(), PersistentDataType.STRING))) {
                    ZombieFxService.releaseFloatingNameTag(living);
                    living.remove();
                }
            }
        }
        // Any vanilla jockey chicken left behind by a zombie that died during
        // this round/session() must not survive the round cleanup either.
        if (host.activeWorld() != null) {
            VanillaMobVariants.removeJockeyChickens(host.activeWorld());
        }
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
    public String killerDisplayName(final Entity entity) {
        if (entity == null) {
            return "Unknown";
        }
        final String override = deathKillerNames.get(entity.getUniqueId());
        if (override != null) {
            return override;
        }
        // P7 R7-02: DE profile tags take precedence over the underlying slot
        // name (e.g. Bombie must not be reported as "Molten Zombie").
        final String profileName = DeadEndMobService.profileDisplayName(
                ZombieTags.profileIdFromTags(entity.getScoreboardTags()));
        if (profileName != null) {
            return profileName;
        }
        if (entity.getScoreboardTags().contains("zombiesaa_summon_endermite")) {
            return "Endermite";
        }
        if (entity.getScoreboardTags().contains("zombiesaa_summon_silverfish")) {
            return "Silverfish";
        }
        final ZombieKind taggedDisplayKind = ZombieTags.displayKindFromTags(entity.getScoreboardTags());
        if (taggedDisplayKind != null) {
            return taggedDisplayKind.displayName();
        }
        final TrackedZombie tracked = host.zombies().get(entity.getUniqueId());
        if (tracked != null) {
            return ZombieTags.attributionKind(tracked.kind()).displayName();
        }
        // 2026-12-20 task-25: the hidden Chagluglu carrier zombie is not tracked;
        // when its melee knocks a player down the kill must still be attributed
        // to "Chagluglu" rather than the vanilla entity name "Zombie".
        if (host.isChaglugluCarrier(entity)) {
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
    public void igniteChargedCreeper(final LivingEntity creeper) {
        if (creeper == null || host.session() == null || host.cleaningUp()
                || host.session().getPhase() != GamePhase.RUNNING
                || !creeper.isValid() || creeper.isDead()) {
            return;
        }
        final TrackedZombie tracked = host.zombies().get(creeper.getUniqueId());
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

    // ----------------------------------------------------------- zombie death

    /** Called at MONITOR priority for living entity deaths. */
    public void handleEntityDeath(final EntityDeathEvent event) {
        if (host.session() == null || host.cleaningUp()) {
            return;
        }
        final UUID entityId = event.getEntity().getUniqueId();
        ZombieFxService.releaseFloatingNameTag(event.getEntity());
        ZombieCollisionTeams.leave(event.getEntity());
        final TrackedZombie tracked = host.zombies().remove(entityId);
        if (tracked == null) {
            // 2026-12-20 task-25: hidden Chagluglu carrier zombies() are not in
            // `zombies()`. If a carrier dies (void, /kill, ...) its squid must not
            // be left behind: settle the tracked squid through its normal death
            // flow (see handleChaglugluCarrierDeath).
            host.handleChaglugluCarrierDeath(event.getEntity());
            return;
        }
        // 2026-12-20 task-25: a tracked Chagluglu squid died -> remove its
        // hidden carrier zombie together with it.
        host.removeChaglugluCarrier(entityId);
        host.nextWindowBreak().remove(entityId);
        host.burnUntil().remove(entityId);
        host.giantNextAttackAt().remove(entityId);
        host.pigZombieBaseSpeed().remove(entityId);
        host.removeSpawnWaveContext(entityId);
        host.cubeNextGrowAt().remove(entityId);
        host.cubeGrowAttempts().remove(entityId);
        // Keep chainLineageRoot until splitCubeOnDeath: removing it here made
        // every chain child its own lineage root and reset the 126-child budget
        // (the giant-cube infinite multiplication report).
        host.fixedMagmaCubes().remove(entityId);
        host.clearRainbowVolleyState(entityId);
        host.clearMobRangedState(entityId, tracked.kind());
        host.clearUfoDropState(event.getEntity());
        event.getDrops().clear();
        event.setDroppedExp(0);
        if (host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Player killer = event.getEntity().getKiller();
        if (killer != null && host.session().getPlayer(killer.getUniqueId()) != null) {
            // Original AA pays gold for damage dealt (one hit-gold award per
            // projectile/pellet in fireShot, or per knife hit). The kill itself
            // only records the kill and decrements the remaining counter here;
            // it must not pay the old M2 +10 G kill bonus on top.
            host.session().recordZombieKill(killer.getUniqueId(), 0L);
            if (host.weaponSkills() != null) {
                host.weaponSkills().onZombieKilledForSkill(killer, tracked.kind());
            }
            killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.55f, 1.7f);
        } else {
            host.session().discardRemainingZombie();
        }
        // 2026-12-20 endgame G-01: R101 World Ender slain before the 5.0 s wipe
        // (cancel the deadline; the normal round-clear below moves to R102);
        // R102's paper Old One grants the team's ammo refill.
        // R2-04: World Ender death handling and the R102 ammo-refill bonus
        // belong to the AA Endgame; Standard30 (endgameEnabled=false) never
        // enters either branch.
        if (tracked.kind() == ZombieKind.WORLD_ENDER && host.currentMapRules().endgameEnabled()) {
            host.onWorldEnderSlain();
        } else if (tracked.kind() == ZombieKind.HEROBRINE) {
            host.onHerobrineSlain(entityId);
        } else if (tracked.kind() == ZombieKind.THE_OLD_ONE
                && host.currentMapRules().endgameEnabled()
                && EndgameRules.isAmmoRefillRound(host.session().getRound())) {
            final int refilled = host.session().refillAllAmmoForEndgame();
            host.broadcastLocalized(lang -> Component.text(EndgameRules.ammoRefillMessage(lang),
                    NamedTextColor.GREEN));
            host.plugin().getLogger().info("[endgame] R102 paper Old One slain -> ammo refilled for "
                    + refilled + " player(s)");
        }
        // Task-52: pass the dying entity's UUID so the fixed-round power-up
        // assigned to a designated monster drops at this death location (the
        // legacy location-only overload stays as the transitional fallback).
        host.m4Runtime().onZombieKilled(entityId, event.getEntity().getLocation().clone(),
                host.powerUpDropChance(), host.powerUpDropLifetimeSeconds());
        // G-02 (2026-12-20): Da Bomb death explosion. Accounted before the
        // round-clear check; normal death kill/gold above is not repeated and
        // only players are damaged (no blocks/fire/other zombies()).
        final String deathProfile = ZombieTags.profileIdFromTags(event.getEntity().getScoreboardTags());
        if (deathProfile != null) {
            // P7 R7-02: a map profile override (e.g. DE) replaces the AA slot's
            // death hooks so borrowing a slot (Magma/Worm/Molten/FireLord)
            // never leaks AA worm/molten/bomb behaviours into DE.
            deadEndMobs.onProfileDeath(deathProfile, event.getEntity());
        } else {
            detonateDaBomb(tracked.kind(), event.getEntity());
            // M5: Slime / Magma Cube death split. Runs BEFORE the round-clear check
            // so the split children are counted in remainingZombies in the same
            // tick the parent dies (no "round cleared while children are about to
            // spawn" window).
            host.splitCubeOnDeath(tracked.kind(), event.getEntity());
            // G-02 (2026-12-20): Molten Zombie death -> 3 small magma_blob children.
            host.spawnMoltenSplit(tracked.kind(), event.getEntity());
            // M5 (16:0x): Worm Zombie → one Earthworm (baby zombie, Sandworm head).
            host.spawnWormVariant(tracked.kind(), event.getEntity());
        }
        host.onWaveZombieKilled(entityId);
        if (host.session().getPhase() == GamePhase.RUNNING && host.session().isRoundClear()) {
            onRoundCleared();
        } else {
            host.updateHud();
        }
    }

    /** Formats an elapsed duration as {@code M:SS} or {@code MM:SS} (e.g. {@code 6:28}). */
    private static String formatRoundClearTime(final long elapsedMillis) {
        final long totalSeconds = Math.max(0L, elapsedMillis) / 1000L;
        return String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60L, totalSeconds % 60L);
    }

    /**
     * Triggers the Charged Creeper fuse when {@code target} is a live tracked
     * {@link ZombieKind#CHARGED_CREEPER}; returns true when the hit was taken
     * over by the fuse (RUNNING session(), live tracked victim).
     *
     * <p>2026-12-21 20:4x user ("苦力怕不会是瞬爆 而是要执行动画且动画不可像原版
     * 被打断"): a player hit no longer detonates instantly — it lights the
     * uninterruptible vanilla fuse ({@link #igniteChargedCreeper}), the
     * swelling animation plays for 1.5 s and the blast is applied by
     * {@link #detonateChargedCreeper} when the vanilla explosion primes. The
     * hit damage is swallowed for the whole fuse, so shooting the creeper can
     * never interrupt or shorten the animation.</p>
     */
    public boolean detonateChargedCreeperOnPlayerHit(final LivingEntity target) {
        if (target == null || host.session() == null || host.cleaningUp()
                || host.session().getPhase() != GamePhase.RUNNING
                || !target.isValid() || target.isDead()) {
            return false;
        }
        final TrackedZombie tracked = host.zombies().get(target.getUniqueId());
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
    public boolean detonateChargedCreeperOnPlayerHit(final Player attacker,
                                                        final LivingEntity target) {
        if (target == null) {
            return false;
        }
        final TrackedZombie tracked = host.zombies().get(target.getUniqueId());
        if (tracked == null || tracked.kind() != ZombieKind.CHARGED_CREEPER) {
            return false;
        }
        if (attacker != null && isChargedCreeperFuseLit(target)) {
            host.applyKnockback(attacker, target, CHARGED_CREEPER_REPEL_STRENGTH);
        }
        return detonateChargedCreeperOnPlayerHit(target);
    }

    /**
     * Settles a tracked zombie that removed itself (Charged Creeper
     * detonation): the same bookkeeping as the invalid-entity branch of
     * {@link #maintainZombies} / the no-killer branch of
     * {@link #handleEntityDeath} — drop every per-zombie state entry, decrement
     * remaining zombies() while RUNNING and run the round-clear check.
     */
    private void settleSelfDetonated(final UUID zombieId) {
        final TrackedZombie tracked = host.zombies().remove(zombieId);
        if (tracked == null) {
            return;
        }
        host.nextWindowBreak().remove(zombieId);
        host.burnUntil().remove(zombieId);
        host.zombieNavNext().remove(zombieId);
        host.cubeNextGrowAt().remove(zombieId);
        host.cubeGrowAttempts().remove(zombieId);
        host.megaChainCubes().remove(zombieId);
        host.fixedMagmaCubes().remove(zombieId);
        host.chainLineageRoot().remove(zombieId);
        host.removeChaglugluCarrier(zombieId);
        host.clearRainbowVolleyState(zombieId);
        host.clearMobRangedState(zombieId, tracked.kind());
        host.clearUfoDropState(tracked.entity());
        ghastVolleys.remove(zombieId);
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        host.session().discardRemainingZombie();
        if (host.session().isRoundClear()) {
            onRoundCleared();
        } else {
            host.updateHud();
        }
    }

    /**
     * Spawns one tagged, non-incendiary {@link LargeFireball} from the Ghast's
     * eye toward {@code target} with the [remake] centred yaw fan of
     * {@link FireballRules#ghastSpreadYawDegrees(int)}. Shooter is the Ghast
     * (so a direct hit on a player is attributed to it and direct hits on
     * tracked zombies() are already cancelled as zombie-owned projectile damage).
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
            host.plugin().getLogger().log(Level.WARNING, "Could not launch Ghast fireball", ex);
        }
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
    public void tickGhastVolleys() {
        if (host.session() == null || host.cleaningUp() || host.activeWorld() == null) {
            return;
        }
        if (host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        final long now = System.currentTimeMillis();
        // Task-39: every-tick landing cleanup for UFO drops and green dust at
        // the actual lime-pane positions while the R10+ visuals are active.
        host.tickUfoDropStates();
        host.tickUfoVisuals();
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        // Drop state of Ghasts that died / were removed / are no longer tracked.
        final Iterator<Map.Entry<UUID, GhastVolleyState>> stateIterator = ghastVolleys.entrySet().iterator();
        while (stateIterator.hasNext()) {
            final Map.Entry<UUID, GhastVolleyState> entry = stateIterator.next();
            final TrackedZombie tracked = host.zombies().get(entry.getKey());
            final LivingEntity ghast = tracked == null ? null : tracked.entity();
            if (tracked == null || tracked.kind() != ZombieKind.GHAST || ghast == null
                    || !ghast.isValid() || ghast.isDead()) {
                stateIterator.remove();
            }
        }
        for (final Map.Entry<UUID, TrackedZombie> entry : host.zombies().entrySet()) {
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
            final Player target = host.nearestAlivePlayer(ghast.getLocation());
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
        // existing 1-tick task (started with the session() HUD tasks, cancelled
        // on every cleanup), so no extra Bukkit task is needed.
        host.tickSpecialMobs(System.currentTimeMillis());
        deadEndMobs.tick(System.currentTimeMillis());
    }

    private static boolean isChargedCreeperFuseLit(final LivingEntity target) {
        return target instanceof org.bukkit.entity.Creeper creeper
                && (creeper.isIgnited() || creeper.getFuseTicks() > 0);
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
        if (attacker != null && host.session() != null
                && host.session().getPlayer(attacker.getUniqueId()) != null
                && detonateChargedCreeperOnPlayerHit(attacker, target)) {
            return;
        }
        host.superDamageZombieFromSession(target, attacker, amount);
    }

    /** Bypass-carrying overload; see {@link #damageZombieFromSession(LivingEntity, Player, double)}. */
    @Override
    public void damageZombieFromSession(final LivingEntity target, final Player attacker,
                                        final double amount, final double armorBypassAmount) {
        if (attacker != null && host.session() != null
                && host.session().getPlayer(attacker.getUniqueId()) != null
                && detonateChargedCreeperOnPlayerHit(attacker, target)) {
            return;
        }
        host.superDamageZombieFromSession(target, attacker, amount, armorBypassAmount);
    }

    public void onRoundCleared() {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING || host.roundTransitionPending()
                || !host.session().isRoundClear() || host.hasPendingWaves()) {
            return;
        }
        host.setRoundTransitionPending(true);
        // Task-52: discard this round's still-undropped power-up assignments
        // (an unkilled designated monster must never drop after the round end;
        // this also covers the final-round victory return below).
        host.m4Runtime().onRoundClearedPowerUps();
        // A cleared round cannot spawn its Giants/UFO drops any more; drop the
        // tail of any shared UFO/Giant warning still pending.
        host.cancelGiantWarnings();
        host.cancelMobRangedAttacks();
        host.clearUfoRoundState();
        // 2026-12-20 endgame G-01: a cleared round can never carry a pending
        // R101 wipe into the intermission / next round.
        host.resetWorldEnderState();
        final int current = host.session().getRound();
        if (current >= host.activeMap().maxRound(host.session().getDifficulty(), host.session().isRipExtendedActive())) {
            if (host.session().markGameOver(true)) {
                handleGameOverAfterState(true);
            }
            return;
        }
        // 2026-12-20 user feedback: rounds now chain directly — the old
        // "ROUND N CLEAR / Next round in Ns" title and chat were removed and
        // the next round starts on the next tick. roundGapSeconds is kept for
        // config compatibility only and no longer delays the transition.
        broadcastRoundClearTime(current);
        host.setRoundTask(Bukkit.getScheduler().runTask(host.plugin(), this::startNextRound));
        host.updateHud();
    }

    /** True for a fireball spawned by {@link #tickGhastVolleys()} (PDC tag survives its shooter's death). */
    public boolean isGhastFireball(final Projectile projectile) {
        return projectile != null
                && projectile.getPersistentDataContainer().has(ghastFireballKey, PersistentDataType.BYTE);
    }

    /** True for a task-35 Blaze fireball tagged by {@link #fireBlazeFireball}. */
    public boolean isBlazeFireball(final Projectile projectile) {
        return projectile != null
                && projectile.getPersistentDataContainer().has(host.blazeFireballKey(), PersistentDataType.STRING);
    }

    public void startNextRound() {
        host.clearRoundTask();
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        host.setRoundTransitionPending(false);
        final boolean ripExt = host.session().isRipExtendedActive();
        final int next = DifficultyRoundRules.nextSourceRound(host.activeMap().id(),
                host.session().getDifficulty(), host.session().getRound(),
                host.activeMap().maxRound(host.session().getDifficulty(), ripExt));
        if (next < 1) {
            if (host.session().markGameOver(true)) {
                handleGameOverAfterState(true);
            }
            return;
        }
        final RoundDefinition round = host.activeMap().round(next, host.session().getDifficulty(), ripExt).orElse(null);
        if (round == null) {
            if (host.session().markGameOver(true)) {
                handleGameOverAfterState(true);
            }
            return;
        }
        host.spawnRound(next);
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
    public void fireLordAuraPulse(final LivingEntity fireLord) {
        final Location center = fireLord.getLocation();
        final World world = center.getWorld();
        if (world == null || host.session() == null) {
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
        for (final GamePlayer gp : host.session().getPlayers()) {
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
            // Overlapping AA auras must not repeatedly clear the hurt window.
            if (!host.session().isAlienArcadium()) {
                player.setNoDamageTicks(0);
            }
            player.damage(SpecialMobRules.FIRE_LORD_AURA_DAMAGE, fireLord);
            hit++;
            if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                break;
            }
        }
        if (hit > 0) {
            host.plugin().getLogger().fine("[fire_lord] aura pulse hit " + hit
                    + " player(s) within " + SpecialMobRules.FIRE_LORD_AURA_RADIUS + " blocks");
        }
    }

    // ------------------------------------ R61+ special mobs (G-02, 2026-12-20)
    // Molten Zombie death split, Da Bomb death explosion, Fire Lord burning
    // aura and Guardian Zombie periodic laser. All numbers are [remake] in
    // SpecialMobRules; every player hit goes through Player#damage(amount,
    // sessionZombie) so the existing GameManager.handleEntityDamage down
    // logic and the existing killerDisplayName attribution still apply.

    /**
     * Da Bomb death explosion (G-02; task-36 round scaling): a plugin()-controlled
     * radius-4 blast with linear player damage, vanilla explosion sound +
     * smoke/flame particles. R66 baseline is 14 -> 8; damage scales 1×–2× with
     * the round via {@link SpecialMobRules#daBombRoundScale(int)} following
     * the xAlign HP anchors (R66 50 / R86 75 / R96 100 HP), giving 21 -> 12 at
     * R86 and 28 -> 16 at R96+ [remake derivation]. It does NOT create an
     * Explosion, so blocks/fire are never touched, and only participants are
     * damaged (other session() zombies() are never hurt). Runs after the normal
     * death accounting in {@link #handleEntityDeath}: the bomb's own kill/gold
     * has already been settled and is never repeated here.
     */
    private void detonateDaBomb(final ZombieKind kind, final LivingEntity dead) {
        if (kind != ZombieKind.DA_BOMB || dead == null || host.session() == null
                || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Location center = dead.getLocation().clone();
        final World world = center.getWorld();
        if (world == null) {
            return;
        }
        // The bomb is already removed from `zombies()` at the top of
        // handleEntityDeath; keep its display name available synchronously for
        // the knock-down attribution of this blast.
        deathKillerNames.put(dead.getUniqueId(), kind.displayName());
        final int round = host.session().getRound();
        final double maxDamage = SpecialMobRules.daBombMaxDamage(round);
        final double minDamage = SpecialMobRules.daBombMinDamage(round);
        final int hit;
        try {
            hit = host.damagePlayersAround(center,
                    distance -> SpecialMobRules.daBombExplosionDamage(distance, round), dead);
        } finally {
            deathKillerNames.remove(dead.getUniqueId());
        }
        world.spawnParticle(Particle.EXPLOSION, center.clone().add(0.0, 0.5, 0.0), 1, 0.0, 0.0, 0.0, 0.0);
        world.spawnParticle(Particle.CLOUD, center.clone().add(0.0, 0.6, 0.0), 14, 1.1, 0.6, 1.1, 0.04);
        world.spawnParticle(Particle.LARGE_SMOKE, center.clone().add(0.0, 0.8, 0.0), 8, 0.9, 0.7, 0.9, 0.03);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE,
                SpecialMobRules.DA_BOMB_SOUND_VOLUME, SpecialMobRules.DA_BOMB_SOUND_PITCH);
        host.plugin().getLogger().info("[bomb] Da Bomb detonated at " + center.getBlockX() + ","
                + center.getBlockY() + "," + center.getBlockZ() + " (remake radius "
                + SpecialMobRules.DA_BOMB_EXPLOSION_RADIUS + ", round " + round + ", dmg "
                + maxDamage + "->" + minDamage
                + "): " + hit + " player(s) hit; no blocks/fire/zombie damage");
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

    /** True for a tagged Ghast fireball, a tracked zombie or a tracked-zombie-owned projectile. */
    private boolean isSessionExplosionSource(final Entity entity) {
        if (entity == null) {
            return false;
        }
        if (entity instanceof final Fireball fireball && isGhastFireball(fireball)) {
            return true;
        }
        if (host.zombies().containsKey(entity.getUniqueId()) || host.isZombieOrOwnedProjectile(entity)) {
            return true;
        }
        return entity instanceof final Projectile projectile
                && projectile.getShooter() instanceof final Entity shooter
                && host.zombies().containsKey(shooter.getUniqueId());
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
    public boolean guardianLaserPulse(final LivingEntity guardian) {
        final Location from = guardian.getLocation();
        final World world = from.getWorld();
        if (world == null || host.session() == null) {
            return false;
        }
        final Player target = host.nearestAlivePlayer(from);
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
        final boolean aa = host.session().isAlienArcadium();
        if (!aa) {
            target.setNoDamageTicks(0);
        }
        final double damage = aa ? AaDamageRules.bolt(ZombieKind.GUARDIAN_ZOMBIE, host.session().getRound())
                : SpecialMobRules.GUARDIAN_LASER_DAMAGE;
        target.damage(damage, guardian);
        host.plugin().getLogger().fine("[guardian] laser hit " + target.getName() + " for "
                + damage + " (remake, range "
                + SpecialMobRules.GUARDIAN_LASER_RANGE + ")");
        return true;
    }

    /**
     * Candidate radii (blocks from the dying cube's feet) tried in the eight
     * compass directions when the preferred split spot has no room. 0.5–4.0
     * covers the block columns around {@code base} that still lie inside a Mega
     * king's validated 13×13 footprint for the size-15 children, and further out
     * for the smaller stages.
     */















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
     * to this session().
     * <ul>
     *   <li>A fireball tagged by {@link #tickGhastVolleys()} (PDC): cancel the
     *       vanilla explosion unconditionally — even after its Ghast died, the
     *       session() ended or cleanup is running — and while RUNNING apply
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
            if (host.session() != null && !host.cleaningUp() && host.session().getPhase() == GamePhase.RUNNING) {
                detonateGhastFireball(fireball);
            }
            return;
        }
        if (entity instanceof final Fireball fireball && isBlazeFireball(fireball)) {
            // Task-35 PENDING_AUTHORITY Blaze path (default OFF): only a
            // tagged Blaze fireball created by the enabled placeholder path
            // reaches here. Still cancel any such vanilla terrain explosion.
            event.setCancelled(true);
            if (host.session() != null && !host.cleaningUp() && host.session().getPhase() == GamePhase.RUNNING) {
                host.detonateBlazeFireball(fireball);
            }
            return;
        }
        if (host.session() == null || host.cleaningUp()) {
            return;
        }
        final TrackedZombie tracked = host.zombies().get(entity.getUniqueId());
        if (tracked == null || tracked.kind() != ZombieKind.CHARGED_CREEPER) {
            return;
        }
        event.setCancelled(true);
        if (host.session().getPhase() == GamePhase.RUNNING && entity instanceof final LivingEntity creeper) {
            detonateChargedCreeper(creeper);
        }
    }

    /** Legacy overload without an attributed killer: uses "Unknown". */
    public void downPlayer(final Player player) {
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
    public void downPlayer(final Player player, final String killerName) {
        if (host.session() == null || host.cleaningUp()) {
            return;
        }
        // Task-35: vanilla burning from a Blaze ground-fire patch has no
        // damaging entity, so its knock-down would otherwise read "Unknown".
        // While that fire tick is in effect (or the player is still at the
        // burning patch edge), attribute such an unattributed down to Blaze.
        String attributedKiller = killerName;
        if ((attributedKiller == null || "Unknown".equals(attributedKiller)) && player != null) {
            final Long burnUntil = host.blazeBurnAttributedUntil().get(player.getUniqueId());
            final boolean recentBlazeBurn = burnUntil != null
                    && System.currentTimeMillis() <= burnUntil;
            if (recentBlazeBurn || (player.getFireTicks() > 0
                    && host.blazeGroundFireKillerNear(player) != null)) {
                attributedKiller = ZombieKind.BLAZE.displayName();
            }
        }
        final GamePlayer gp = host.session().getPlayer(player.getUniqueId());
        if (gp == null || gp.isDowned()) {
            return;
        }
        final GameSession.DownResult result = host.session().markPlayerDowned(player.getUniqueId());
        if (!result.justDowned()) {
            return;
        }
        player.setHealth(1.0);
        player.setFireTicks(0);
        // 2026-12-19 feedback ("死了表现应该为横躺的尸体 还原它"): hide the real
        // player in spectator and let ReviveService spawn a lying Mannequin
        // corpse (player skin + armor) at the death spot instead.
        player.setGameMode(GameMode.SPECTATOR);
        host.m4Runtime().onDown(player, gp, attributedKiller);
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
            host.updateHud();
        }
    }

    /**
     * Belt-and-braces {@code EntityExplodeEvent} (HIGHEST): if an explosion
     * owned by the session() (tracked zombie, our tagged Ghast fireball or a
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
        for (final Player player : host.onlineParticipants()) {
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

    /**
     * Custom Ghast fireball blast (gap G-05): [remake] linear fall-off damage
     * to living participants only, explosion sound, no blocks, no fire and no
     * damage to other session() zombies(). The vanilla explosion is never created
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
                && host.zombies().containsKey(living.getUniqueId())) {
            shooter = living;
        }
        if (host.session().isAlienArcadium()) {
            // Generic damage from a missing owner would bypass difficulty and armor.
            if (shooter != null) {
                host.damagePlayersAround(center, AaDamageRules::ghast, shooter);
            }
        } else {
            host.damagePlayersAround(center, FireballRules::ghastFireballDamage, shooter);
        }
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.25f);
    }

    /**
     * Debug/acceptance helper: abandon the current round and start
     * {@code roundNumber} immediately through the normal
     * {@link #spawnRound(int)} path (which resets the remaining-zombie counter
     * and schedules every wave). Existing zombies() and pending wave tasks are
     * cleared; no gold or kill is credited.
     */
    public boolean jumpToRound(final int roundNumber) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING || host.activeMap() == null) {
            return false;
        }
        final RoundDefinition target = host.activeMap().round(roundNumber, host.session().getDifficulty(),
                host.session().isRipExtendedActive()).orElse(null);
        if (target == null) {
            return false;
        }
        // Task-52: the skipped round's power-up assignments are discarded; the
        // destination round's spawnRound(target) below prepares a fresh table.
        host.m4Runtime().onRoundSkippedPowerUps();
        host.cancelWaveTasks();
        host.cancelRoundTask();
        host.incrementWaveGeneration();
        host.setRoundTransitionPending(false);
        clearZombies();
        host.spawnRound(target.number());
        return host.session() != null && host.session().getPhase() == GamePhase.RUNNING
                && host.session().getRound() == target.number();
    }

    // -------------------------------------------------------------- game over

    /**
     * Red round-start banner in each player's client language plus the Wither
     * spawn roar (1.0 volume / 0.5 pitch) for the whole team. 2026-12-20
     * feedback ("跨回合字的时间提升至 4s"): the title now lives for 4.0 s
     * (500 ms fade-in / 3000 ms stay / 500 ms fade-out), matching the door
     * title timing.
     */
    public void showRoundBanner(final int roundNumber) {
        final Title.Times times = Title.Times.times(Duration.ofMillis(500),
                Duration.ofMillis(3000), Duration.ofMillis(500));
        for (final Player player : host.onlineParticipants()) {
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
     * Turns a tracked Ghast's body yaw toward the nearest living player
     * (2026-12-20 15:1x clarification "恶魂应当能够看向玩家"). Called every tick
     * from {@link #tickGhastVolleys()} for every living tracked Ghast, before
     * the volley cooldown check.
     *
     * <p>Target: {@link #nearestAlivePlayer(Location)} — the closest online,
     * non-spectator, non-downed session() participant in the Ghast's own world.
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
    public void lookGhastAtPlayer(final org.bukkit.entity.Ghast ghast) {
        final Location from = ghast.getLocation();
        final Player target = host.nearestAlivePlayer(from);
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

    /**
     * Custom Charged Creeper detonation (gap G-04 + task-21 authoritative
     * correction): fall-off player damage, explosion sound, then the creeper
     * removes itself. No blocks, no fire, no damage to other session() zombies()
     * and <b>no chain reaction</b> — user 2026-12-21 11:05: "爆炸时不会引发
     * 周围其他苦力怕的同步链式爆炸". Each creeper only detonates itself, whether
     * it was shot, attacked or simply walked close to a player. Paper 26.2's
     * vanilla creeper explosion ends with {@code discard(EXPLODE)} and never
     * fires EntityDeathEvent, so the accounting is settled here exactly like
     * the no-killer branch of {@link #handleEntityDeath}: remaining zombies() is
     * decremented once, no player gets a kill / gold, and no power-up drop roll
     * is made.
     */
    private void detonateChargedCreeper(final LivingEntity creeper) {
        if (creeper == null || host.session() == null || host.cleaningUp()
                || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        final UUID creeperId = creeper.getUniqueId();
        final TrackedZombie tracked = host.zombies().get(creeperId);
        if (tracked == null || tracked.kind() != ZombieKind.CHARGED_CREEPER
                || !creeper.isValid() || creeper.isDead()) {
            return;
        }
        final Location center = creeper.getLocation().clone();
        final World world = center.getWorld();
        if (world == null) {
            return;
        }
        final GameDifficulty difficulty = host.session().getDifficulty();
        final int round = host.session().getRound();
        final boolean aa = host.session().isAlienArcadium();
        final int hit = host.damagePlayersAround(center, distance -> aa
                ? AaDamageRules.creeper(round, difficulty, distance)
                : FireballRules.creeperExplosionDamage(distance, difficulty), creeper);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.9f);
        ZombieCollisionTeams.leave(creeper);
        creeper.remove();
        settleSelfDetonated(creeperId);
        host.plugin().getLogger().info("[creeper] Charged Creeper detonated at " + center.getBlockX() + ","
                + center.getBlockY() + "," + center.getBlockZ() + " (radius "
                + FireballRules.CREEPER_EXPLOSION_RADIUS + "): " + hit
                + " player(s) hit; no chain reaction, vanilla blocks/fire suppressed");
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
        if (round <= 0 || round % 10 != 0 || host.roundsClockStartedAtMillis() <= 0L) {
            return;
        }
        // Math.max guards a wall clock that jumped backwards (e.g. NTP): never
        // report a negative duration. The cumulative clock is started in
        // spawnRound and cleared by resetWaveState().
        final String time = formatRoundClearTime(
                Math.max(0L, System.currentTimeMillis() - host.roundsClockStartedAtMillis()));
        for (final Player player : host.onlineParticipants()) {
            final String language = GameIntroText.languageFor(player.locale());
            final String message = GameIntroText.isChinese(language)
                    ? "第" + round + "回合用时: " + time
                    : "Round " + round + " clear time: " + time;
            player.sendMessage(Component.text(message, NamedTextColor.GOLD));
        }
    }
}
