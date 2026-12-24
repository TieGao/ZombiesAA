package io.github.zombiesaa.runtime.combat;

import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.platform.PlayerSnapshot;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.zombie.DamageReductionRules;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.potion.PotionEffect;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static io.github.zombiesaa.hud.HudManager.lockHunger;

/**
 * P5 (R5-05): player combat, damage/death event rules and loadout preparation.
 *
 * <p>Extracted verbatim from the former {@code GameManager} combat/event
 * section. The service holds only the live facade reference; all state is
 * read through the existing public host accessors and written through the
 * existing host callbacks (single owner: {@code RuntimeSupport} / session).</p>
 */
public final class PlayerCombatService {

    private final GameManager host;

    public PlayerCombatService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }

    public void handleEntityDamageByEntity(final EntityDamageByEntityEvent event) {
        if (host.session() != null && !host.cleaningUp() && event.getDamager() instanceof final Fireball fireball
                && host.isGhastFireball(fireball) && host.isSessionMonster(event.getEntity())) {
            event.setCancelled(true);
            return;
        }
        host.handleBaseEntityDamageByEntity(event);
        // Task-36: direct Knife / Puncher primary melee never enters
        // damageZombieFromSession. After WeaponCombat has resolved its hit
        // rewards, a player-caused hit on a live tracked Charged Creeper
        // cancels the ordinary damage and self-detonates immediately (the
        // chain is settled inside detonateChargedCreeper).
        if (event != null && !event.isCancelled() && host.session() != null && !host.cleaningUp()
                && host.session().getPhase() == GamePhase.RUNNING
                && event.getEntity() instanceof LivingEntity living
                && isPlayerCausedDamage(event)
                && isTrackedChargedCreeper(living)) {
            event.setCancelled(true);
            if (event.getDamager() instanceof Player attacker) {
                host.detonateChargedCreeperOnPlayerHit(attacker, living);
            } else {
                host.detonateChargedCreeperOnPlayerHit(living);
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
    public void applyBurn(final LivingEntity target, final long now) {
        if (target == null) {
            return;
        }
        if (isFireImmuneTarget(target)) {
            if (target.getFireTicks() > 0) {
                target.setFireTicks(0);
            }
            host.burnUntil().remove(target.getUniqueId());
            return;
        }
        host.applyBaseBurn(target, now);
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
    /** Returns true when the event was cancelled because a session monster targeted another session monster. */
    public boolean cancelMonsterTarget(final EntityTargetEvent event) {
        if (event == null) {
            return false;
        }
        if (host.session() != null && !host.cleaningUp() && host.isSessionMonster(event.getEntity())) {
            final Entity target = event.getTarget();
            if (target != null && host.isSessionMonster(target)) {
                event.setCancelled(true);
                return true;
            }
        }
        return false;
    }

    /** Called at HIGHEST priority for all damage: intercept lethal damage before death. */
    public void handleEntityDamage(final EntityDamageEvent event) {
        if (event == null || event.isCancelled() || host.session() == null || host.cleaningUp()) {
            return;
        }
        // Task-36 fallback for any player-caused damage that does not settle
        // through damageZombieFromSession / the direct-melee hook above
        // (e.g. a player-owned arrow): immediate Charged Creeper detonation.
        if (host.session().getPhase() == GamePhase.RUNNING
                && event.getEntity() instanceof LivingEntity living
                && isPlayerCausedDamage(event)
                && isTrackedChargedCreeper(living)) {
            event.setCancelled(true);
            final Entity causing = event.getDamageSource().getCausingEntity();
            final Entity direct = event.getDamageSource().getDirectEntity();
            final Player sourcePlayer = causing instanceof Player p ? p
                    : (direct instanceof Player d ? d : null);
            if (sourcePlayer != null) {
                host.detonateChargedCreeperOnPlayerHit(sourcePlayer, living);
            } else {
                host.detonateChargedCreeperOnPlayerHit(living);
            }
            return;
        }
        if (handleSessionMonsterDamage(event)) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        final GamePlayer gp = host.session().getPlayer(player.getUniqueId());
        if (gp == null) {
            return;
        }
        if (host.session().getPhase() != GamePhase.RUNNING || gp.isDowned()) {
            event.setCancelled(true);
            return;
        }
        // Task-21: the Blaze ground fire is a real placed Fire block; its vanilla
        // fire tick is replaced by the authoritative 1.0 HP / 0.5 s pulse
        // (2.0 HP/s) applied by ZombieManager so no extra fire damage stacks.
        if ((event.getCause() == EntityDamageEvent.DamageCause.FIRE
                || event.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK)
                && host.isInBlazeGroundFire(player)) {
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
            host.downPlayer(player, host.killerDisplayName(causing != null ? causing : direct));
        } else if (event instanceof EntityDamageByEntityEvent byEntity) {
            // P7 R7-02: DE profile effects (Fire Zombie / Inferno melee burn,
            // Skelefish arrow Silverfish) only fire on uncancelled hits that
            // did NOT knock the player down. No-op for AA (no profile tags).
            host.handleDeadEndPlayerHit(byEntity, player);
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
        if (event == null || event.isCancelled() || host.session() == null || host.cleaningUp()) {
            return false;
        }
        final Entity victim = event.getEntity();
        if (!host.isSessionMonster(victim)) {
            return false;
        }
        if (host.sessionMonsterDamager(event) != null) {
            event.setCancelled(true);
            return true;
        }
        // Task-21: the Blaze ground fire places a real Fire block so players
        // burn at the authoritative 2.0 HP/s; session monsters standing in it
        // must not take that fire damage (only players are damaged).
        if ((event.getCause() == EntityDamageEvent.DamageCause.FIRE
                || event.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK)
                && host.isInsideBlazeGroundFire(victim)) {
            if (victim instanceof LivingEntity livingInFire && livingInFire.getFireTicks() > 0) {
                livingInFire.setFireTicks(0);
            }
            host.burnUntil().remove(victim.getUniqueId());
            event.setCancelled(true);
            return true;
        }
        // Task-36 permanent fire immunity: Pig Zombie and ordinary Magma Blob
        // (incl. fixed Magma Cubes / chain children of kind MAGMA_BLOB) take
        // no fire-type damage even if a stale burnUntil window exists; clear
        // any ignited state immediately instead of letting it tick.
        if (victim instanceof LivingEntity livingVictim) {
            final TrackedZombie trackedVictim = host.zombies().get(livingVictim.getUniqueId());
            if (trackedVictim != null && ZombieRoundStats.isFireImmune(trackedVictim.kind())
                    && isFireDamageCause(event.getCause())) {
                if (livingVictim.getFireTicks() > 0) {
                    livingVictim.setFireTicks(0);
                }
                host.burnUntil().remove(livingVictim.getUniqueId());
                event.setCancelled(true);
                return true;
            }
        }
        if ((event.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK
                || event.getCause() == EntityDamageEvent.DamageCause.FIRE)
                && !host.burnUntil().containsKey(victim.getUniqueId())) {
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
        final TrackedZombie tracked = host.zombies().get(entity.getUniqueId());
        return tracked != null && tracked.kind() == ZombieKind.CHARGED_CREEPER;
    }

    /** True when {@code entity} is a tracked zombie kind with task-36 fire immunity. */
    private boolean isFireImmuneTarget(final Entity entity) {
        if (entity == null) {
            return false;
        }
        final TrackedZombie tracked = host.zombies().get(entity.getUniqueId());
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
     * share recorded by {@code RuntimeSupport.damageZombieFromSession}; here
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
        if (event == null || event.isCancelled() || host.session() == null || host.cleaningUp()) {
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
            if (host.session().getPlayer(player.getUniqueId()) == null) {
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
                    host.session().getGameplayOptions().enhancedSwordBlock());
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
        final TrackedZombie tracked = host.zombies().get(victimId);
        if (tracked == null) {
            return;
        }
        // Critical share of this hit (the ×1.5 crit damage), never more than the
        // base damage the event is about to apply.
        final double bypass = Math.min(base, Math.max(0.0, host.pendingArmorBypass().getOrDefault(victimId, 0.0)));
        final ZombieKind kind = tracked.kind();
        final boolean magmaChain = kind == ZombieKind.MEGA_MAGMA
                || (kind == ZombieKind.MAGMA_BLOB && host.megaChainCubes().contains(victimId));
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
        if (host.session() == null || host.cleaningUp() || host.session().getPlayer(player.getUniqueId()) == null) {
            return;
        }
        event.setCancelled(true);
        event.setKeepInventory(true);
        event.setKeepLevel(true);
        event.setDroppedExp(0);
        event.getDrops().clear();
        if (host.session().getPhase() == GamePhase.RUNNING && !host.session().getPlayer(player.getUniqueId()).isDowned()) {
            player.setHealth(1.0);
            host.downPlayer(player, deathKillerName(player));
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
            return host.killerDisplayName(killer);
        }
        final EntityDamageEvent last = player.getLastDamageCause();
        if (last != null) {
            final Entity causing = last.getDamageSource().getCausingEntity();
            if (causing != null) {
                return host.killerDisplayName(causing);
            }
            final Entity direct = last.getDamageSource().getDirectEntity();
            if (direct != null) {
                return host.killerDisplayName(direct);
            }
        }
        return "Unknown";
    }

    public void handlePlayerRespawn(final PlayerRespawnEvent event) {
        if (host.session() == null || host.activeSpawn() == null || host.session().getPlayer(event.getPlayer().getUniqueId()) == null) {
            return;
        }
        event.setRespawnLocation(host.activeSpawn().clone());
        final UUID id = event.getPlayer().getUniqueId();
        Bukkit.getScheduler().runTask(host.plugin(), () -> {
            if (host.session() == null || !host.snapshots().containsKey(id)) {
                return;
            }
            final Player online = Bukkit.getPlayer(id);
            final GamePlayer gp = host.session().getPlayer(id);
            if (online == null || gp == null) {
                return;
            }
            if (host.session().getPhase() == GamePhase.RUNNING) {
                if (!gp.isDowned()) {
                    online.setHealth(1.0);
                    host.downPlayer(online);
                } else {
                    online.setGameMode(GameMode.SPECTATOR);
                }
            }
        });
    }

    // ------------------------------------------------------------------ quit

    public void handlePlayerQuit(final Player player) {
        if (host.session() == null || host.cleaningUp()) {
            return;
        }
        final UUID id = player.getUniqueId();
        host.cancelLobbyReturnTask(id);
        final GamePlayer gp = host.session().getPlayer(id);
        if (gp == null) {
            return;
        }
        // RUNNING quitters keep their in-game loadout + perks so /rejoin (or
        // /forcejoin) can restore them. Must happen before the lobby snapshot
        // overwrites the inventory.
        if (host.session().getPhase() == GamePhase.RUNNING) {
            host.saveRejoinState(player, gp);
        }
        host.m4Runtime().onPlayerQuit(id);
        final PlayerSnapshot snapshot = host.snapshots().remove(id);
        if (snapshot != null) {
            try {
                snapshot.restore(player, null);
            } catch (final RuntimeException ex) {
                host.plugin().getLogger().warning("Could not restore quitting player " + player.getName() + ": " + ex);
            }
        }
        host.huds().remove(id);
        host.clearPowerUpBars(id);
        if (host.session().getPhase() == GamePhase.COUNTDOWN) {
            host.broadcast(lang -> Component.text(TextLang.fmt(lang,
                    "{0} disconnected during countdown; session cancelled.",
                    "{0} 在倒计时期间断开连接，对局已取消。", gp.getName()),
                    NamedTextColor.YELLOW));
            host.cleanupSession("player quit during countdown");
            return;
        }
        if (host.session().getPhase() == GamePhase.RUNNING) {
            if (!gp.isDowned()) {
                final GameSession.DownResult result = host.session().markPlayerDowned(id);
                if (result.justDowned()) {
                    host.broadcast(lang -> Component.text(TextLang.fmt(lang,
                            "{0} disconnected and is out of the game.",
                            "{0} 已断开连接并退出游戏。", gp.getName()),
                            NamedTextColor.YELLOW));
                }
                if (result.allDown()) {
                    host.handleGameOverAfterState(false);
                }
            }
            // 2026-12-22 user rule: quitting is its own sidebar state ("已退出")
            // and the next-round auto-revive must skip this participant even if
            // the session continues.
            gp.markQuit();
            return;
        }
        if (host.session().getPhase() == GamePhase.GAME_OVER && host.snapshots().isEmpty()) {
            host.cleanupSession("last player quit");
        }
    }

    public void preparePlayer(final Player player, final Location spawn) {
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
        this.applyInGameLoadout(player);
    }

    /**
     * In-game AA hotbar: Knife in slot 1, Pistol in slot 2, two gun-slot
     * placeholders, the skill placeholder in the centre slot and three perk
     * display placeholders. The HUD later replaces placeholders/icons as items
     * are bought.
     */
    public void applyInGameLoadout(final Player player) {
        final String language = LocalizedText.lang(player);
        // R2-04: the active map's HotbarPolicy owns the gun-slot count. AA = 3
        // (unchanged); Standard30 = 2 until the Extra Weapon perk exists, then
        // 3 (P7 R7-02). Slot index 3 stays empty without the perk and the
        // skill stays fixed at index 4.
        final MapRules rules = host.currentMapRules();
        final GamePlayer loadoutPlayer = host.session() == null ? null
                : host.session().getPlayer(player.getUniqueId());
        final boolean hasExtraWeapon = loadoutPlayer != null
                && loadoutPlayer.hasPerk(io.github.zombiesaa.core.content.PerkType.EXTRA_WEAPON);
        final int gunSlotCount = HotbarLayout.gunSlotCount(rules, hasExtraWeapon);
        player.getInventory().clear();
        player.getInventory().setItem(HotbarLayout.MELEE_SLOT,
                host.weaponItems().create(WeaponType.KNIFE, language));
        player.getInventory().setItem(HotbarLayout.FIRST_GUN_SLOT,
                host.weaponItems().create(WeaponType.PISTOL, language));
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
    public void applyPreGameLoadout(final Player player, final GamePlayer gp) {
        if (player == null || gp == null) {
            return;
        }
        final String language = LocalizedText.lang(player);
        player.getInventory().clear();
        gp.prepareForCountdown();
        if (!host.isGuideHidden(player.getUniqueId())) {
            player.getInventory().setItem(HotbarLayout.MELEE_SLOT, HotbarPlaceholders.guide(language));
        }
        player.getInventory().setItem(HotbarLayout.FIRST_GUN_SLOT,
                host.weaponItems().create(WeaponType.PISTOL, language));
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
        for (final TrackedZombie tracked : host.zombies().values()) {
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
        for (final TrackedZombie tracked : host.zombies().values()) {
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
                host.damageZombieFromSession(target, killer,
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
        if (host.activeWorld() == null) {
            return;
        }
        for (final WindowRuntime runtime : host.liveWindowRuntimes().values()) {
            for (int i = 0; i < runtime.positions.size(); i++) {
                if (!runtime.broken[i]) {
                    continue;
                }
                runtime.broken[i] = false;
                final BlockPos pos = runtime.positions.get(i);
                final Block block = host.activeWorld().getBlockAt(pos.x(), pos.y(), pos.z());
                host.setSessionBlock(block, runtime.originalData.get(i).clone());
            }
        }
    }
}
