package io.github.zombiesaa.runtime.weapon;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.runtime.map.MapHost;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.List;

/**
 * Narrow operations host for the three weapon services (R4-04):
 * {@link WeaponFxService}, {@link WeaponSkillService} and
 * {@link WeaponCombatService}.
 *
 * <p>Everything plain-state comes from the existing P3 {@code GameContext} /
 * {@link io.github.zombiesaa.runtime.hud.HudHost} / {@link MapHost} chain
 * (session, active map/world, weapon/skill items, zombies, M4Runtime, plugin,
 * cleaningUp, HUD refresh/feedback...). The methods below are the extra runtime
 * fields/helpers the former WeaponEffects/WeaponSkills/WeaponCombat inherited
 * from {@code RuntimeSupport}/{@code ZombieManager}. The single implementation
 * is {@code GameManager}; each method is a one-line read of the existing live
 * field / collection or a {@code super} delegate. No state is copied.</p>
 *
 * <p>The collection accessors expose the <b>live</b> backing collections
 * because the combat service mutates them (active bursts, burst tasks, burn
 * deadlines, internal damage victims) exactly as the old inherited fields did.</p>
 */
public interface WeaponHost extends MapHost {

    /** Re-renders the XP-bar ammo/cooldown display (existing protected forwarder on the runtime). */
    void updateXpBar(Player player, GamePlayer gp, long now);

    /** Routes a confirmed door click to the existing door path (MapService handleDoorClick). */
    void handleDoorClick(Player player, GamePlayer gp, DoorDefinition door);

    /** Exact door lookup for the clicked block position (MapService doorForInteraction). */
    Optional<DoorDefinition> doorForInteraction(BlockPos pos);

    /** Floating-shop look-ray targeting (MapInteractionService floatingShopLookingAt). */
    ComponentDefinition floatingShopLookingAt(Player player, double reach);

    /** Existing melee knockback helper. */
    void applyKnockback(Player attacker, LivingEntity target, double strength);

    /** True for a session zombie or a zombie-owned projectile. */
    boolean isZombieOrOwnedProjectile(Entity damager);

    /** Session-credited damage delivery (3-arg public overload). */
    void damageZombieFromSession(LivingEntity target, Player attacker, double amount);

    /** Session-credited damage delivery with armor-bypass share (4-arg public overload). */
    void damageZombieFromSession(LivingEntity target, Player attacker, double amount, double armorBypassAmount);

    /** Existing Insta Kill eligibility helper. */
    boolean isInstaKillActiveFor(LivingEntity target, long now);

    /** Existing Insta Kill damage boost helper. */
    double withInstaKill(LivingEntity target, double baseDamage, long now);

    /** Existing target-aware weapon hit-gold award. */
    long awardWeaponHitGoldFor(Player player, LivingEntity target, long baseGold, long now);

    /** Source-tagged gold chat line ({@code +<gold> Gold[ (Critical Hit)][ (<source>)]}). */
    void sendGoldChat(Player player, long gold, boolean critical, String sourceTag);

    /** Transient action-bar feedback (String overload; the LocalizedLine overload is on MapHost). */
    void feedback(Player player, String message, NamedTextColor color);

    /** Existing rainbow-armour palette tick (ZombieManager). */
    void tickRainbowArmor();

    /** True for a non-tracked extra weapon target (the COUNTDOWN Practice Dummies). */
    boolean isExtraWeaponTarget(Entity entity);

    /** Live non-tracked extra weapon targets (the COUNTDOWN Practice Dummies). */
    List<LivingEntity> extraWeaponTargets();

    /** Live fire-burn deadline map ({@code RuntimeSupport.burnUntil}). */
    Map<UUID, Long> burnUntil();

    /** Live internal-damage victim set ({@code RuntimeSupport.internalDamageVictims}). */
    Set<UUID> internalDamageVictims();

    /** Live active multi-round burst set ({@code RuntimeSupport.activeBursts}). */
    Set<UUID> activeBursts();

    /** Live scheduled burst task set ({@code RuntimeSupport.burstTasks}). */
    Set<BukkitTask> burstTasks();
}
