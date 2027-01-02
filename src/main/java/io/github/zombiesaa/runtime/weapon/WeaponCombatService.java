package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.runtime.RuntimeSupport.HitAccumulator;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import io.github.zombiesaa.runtime.RuntimeSupport.ShotgunTarget;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.PreGameRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.core.content.BlowDartRules;
import io.github.zombiesaa.core.content.BowlerRules;
import io.github.zombiesaa.core.content.ElderGunRules;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.FloatingShopInteractionRules;
import io.github.zombiesaa.map.VendingInteractionRules;
import io.github.zombiesaa.runtime.weapon.ChainLightningBehavior;
import io.github.zombiesaa.runtime.weapon.FlameStreamBehavior;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.runtime.weapon.HitscanBehavior;
import io.github.zombiesaa.runtime.weapon.MultiHitscanBehavior;
import io.github.zombiesaa.weapon.ReloadFeedbackRules;
import io.github.zombiesaa.runtime.weapon.ShotgunBehavior;
import io.github.zombiesaa.runtime.weapon.WeaponBehavior;
import io.github.zombiesaa.runtime.weapon.WeaponContext;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.ShotBehavior;
import io.github.zombiesaa.zombie.ZombieTags;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.map.MapRuntime;
import static io.github.zombiesaa.runtime.RuntimeSupport.MULTI_SHOT_BURST_TICKS;
import static io.github.zombiesaa.runtime.RuntimeSupport.PUNCHER_SPLASH_RADIUS;
import static io.github.zombiesaa.weapon.WeaponCombat.currentItemDamage;
import static io.github.zombiesaa.weapon.WeaponCombat.weaponBarDamage;
import static io.github.zombiesaa.weapon.WeaponCombat.outOfAmmoMessage;
import static io.github.zombiesaa.weapon.WeaponEffects.jitterLocation;
import static io.github.zombiesaa.weapon.WeaponEffects.randomConeDirection;

/**
 * Weapon combat service (R4-04): the former {@code WeaponCombat} instance
 * layer -- firing, hold-to-fire cadence, reload, item/durability sync, burst
 * and melee behaviour dispatch, hit gold and event entry points. Implements
 * {@link WeaponContext} (the behaviour-facing port) and holds the 5 former
 * WeaponCombat instance fields ({@code behaviors}, the three throttle maps and
 * the rainbow-armour tick counter) exclusively.
 */
public final class WeaponCombatService implements WeaponContext {

    /** Port to the one live runtime (GameManager); never a state copy. */
    private final WeaponHost host;
    /** Explicit FX collaborator (sounds/particles/ray traces). */
    private final WeaponFxService fx;
    /** Explicit skill collaborator (slot-5 skill use stays in WeaponSkillService). */
    private final WeaponSkillService skillService;

    public WeaponCombatService(final WeaponHost host, final WeaponFxService fx,
                               final WeaponSkillService skillService) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        if (fx == null) {
            throw new NullPointerException("fx");
        }
        if (skillService == null) {
            throw new NullPointerException("skillService");
        }
        this.host = host;
        this.fx = fx;
        this.skillService = skillService;
        behaviors.put(ShotBehavior.HITSCAN, new HitscanBehavior());
        behaviors.put(ShotBehavior.SHOTGUN_PELLETS, new ShotgunBehavior());
        behaviors.put(ShotBehavior.MULTI_HITSCAN, new MultiHitscanBehavior());
        behaviors.put(ShotBehavior.CHAIN_LIGHTNING, new ChainLightningBehavior());
        behaviors.put(ShotBehavior.FLAME_STREAM, new FlameStreamBehavior());
        behaviors.put(ShotBehavior.EXPLOSIVE, new ExplosiveBehavior());
        behaviors.put(ShotBehavior.BLACK_HOLE, new BlackHoleBehavior());
    }

    private final Map<ShotBehavior, WeaponBehavior> behaviors = new EnumMap<>(ShotBehavior.class);

    /**
     * Door-refusal feedback throttle (2026-12-19 "门的交互范围太大了 特别容易误触"):
     * player UUID -> door id -> wall-clock ms of the last refused click. A
     * repeated "not enough gold" click on the same door inside
     * {@link #DOOR_REFUSAL_THROTTLE_MILLIS} is swallowed entirely, which
     * collapses both the "Need N G to open ..." feedback and the
     * {@code [door] ... lacked gold} FINE log emitted by
     * {@code MapRuntime.handleDoorClick} into one per second. Successful
     * opens, "already open" messages and every other outcome are never
     * throttled.
     */
    private static final long DOOR_REFUSAL_THROTTLE_MILLIS = 1_000L;
    private final Map<UUID, Map<String, Long>> doorRefusalAt = new HashMap<>();

    /**
     * Empty-ammo chat hint throttle (2026-12-20 screenshot ③): at most one
     * "This weapon is out of ammo! ..." line per player per second, so
     * repeatedly right-clicking a dry gun cannot flood chat. Auto-reload and
     * the reload feedback are untouched (the reload-start gallop sound stays;
     * since task-50 the actionbar while reloading is the persistent red bold
     * RELOADING driven by {@code HudManager}, not a transient message).
     */
    private static final long OUT_OF_AMMO_FEEDBACK_THROTTLE_MILLIS = 1_000L;
    private final Map<UUID, Long> outOfAmmoMessageAt = new HashMap<>();

    /**
     * "Click the armor stand" hint throttle (2026-12-20): the old hidden
     * armor-shop trigger block/area no longer sells, so clicking it now just
     * prints one yellow line per player per second instead of buying.
     */
    private static final long ARMOR_SHOP_HINT_THROTTLE_MILLIS = 1_000L;
    private final Map<UUID, Long> armorShopHintAt = new HashMap<>();

    /**
     * 1-tick task: writes the current magazine ammo into each weapon item's
     * stack count (the number rendered on the hotbar slot, matching Hypixel's
     * "ammo from weapon quantity" display) and drives the held weapon's
     * vanilla durability bar: the reload completion fill while reloading and
     * the empty/red max-1 "out of ammo" bar when a firearm's magazine is empty
     * (see {@link #weaponBarDamage}).
     */
    /** Counts 1-tick task runs; the rainbow armour palette advances every 2 ticks (100 ms). */
    private int rainbowArmorTickCounter;

    /**
     * Active Blow Dart poison DoTs (UUID -> deadline + next 0.5 s pulse).
     * Cleared when the tick loop sees no active session; targets that die or
     * leave {@code host.zombies()} are dropped on the next pulse.
     */
    private final Map<UUID, PoisonState> poisonDots = new HashMap<>();

    // ---------------------------------------------------------------- bridges
    // Explicit delegations to the FX / skill services and the one live host.
    // These keep the moved combat bodies byte-for-byte unchanged.

    private void handleSkillUse(final Player player, final GamePlayer gp, final SkillType skill) {
        skillService.handleSkillUse(player, gp, skill);
    }

    private float reloadPitch(final WeaponType type) {
        return fx.reloadPitch(type);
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

    @Override
    public void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount) {
        host.damageZombieFromSession(target, attacker, amount);
    }

    @Override
    public void damageZombieFromSession(final LivingEntity target, final Player attacker,
                                        final double amount, final double armorBypassAmount) {
        host.damageZombieFromSession(target, attacker, amount, armorBypassAmount);
    }

    @Override
    public void playGunSound(final Player player, final Location eye, final WeaponType type,
                             final float volumeScale) {
        fx.playGunSound(player, eye, type, volumeScale);
    }

    @Override
    public void playGunSound(final Player player, final Location eye, final WeaponType type,
                             final float volumeScale, final float pitchScale) {
        fx.playGunSound(player, eye, type, volumeScale, pitchScale);
    }

    public void playGunSound(final Player player, final Location eye, final WeaponType type) {
        fx.playGunSound(player, eye, type);
    }

    @Override
    public void playHitSound(final Player player, final WeaponType type, final boolean critical) {
        fx.playHitSound(player, type, critical);
    }

    @Override
    public void spawnMuzzleEffect(final Location muzzle, final Vector direction, final WeaponType type) {
        fx.spawnMuzzleEffect(muzzle, direction, type);
    }

    @Override
    public void spawnImpactParticles(final WeaponType type, final Location hit, final boolean entity) {
        fx.spawnImpactParticles(type, hit, entity);
    }

    @Override
    public void spawnExplosionEffect(final WeaponType type, final Location center) {
        fx.spawnExplosionEffect(center, type);
    }

    @Override
    public void spawnProjectileEffect(final WeaponType type, final Location at) {
        fx.spawnProjectileEffect(at, type);
    }

    @Override
    public void spawnGravityFieldEffect(final WeaponType type, final Location center) {
        fx.spawnGravityFieldEffect(center, type);
    }

    @Override
    public void drawWeaponTracer(final WeaponType type, final Location from, final Location to,
                                  final double spacing) {
        fx.drawWeaponTracer(type, from, to, spacing);
    }

    @Override
    public void drawParticleLine(final Location from, final Location to, final double spacing,
                                  final Particle particle) {
        fx.drawParticleLine(from, to, spacing, particle);
    }

    @Override
    public PelletTrace tracePellet(final Location eye, final Vector direction) {
        return fx.tracePellet(eye, direction);
    }

    @Override
    public PelletTrace tracePellet(final Location eye, final Vector direction, final double maxRange) {
        return fx.tracePellet(eye, direction, maxRange);
    }

    @Override
    public PelletTrace tracePellet(final Location eye, final Vector direction, final double maxRange,
                                   final double hitbox) {
        return fx.tracePellet(eye, direction, maxRange, hitbox);
    }

    /** P7 R7-02 Sniper: up to {@code SNIPER_PIERCE_TARGETS} targets along one ray, nearest first. */
    @Override
    public List<PelletTrace> tracePelletPiercing(final Location eye, final Vector direction) {
        return tracePelletPiercing(eye, direction,
                io.github.zombiesaa.runtime.RuntimeSupport.SNIPER_PIERCE_TARGETS);
    }

    /** Elder Gun uses the same ray walk with an effectively unlimited target limit. */
    @Override
    public List<PelletTrace> tracePelletPiercing(final Location eye, final Vector direction,
                                                 final int maxTargets) {
        return fx.tracePelletPiercing(eye, direction,
                io.github.zombiesaa.runtime.RuntimeSupport.WEAPON_RANGE,
                io.github.zombiesaa.runtime.RuntimeSupport.WEAPON_HITBOX,
                maxTargets);
    }

    @Override
    public List<ShotgunTarget> findConeTargets(final Location eye, final Vector aim,
                                                final double halfAngleDegrees, final double range,
                                                final boolean pointBlankRelaxed) {
        return fx.findConeTargets(eye, aim, halfAngleDegrees, range, pointBlankRelaxed);
    }

    /** Spherical blast query (Black Hole Gun): live zombies with line of sight to the blast point. */
    @Override
    public List<LivingEntity> findBlastTargets(final Location center, final double radius) {
        return fx.findBlastTargets(center, radius);
    }

    /** Rocket Launcher circular blast query: horizontal radius + vertical band, with line of sight. */
    @Override
    public List<LivingEntity> findCircularBlastTargets(final Location center, final double radius,
                                                       final double verticalTolerance) {
        return fx.findCircularBlastTargets(center, radius, verticalTolerance);
    }

public void tickWeaponItems() {
        if (host.session() == null || host.cleaningUp()) {
            poisonDots.clear();
            return;
        }
        // 彩虹皮革盔甲 (DYE_AURORA): one palette frame every 2 ticks (100 ms).
        if ((rainbowArmorTickCounter++ & 1) == 0) {
            host.tickRainbowArmor();
        }
        final long now = System.currentTimeMillis();
        tickPoisonDots(now);
        skillService.tickFrozenBulletAuras(now);
        for (final GamePlayer gp : host.session().getPlayers()) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline()) {
                continue;
            }
            syncWeaponItems(player, gp, now);
            tickHeldFire(player, gp, now);
            host.updateXpBar(player, gp, now);
        }
    }

    /**
     * Held-right-click automatic fire. Weapons carry a silent consumable
     * component so the vanilla client stays in the "using item" state while
     * the right button is held; that gives us both a trustworthy hold flag
     * ({@link Player#isHandRaised()}) and an exact release signal. The normal
     * click handler fires immediately; this tick loop simply keeps firing at
     * the weapon's own interval while the trigger remains held, so holding
     * matches high-CPS clicking instead of being limited by the slower repeat
     * rate of interaction packets.
     *
     * <p>It never bypasses reload, ammo, cooldown or burst state: it only
     * calls the same {@link #handleFire} path and relies on
     * {@link HeldFireCadence} to keep tick-quantised logical timestamps from
     * slowing the cadence. A pending multi-round burst blocks a new trigger
     * so no ammo can be charged without its projectiles being delivered.</p>
     */
    public void tickHeldFire(final Player player, final GamePlayer gp, final long now) {
        if (!player.isHandRaised() || player.getActiveItemHand() != EquipmentSlot.HAND) {
            return;
        }
        final WeaponType type = host.weaponItems().weaponOf(player.getActiveItem());
        if (type == null || !type.isFirearm()) {
            return;
        }
        // The active item must still be the firearm in the main hand.
        if (host.weaponItems().weaponOf(player.getInventory().getItemInMainHand()) != type) {
            return;
        }
        final int heldSlot = player.getInventory().getHeldItemSlot();
        final WeaponState state = gp.getWeaponForSlot(heldSlot, type);
        if (state == null || type.isInfiniteAmmo()) {
            return;
        }
        final int heldOc = host.weaponItems().overclockOf(player.getInventory().getItemInMainHand());
        if (heldOc != state.getOverclockLevel()) {
            state.syncOverclockLevelWithoutRefill(heldOc);
        }
        if (state.isReloading(now) || host.activeBursts().contains(player.getUniqueId())) {
            return;
        }
        // Holding the trigger after the last round with no reserve must not
        // spam the out-of-ammo message every tick; a reload in progress or a
        // reload that is due is handled by handleFire / the state machine.
        if (state.getAmmoInMagazine() <= 0 && state.getReserveAmmo() <= 0) {
            return;
        }
        final long due = state.getNextFireAtMillis();
        if (due > now) {
            return;
        }
        final long interval = gp.getFireIntervalMillis(type, state);
        final long fireAt = HeldFireCadence.logicalFireTime(now, due, interval);
        handleFire(player, gp, type, fireAt);
    }

    /**
     * Syncs the nine hotbar slots for one player. Only tagged weapon items are
     * touched. The item count is the current magazine (infinite/melee weapons
     * stay at 1; a 0-round magazine is clamped to 1 because Minecraft cannot
     * render a zero-count stack -- HUD text still shows the exact 0/reserve).
     * Damage follows {@link #weaponBarDamage}: during a reload it runs from
     * max-1 down to 1, making the durability bar fill from empty to full as
     * the reload progresses; a firearm with rounds and an active shot cooldown
     * gets the same kind of fill bar driven by
     * {@link WeaponCooldownRules#progress(long, long, long)}; once either
     * timer completes (and the reload is settled) it returns to 0; and a
     * firearm whose magazine is empty while it is NOT reloading shows the
     * out-of-ammo bar at max-1 (empty/red), including when the reserve is also
     * 0. The bar is updated for EVERY hotbar weapon -- including weapons
     * temporarily switched away from -- so the reload/cooldown/out-of-ammo bar
     * stays visible in its own slot. Buying/refilling/upgrading a weapon gives
     * a fresh item with a full magazine (damage 0), and the lobby snapshot
     * restore puts the pre-session() items back, so the out-of-ammo bar never
     * survives a refill, upgrade or session() cleanup.
     */
    public void syncWeaponItems(final Player player, final GamePlayer gp, final long now) {
        for (int slot = 0; slot < 9; slot++) {
            final ItemStack item = player.getInventory().getItem(slot);
            if (item == null || item.getType().isAir()) {
                continue;
            }
            final WeaponType type = host.weaponItems().weaponOf(item);
            if (type == null) {
                continue;
            }
            final WeaponState state = gp.getWeaponForSlot(slot, type);
            if (state == null) {
                continue;
            }
            final int itemOc = host.weaponItems().overclockOf(item);
            if (itemOc != state.getOverclockLevel()) {
                state.syncOverclockLevelWithoutRefill(itemOc);
            }
            // Defensive migration: items created by the 2026-12-22 morning
            // build still carry the removed minecraft:use_cooldown component
            // (e.g. a hotbar restored from a pre-update snapshot). Strip it
            // on the first sync tick instead of letting it block right-click
            // use again.
            final boolean legacyUseCooldown = item.hasData(DataComponentTypes.USE_COOLDOWN);
            final int desiredAmount = type.isInfiniteAmmo()
                    ? 1 : Math.max(1, Math.min(99, state.getAmmoInMagazine()));
            final int desiredDamage = weaponBarDamage(type, state, now, item,
                    gp.getFireIntervalMillis(type, state));
            if (item.getAmount() == desiredAmount && currentItemDamage(item) == desiredDamage
                    && !legacyUseCooldown) {
                continue;
            }
            final ItemStack copy = item.clone();
            copy.setAmount(desiredAmount);
            if (copy.hasData(DataComponentTypes.USE_COOLDOWN)) {
                copy.unsetData(DataComponentTypes.USE_COOLDOWN);
            }
            if (copy.getItemMeta() instanceof Damageable damageable) {
                if (desiredDamage <= 0) {
                    damageable.resetDamage();
                } else {
                    damageable.setDamage(desiredDamage);
                }
                copy.setItemMeta(damageable);
            }
            player.getInventory().setItem(slot, copy);
        }
    }

    // ------------------------------------------------------------- interaction

    /** Called at HIGHEST priority for every PlayerInteractEvent. */
    /**
     * Refreshes the HUD on the next tick after a hotbar change so switching
     * between the three guns shows the newly held gun's own ammo immediately
     * instead of waiting for the 0.5 s periodic update. Per-gun state (ammo,
     * cooldown, reload) is untouched by switching.
     */
    public void handleItemHeld(final PlayerItemHeldEvent event) {
        if (host.session() == null || host.cleaningUp() || host.session().getPlayer(event.getPlayer().getUniqueId()) == null) {
            return;
        }
        // A slot change always ends a held trigger. The client sends a release
        // too, but clearing server-side makes sure a stale active item can
        // never keep the automatic-fire loop firing the old weapon.
        final Player player = event.getPlayer();
        final WeaponType activeType = host.weaponItems().weaponOf(player.getActiveItem());
        if (activeType != null && activeType.isFirearm()) {
            player.clearActiveItem();
        }
        Bukkit.getScheduler().runTask(host.plugin(), host::refreshHud);
    }

    /**
     * Tells the player to buy from the visible armor-stand preview. Throttled
     * to one message per player per second so repeatedly clicking the retired
     * hidden trigger cannot flood chat (2026-12-20).
     */
    private void hintArmorStandPurchase(final Player player) {
        if (player == null) {
            return;
        }
        final long now = System.currentTimeMillis();
        final Long last = armorShopHintAt.get(player.getUniqueId());
        if (last != null && now - last < ARMOR_SHOP_HINT_THROTTLE_MILLIS) {
            return;
        }
        armorShopHintAt.put(player.getUniqueId(), now);
        player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                "Right-click the armor stand to buy armor.",
                "右键点击盔甲架购买护甲。"), NamedTextColor.YELLOW));
    }

    /**
     * Perk Vending Machine click gate. 2026-12-21 22:24 user: “售货机打不开” and
     * “售货机的完整方块我都标记了 让这些方块都可以被右键交互并打开贩卖机窗口”.
     * Every right-click on one of the 29 marked exact-trigger blocks opens the
     * menu regardless of the held item and of the player's standing position;
     * the old front-box ∪ touch position gate was the reason clicks were
     * rejected near the upper part of the machine / mid-jump. Unmarked
     * adjacent blocks still resolve to nothing (radius 0).
     */
    private boolean canUseVendingMachine(final Player player, final ComponentDefinition component) {
        // 2026-12-21 22:24 user: “售货机打不开” / “售货机的完整方块我都标记了 让这些
        // 方块都可以被右键交互并打开贩卖机窗口”. The standing-position gate
        // (front box ∪ touch tolerance) is gone: any right-click on one of the
        // 29 marked machine blocks opens the 5-perk menu, wherever the player
        // stands or jumps (the client's own 4.5-block reach applies).
        // 2026-12-21 23:3x regression fix: this shared gate runs for EVERY
        // component type (weapon shops / rifle+shotgun / Ultimate / Lucky /
        // ammo refill ...). It must only special-case PERK_VENDING and let all
        // other non-null components through — returning isClickable(component)
        // directly rejected every non-vending click and broke all weapon shops.
        return VendingInteractionRules.allowsComponentClick(component);
    }

    public void handleInteract(final PlayerInteractEvent event) {
        if (host.session() == null || host.cleaningUp()) {
            return;
        }
        final Player player = event.getPlayer();
        final GamePlayer gp = host.session().getPlayer(player.getUniqueId());
        if (gp == null || event.getHand() == EquipmentSlot.OFF_HAND) {
            return;
        }
        final Action action = event.getAction();
        final boolean rightClick = action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK;
        final boolean leftClick = action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK;
        if (!rightClick && !leftClick) {
            return;
        }
        host.plugin().getLogger().fine("[gun] interact " + player.getName() + " action=" + action
                + " hand=" + event.getHand() + " held=" + host.weaponItems().weaponOf(event.getItem()));
        if (host.session().getPhase() == GamePhase.COUNTDOWN) {
            handleCountdownInteract(event, player, gp, action);
            return;
        }
        if (host.session().getPhase() != GamePhase.RUNNING) {
            if (rightClick) {
                event.setCancelled(true);
            }
            return;
        }
        if (gp.isDowned()) {
            event.setCancelled(true);
            return;
        }
        final Block clicked = event.getClickedBlock();
        if (rightClick) {
            // Floating-item shops (Armor Shop, Ammo Refill, Rifle/Shotgun
            // shops): the only purchasable space is the two vertically stacked
            // air cells above their quartz stair. Intersect the look ray with
            // those cells before any block/radius lookup — they are air, so
            // the vanilla clicked-block field can never identify them. Other
            // blocks on the platform no longer match via componentNear because
            // those shops now have radius 0 and interaction cells.
            final ComponentDefinition aimedShop = host.floatingShopLookingAt(
                    player, FloatingShopInteractionRules.MAX_INTERACTION_REACH);
            if (aimedShop != null) {
                event.setCancelled(true);
                host.m4Runtime().useFloatingShop(player, aimedShop);
                return;
            }
            if (clicked != null) {
                final BlockPos pos = new BlockPos(clicked.getX(), clicked.getY(), clicked.getZ());
                final Optional<ComponentDefinition> component = host.activeMap().componentAt(pos);
                if (component.isPresent()) {
                    event.setCancelled(true);
                    if (component.get().type() == ComponentType.ARMOR_SHOP) {
                        // 2026-12-20 user feedback: armor is bought by clicking
                        // the visible mini armor stand, not this hidden trigger.
                        hintArmorStandPurchase(player);
                        return;
                    }
                    if (!canUseVendingMachine(player, component.get())) {
                        return;
                    }
                    host.m4Runtime().handleComponentClick(player, gp, component.get());
                    return;
                }
                // Area triggers: only components configured with radius > 0
                // match nearby blocks; exact-only machines (the Ultimate
                // Machine, the Lucky Chest and — now that the whole body is
                // marked — the Bumper Cars perk vending machine) stay
                // exact-block-only.
                final Optional<ComponentDefinition> nearby = host.activeMap().componentNear(pos);
                if (nearby.isPresent()) {
                    event.setCancelled(true);
                    if (nearby.get().type() == ComponentType.ARMOR_SHOP) {
                        // Same rule for the real Park Entrance armor shop's
                        // radius-3 area trigger: no more buying from thin air.
                        hintArmorStandPurchase(player);
                        return;
                    }
                    if (!canUseVendingMachine(player, nearby.get())) {
                        return;
                    }
                    host.m4Runtime().handleComponentClick(player, gp, nearby.get());
                    return;
                }
                final Optional<DoorDefinition> door = host.doorForInteraction(pos);
                if (door.isPresent()) {
                    event.setCancelled(true);
                    handleDoorInteraction(player, gp, door.get());
                    return;
                }
                // 2026-12-19 23:5x feedback "门的交互范围太大了 特别容易误触
                // 缩窄它": the old forgiving doorNear(pos, 2.5) halo matched ANY
                // click within 2.5 blocks of the trigger OR any of the door's
                // 69/43/47 body blocks -- an invisible ~3-block-thick shell
                // around every door that opened it while players fired at or
                // clicked nearby machines, walls and floor. The door block
                // list is now the union of both in-game captures and covers
                // every visible door block, so only exact clicks on the
                // trigger or a listed body block above count. The body halo is
                // intentionally gone (no trigger halo either): a click on the
                // air/floor/wall/machine beside a door must never trigger it.
                // Right-click air still never opens a door (clicked == null).
            }
            if (host.skillItems().isMagicArmorBlade(event.getItem())) {
                // Magic Armor replaces slot 1 with a temporary Ruinous Blade:
                // right-click casts the stack-free dash (1.5s CD); left-click
                // is still the saved base melee weapon via the entity event.
                event.setCancelled(true);
                if (rightClick) {
                    skillService.tryUseMagicArmorBlade(player, gp);
                }
                return;
            }
            final SkillType skill = host.skillItems().skillOf(event.getItem());
            if (skill != null) {
                event.setCancelled(true);
                handleSkillUse(player, gp, skill);
                return;
            }
            final WeaponType held = host.weaponItems().weaponOf(event.getItem());
            if (held != null && held.isFirearm()) {
                // Keep the item-use path alive so the client can enter the
                // silent "using item" state that drives hold-to-fire, while
                // still denying any vanilla block interaction. For air clicks
                // this simply lets the consumable component start. The
                // explicit Result calls are required because setCancelled(true)
                // would also deny item use.
                event.setUseInteractedBlock(Event.Result.DENY);
                event.setUseItemInHand(Event.Result.ALLOW);
                handleFire(player, gp, held);
                return;
            }
            if (held != null && held.isMelee()) {
                // The Knife still starts its normal guard on this same click,
                // so Enhanced's block-stacking immunity is not lost.
                if (held.getFamily() == WeaponFamily.KNIFE) {
                    // 2026-12-21 19:4x user: the sword (Knife) carries the
                    // shield-style blocks_attacks component (50% block). Vanilla
                    // only starts the "using item" (blocking) state when the
                    // interaction is not cancelled, so let item use through just
                    // like the firearm branch; the clicked block is denied so a
                    // plain right-click only raises the guard (machine / door
                    // clicks were already handled and returned above).
                    event.setUseInteractedBlock(Event.Result.DENY);
                    event.setUseItemInHand(Event.Result.ALLOW);
                    return;
                }
                event.setCancelled(true);
            }
            return;
        }
        // Left click: any firearm reloads; melee is handled in EntityDamageByEntityEvent.
        if (host.skillItems().isMagicArmorBlade(event.getItem())) {
            event.setCancelled(true);
            return;
        }
        final WeaponType held = host.weaponItems().weaponOf(event.getItem());
        if (held != null && held.isFirearm()) {
            event.setCancelled(true);
            handleReload(player, gp, held);
        } else if (held != null && held.isMelee() && action == Action.LEFT_CLICK_BLOCK) {
            event.setCancelled(true);
        }
    }

    /**
     * Preparation-phase interaction: only the temporary Pistol is usable
     * (fire/reload under the normal weapon rules), the blank Guide can open as
     * a vanilla written book, and everything else is inert. The centre Settings
     * item is handled by GameSettingsMenu before this method is reached.
     */
    private void handleCountdownInteract(final PlayerInteractEvent event, final Player player,
                                         final GamePlayer gp, final Action action) {
        final boolean rightClick = action == Action.RIGHT_CLICK_AIR
                || action == Action.RIGHT_CLICK_BLOCK;
        final boolean leftClick = action == Action.LEFT_CLICK_AIR
                || action == Action.LEFT_CLICK_BLOCK;
        if (!rightClick && !leftClick) {
            return;
        }
        final ItemStack item = event.getItem();
        final WeaponType held = host.weaponItems().weaponOf(item);
        if (held != null && PreGameRules.isCountdownUsable(held)) {
            if (rightClick) {
                event.setUseInteractedBlock(Event.Result.DENY);
                event.setUseItemInHand(Event.Result.ALLOW);
                handleFire(player, gp, held);
            } else {
                event.setCancelled(true);
                handleReload(player, gp, held);
            }
            return;
        }
        if (rightClick) {
            // Written books open through the vanilla use path. No other
            // COUNTDOWN item should open chests, press buttons, etc.
            if (item == null || item.getType() != Material.WRITTEN_BOOK) {
                event.setCancelled(true);
            }
        } else if (action == Action.LEFT_CLICK_BLOCK) {
            event.setCancelled(true);
        }
    }

    /** RUNNING allows every weapon; COUNTDOWN allows only the temporary Pistol. */
    private boolean weaponUsableNow(final WeaponType type) {
        if (host.session() == null) {
            return false;
        }
        return host.session().getPhase() == GamePhase.RUNNING
                || (host.session().getPhase() == GamePhase.COUNTDOWN
                        && PreGameRules.isCountdownUsable(type));
    }

    /**
     * Routes a confirmed door click to {@code MapRuntime.handleDoorClick}, but
     * collapses repeated "not enough gold" clicks by the same player on the
     * same door into one per {@link #DOOR_REFUSAL_THROTTLE_MILLIS}. Only the
     * refusal case is throttled: when the door is already open or the player
     * can afford it, {@code handleDoorClick} runs every time so successful
     * opens and "already open" feedback are untouched. The caller has already
     * cancelled the interaction either way.
     */
    private void handleDoorInteraction(final Player player, final GamePlayer gp, final DoorDefinition door) {
        final long now = System.currentTimeMillis();
        final boolean refusal = !host.session().isDoorOpen(door.id()) && gp.getGold() < door.cost();
        if (!refusal) {
            host.handleDoorClick(player, gp, door);
            return;
        }
        final Map<String, Long> perDoor = doorRefusalAt.computeIfAbsent(player.getUniqueId(),
                ignored -> new HashMap<>());
        final long last = perDoor.getOrDefault(door.id(), 0L);
        if (last > 0L && now - last < DOOR_REFUSAL_THROTTLE_MILLIS) {
            // Same player, same door, still cannot afford: swallow the duplicate
            // "Need N G..." feedback, the [door] ... lacked gold FINE log and the
            // villager "no" sound for this click.
            return;
        }
        perDoor.put(door.id(), now);
        host.handleDoorClick(player, gp, door);
    }

    /**
     * Right-click trigger handler: one press = one shot attempt. The gun's
     * own shoot cooldown (Pistol 0.5 s, Rifle 0.2 s, Shotgun 1.4 s) decides
     * whether the press fires; excessive clicks are ignored, never turned
     * into a reload. Reload is only an explicit left click or the automatic
     * reload after the magazine actually reaches 0 rounds.
     *
     * <p><b>Hold-to-fire (2026-12-18):</b> A right click fires immediately,
     * exactly as before. In addition, firearms carry a silent consumable data
     * component (24 h duration, no animation/sound/particles, neutral use
     * effects) so the vanilla client keeps the using-item state while the
     * button stays down. {@link #tickHeldFire} then fires from
     * {@link Player#isHandRaised()} on the 1-tick weapon task at the weapon's
     * normal interval, up to the same cadence as high-CPS clicking. This is
     * not the removed {@code startUsingItem} hack: the client starts the use
     * itself through the normal interaction path.</p>
     */
    public void handleFire(final Player player, final GamePlayer gp, final WeaponType type) {
        handleFire(player, gp, type, System.currentTimeMillis());
    }

    /**
     * Fire attempt with an explicit timestamp. Immediate clicks pass
     * {@code System.currentTimeMillis()}; held auto-fire passes its logical
     * cooldown timestamp so the cadence does not drift to the next server
     * tick (see {@link HeldFireCadence}).
     */
    public void handleFire(final Player player, final GamePlayer gp, final WeaponType type,
                            final long now) {
        if (host.session() == null || !weaponUsableNow(type) || gp.isDowned()) {
            return;
        }
        final int heldSlot = player.getInventory().getHeldItemSlot();
        final WeaponState state = gp.getWeaponForSlot(heldSlot, type);
        if (state == null || !type.isFirearm()) {
            return;
        }
        // A multi-round burst owns the trigger until its last projectile is
        // delivered (one round every 2 ticks). A manual click inside that
        // window must not consume another magazine round or replay the muzzle
        // flash / shot sound / cooldown for a shot that MultiHitscanBehavior
        // will refuse because the burst is already active.
        if (host.activeBursts().contains(player.getUniqueId())) {
            return;
        }
        final int heldItemOc = host.weaponItems().overclockOf(player.getInventory().getItemInMainHand());
        if (heldItemOc != state.getOverclockLevel()) {
            state.syncOverclockLevelWithoutRefill(heldItemOc);
        }
        final long interval = gp.isFirearmNoCooldownMode() ? 0L : gp.getFireIntervalMillis(type, state);
        final WeaponState.FireResult result = state.tryFire(now, interval,
                !gp.isInfiniteAmmoMode());
        // Diagnostic for gun-swap / per-weapon cooldown reports (FINE, off by
        // default — 2026-12-20 log-noise cleanup): one line per trigger attempt
        // showing which gun was asked to fire and whether its OWN cooldown
        // accepted it.
        host.plugin().getLogger().fine("[gun] fire " + player.getName() + " " + type.getId()
                + " result=" + result + " now=" + now + " nextFireAt=" + state.getNextFireAtMillis()
                + " interval=" + interval + " mag=" + state.getAmmoInMagazine());
        if (result == WeaponState.FireResult.FIRED) {
            // 2026-12-19 user feedback: burst guns must lose one magazine round
            // per projectile, at the moment each projectile fires — not the
            // whole burst up front. `tryFire` above already consumed the first
            // round; MultiHitscanBehavior consumes one round before each
            // follow-up projectile (and auto-reloads when the magazine empties).
            fireShot(player, gp, type, now, 1);
            maybeAutoReload(player, gp, type, System.currentTimeMillis());
        } else if (result == WeaponState.FireResult.EMPTY) {
            if (!maybeAutoReload(player, gp, type, now)) {
                // 2026-12-20 screenshot ③: the old red actionbar
                // "<Name> is out of ammo." becomes a coloured chat hint.
                sendOutOfAmmoMessage(player);
            }
        } else if (result == WeaponState.FireResult.RELOADING) {
            // 2026-12-20 task-50: a fire attempt while the held gun is
            // reloading no longer replaces the actionbar with a transient
            // yellow "Reloading..."; the persistent red bold RELOADING
            // indicator (HudManager) simply stays on screen.
        }
        // COOLDOWN: silently ignore the extra click. It is the gun's shoot
        // cooldown, not a reload; the next click after the interval fires.
    }

    /** Sends {@link #outOfAmmoMessage()} to {@code player} at most once per second. */
    private void sendOutOfAmmoMessage(final Player player) {
        final long now = System.currentTimeMillis();
        final Long last = outOfAmmoMessageAt.get(player.getUniqueId());
        if (last != null && now - last < OUT_OF_AMMO_FEEDBACK_THROTTLE_MILLIS) {
            return;
        }
        outOfAmmoMessageAt.put(player.getUniqueId(), now);
        player.sendMessage(outOfAmmoMessage(LocalizedText.lang(player)));
    }

    /**
     * Starts an automatic reload only when the magazine is ACTUALLY empty and
     * there is reserve ammo. This is the single gate for auto-reload: firing
     * another round while the magazine still has rounds never calls it.
     *
     * @return true if the gun is reloading now or was already reloading; false
     *         if it is empty with no reserve (cannot auto-reload)
     */
    public boolean maybeAutoReload(final Player player, final GamePlayer gp, final WeaponType type, final long now) {
        final WeaponState state = gp.getWeaponForSlot(player.getInventory().getHeldItemSlot(), type);
        if (state == null) {
            return false;
        }
        // /zgui infinite-ammo mode never needs a reload and keeps firing with
        // the current (refilled) magazine; do not start a blocking reload.
        if (gp.isInfiniteAmmoMode()) {
            return true;
        }
        if (state.isReloading(now)) {
            return true;
        }
        if (state.getAmmoInMagazine() > 0) {
            return true;
        }
        if (state.getReserveAmmo() <= 0) {
            return false;
        }
        if (!state.beginReload(now)) {
            return false;
        }
        host.plugin().getLogger().fine("[gun] auto-reload started for " + player.getName() + " " + type.getId()
                + " (magazine reached 0/" + type.getMagazineSize() + ", reserve=" + state.getReserveAmmo() + ")");
        // 2026-12-20 task-50: no transient "Reloading..." actionbar any more;
        // updateHud() below puts the persistent red bold RELOADING indicator
        // on screen while this gun stays held and reloading.
        // 2026-12-20 A-level capture: every gun's reload is one horse gallop at
        // volume 1.0 / pitch 0.4920635 (15/15 EXACT left-click captures).
        player.playSound(player.getLocation(), Sound.ENTITY_HORSE_GALLOP, 1.0f, reloadPitch(type));
        host.refreshHud();
        return true;
    }

    public void fireShot(final Player player, final GamePlayer gp, final WeaponType type,
                          final long now, final int firedRounds) {
        final Location eye = player.getEyeLocation();
        final Vector aim = eye.getDirection().normalize();
        final Location muzzle = eye.clone().add(aim.clone().multiply(0.75));
        playGunSound(player, eye, type);
        final WeaponBehavior behavior = behaviors.get(type.getShotBehavior());
        if (behavior != null) {
            behavior.fire(this, player, gp, type, eye, aim, muzzle, now, firedRounds);
        }
        spawnMuzzleEffect(muzzle, aim, type);
        host.refreshHud();
    }

    /**
     * Applies bullet-delivered perks and weapon elemental effects to a target
     * that survived the hit. Frozen Bullets applies Slowness (amplifier 1,
     * ~30% in Minecraft rather than the source's 25% -- potion granularity),
     * for the documented 4 s [remake] duration. Flamethrowers ignite via
     * {@link #applyBurn}.
     */
    public void applyBulletEffects(final LivingEntity target, final GamePlayer gp,
                                    final WeaponType type, final long now) {
        if (!target.isValid() || target.isDead() || target.getHealth() <= 0.0) {
            return;
        }
        if (type.isFlame()) {
            applyBurn(target, now);
            return;
        }
        // P7 R7-02 map-only Flame Bullets perk (Dead End / Prison): every
        // bullet hit ignites the target with the same 4 s burn as the
        // Flamethrower. AA never sells this perk, so AA hits are unchanged.
        if (gp.hasPerk(PerkType.FLAME_BULLETS)) {
            applyBurn(target, now);
        }
        if (gp.hasPerk(PerkType.FROZEN_BULLETS)) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                    (int) (CombatRules.FROZEN_BULLETS_DURATION_MILLIS / 50L), 1,
                    false, false, true));
            skillService.applyFrozenBulletsAura(target, now);
        }
    }

    /**
     * Elder Gun stun: high-level Slowness for {@link ElderGunRules#STUN_DURATION_MILLIS}
     * (a [remake] value). Ender Zombie (profile {@code de_ender_zombie}) is
     * immune per the Dead End monster table; other targets still take the
     * weapon's damage. AI is not toggled, so stationary Blaze/Ghast kinds keep
     * their existing state.
     */
    @Override
    public void applyStun(final LivingEntity target, final long now) {
        if (target == null || !target.isValid() || target.isDead() || target.getHealth() <= 0.0) {
            return;
        }
        final String profileId = ZombieTags.profileIdFromTags(target.getScoreboardTags());
        if (!ElderGunRules.canStunProfile(profileId)) {
            return;
        }
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                ElderGunRules.STUN_DURATION_TICKS, ElderGunRules.STUN_SLOWNESS_AMPLIFIER,
                false, false, false));
    }

    /**
     * Blow Dart hit rider. Every surviving target is slowed; tracked targets
     * also enter/refresh a poison window that pulses 1 HP every 0.5 s. The DE
     * Pig Zombie profile (and the base PIG_ZOMBIE slot) is poison-immune but
     * still receives the separate slow effect (source: "immune to poison").
     */
    @Override
    public void applyBlowDartEffects(final Player attacker, final LivingEntity target, final long now) {
        if (attacker == null || target == null || !target.isValid()
                || target.isDead() || target.getHealth() <= 0.0) {
            return;
        }
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                (int) (BlowDartRules.SLOW_DURATION_MILLIS / 50L),
                BlowDartRules.SLOW_AMPLIFIER, false, false, true));
        final TrackedZombie tracked = host.zombies().get(target.getUniqueId());
        if (tracked == null) {
            return; // practice dummies have no poison-tick tracking
        }
        final String profileId = ZombieTags.profileIdFromTags(target.getScoreboardTags());
        if (BlowDartRules.isPoisonImmune(tracked.kind(), profileId)) {
            return;
        }
        final long untilAt = now + BlowDartRules.POISON_DURATION_MILLIS;
        final PoisonState existing = poisonDots.get(target.getUniqueId());
        if (existing != null && existing.untilAt > now) {
            existing.untilAt = Math.max(existing.untilAt, untilAt);
            existing.attackerId = attacker.getUniqueId();
        } else {
            poisonDots.put(target.getUniqueId(), new PoisonState(untilAt,
                    now + BlowDartRules.POISON_TICK_INTERVAL_MILLIS, attacker.getUniqueId()));
        }
    }

    /** Drives the 0.5 s Blow Dart poison pulses from the existing 1-tick weapon task. */
    private void tickPoisonDots(final long now) {
        if (poisonDots.isEmpty()) {
            return;
        }
        final Iterator<Map.Entry<UUID, PoisonState>> iterator = poisonDots.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, PoisonState> entry = iterator.next();
            final PoisonState state = entry.getValue();
            if (now >= state.untilAt) {
                iterator.remove();
                continue;
            }
            if (now < state.nextTickAt) {
                continue;
            }
            final TrackedZombie tracked = host.zombies().get(entry.getKey());
            final LivingEntity target = tracked == null ? null : tracked.entity();
            if (target == null || !target.isValid() || target.isDead() || target.getHealth() <= 0.0) {
                iterator.remove();
                continue;
            }
            final Player attacker = Bukkit.getPlayer(state.attackerId);
            if (attacker == null || !attacker.isOnline()) {
                iterator.remove();
                continue;
            }
            host.damageZombieFromSession(target, attacker, BlowDartRules.POISON_TICK_DAMAGE);
            state.nextTickAt += BlowDartRules.POISON_TICK_INTERVAL_MILLIS;
            if (state.nextTickAt <= now) {
                // Never burst-catch-up after a lag spike; resume the cadence.
                state.nextTickAt = now + BlowDartRules.POISON_TICK_INTERVAL_MILLIS;
            }
            if (!target.isValid() || target.isDead() || target.getHealth() <= 0.0) {
                iterator.remove();
            }
        }
    }

    /** Per-target Blow Dart poison deadline and next pulse time. */
    private static final class PoisonState {
        long untilAt;
        long nextTickAt;
        UUID attackerId;

        PoisonState(final long untilAt, final long nextTickAt, final UUID attackerId) {
            this.untilAt = untilAt;
            this.nextTickAt = nextTickAt;
            this.attackerId = attackerId;
        }
    }

    /**
     * Task-driven auto reload for a multi-round burst whose follow-up
     * projectile found an empty magazine (2026-12-19 per-projectile ammo).
     */
    @Override
    public void autoReloadAfterEmpty(final Player player, final GamePlayer gp, final WeaponType type) {
        if (player == null || gp == null || type == null) {
            return;
        }
        maybeAutoReload(player, gp, type, System.currentTimeMillis());
    }

    /** Marks a zombie as allowed to keep its fire ticks for the [remake] burn duration. */
    public void applyBurn(final LivingEntity target, final long now) {
        if (!target.isValid() || target.isDead() || target.getHealth() <= 0.0) {
            return;
        }
        final long deadline = now + CombatRules.FLAME_BURN_DURATION_MILLIS;
        host.burnUntil().merge(target.getUniqueId(), deadline, Math::max);
        target.setFireTicks((int) Math.max(target.getFireTicks(),
                CombatRules.FLAME_BURN_DURATION_MILLIS / 50L));
    }

    /**
     * Hit feedback as a chat message, matching the original server's tellraw:
     * {@code +<gold> Gold[ (Critical Hit)]} in gold. Never shown in the
     * actionbar. Delegates to {@link #sendGoldChat(Player, long, boolean)}.
     *
     * <p>2026-12-20 user feedback: the trailing gray running balance
     * {@code " (<total>)"} is intentionally NOT shown on the gold-gain line
     * (the sidebar already shows gold); the format is only
     * {@code +N Gold} / {@code +N Gold (Critical Hit)}.</p>
     */
    public void sendHitGold(final Player player, final long gold, final boolean critical) {
        host.sendGoldChat(player, gold, critical);
    }

    public void handleReload(final Player player, final GamePlayer gp, final WeaponType type) {
        if (host.session() == null || !weaponUsableNow(type) || gp.isDowned()) {
            return;
        }
        final WeaponState state = gp.getWeaponForSlot(player.getInventory().getHeldItemSlot(), type);
        if (state == null || !type.isFirearm()) {
            return;
        }
        final long now = System.currentTimeMillis();
        host.plugin().getLogger().fine("[gun] manual reload requested for " + player.getName() + " " + type.getId()
                + " (mag=" + state.getAmmoInMagazine() + "/" + type.getMagazineSize()
                + ", reserve=" + state.getReserveAmmo() + ", reloading=" + state.isReloading(now) + ")");
        if (state.isReloading(now)) {
            host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                    "Already reloading...", "已经在换弹了……"), NamedTextColor.YELLOW);
            return;
        }
        if (ReloadFeedbackRules.magazineIsFull(type, state)) {
            // 2026-12-20 task-50: a left click with a full magazine is silent --
            // no "magazine is full." actionbar, no sound, and the reload still
            // does not start.
            return;
        }
        if (state.getReserveAmmo() <= 0) {
            host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                    "No reserve ammo.", "没有备用弹药了。"), NamedTextColor.RED);
            return;
        }
        if (state.beginReload(now)) {
            // 2026-12-20 task-50: keep the reload-start gallop; the actionbar is
            // now the persistent red bold RELOADING refreshed by updateHud()
            // (no transient yellow "Reloading...").
            player.playSound(player.getLocation(), Sound.ENTITY_HORSE_GALLOP,
                    1.0f, reloadPitch(type));
            host.refreshHud();
        }
    }

    /** Called at HIGHEST priority for entity melee hits. */
    public void handleEntityDamageByEntity(final EntityDamageByEntityEvent event) {
        if (host.session() == null || host.cleaningUp()) {
            return;
        }
        final Entity victim = event.getEntity();
        final Entity damager = event.getDamager();
        // Participants must never be able to hit each other (Knife/Puncher or
        // any other vanilla melee path). Cancel before the zombie-vs-zombie and
        // weapon-specific logic so friendly fire never reaches the health pool.
        if (victim instanceof Player victimPlayer && damager instanceof Player attacker
                && host.session().getPlayer(victimPlayer.getUniqueId()) != null
                && host.session().getPlayer(attacker.getUniqueId()) != null) {
            event.setCancelled(true);
            return;
        }
        // Session zombies() must never hurt each other. This happened in the
        // 12:38 live run: a Skeleton's stray arrow provoked an Alien, and the
        // Alien killed the R1 Eye Hunter ("Eye Hunter was slain by Alien").
        // Cancel zombie-vs-zombie melee and zombie-owned projectile hits.
        if (host.zombies().containsKey(victim.getUniqueId()) && host.isZombieOrOwnedProjectile(damager)) {
            event.setCancelled(true);
            return;
        }
        if (!(damager instanceof Player player)) {
            return;
        }
        final GamePlayer gp = host.session().getPlayer(player.getUniqueId());
        if (gp == null) {
            return;
        }
        final boolean victimIsZombie = host.zombies().containsKey(event.getEntity().getUniqueId());
        final ItemStack mainHand = player.getInventory().getItemInMainHand();
        final boolean magicArmorBlade = host.skillItems().isMagicArmorBlade(mainHand);
        WeaponType held = host.weaponItems().weaponOf(mainHand);
        if (magicArmorBlade) {
            // Left-click keeps the saved melee weapon's swing stats while the
            // displayed item is the temporary Ruinous Blade.
            final WeaponType base = skillService.magicArmorBladeBaseWeapon(player);
            held = base != null && base.isMelee() ? base : WeaponType.KNIFE;
        }
        if (!victimIsZombie) {
            return;
        }
        // Our hitscan pistol shot and the admin killzombies helper both call
        // LivingEntity#damage, which fires this same event. Let exactly that
        // internally requested hit through; only real left-click melee
        // attacks are subject to the Knife-only gate below.
        if (host.internalDamageVictims().remove(event.getEntity().getUniqueId())) {
            return;
        }
        if (gp.isDowned() || host.session().getPhase() != GamePhase.RUNNING) {
            event.setCancelled(true);
            return;
        }
        if (held == null || !held.isMelee()) {
            event.setCancelled(true);
            // Left-click on a zombie with a gun is a reload attempt (no melee),
            // so "left click at any time" also works when a zombie is under
            // the crosshair instead of only on air/blocks.
            if (held != null && held.isFirearm()) {
                handleReload(player, gp, held);
            }
            return;
        }
        final long now = System.currentTimeMillis();
        final WeaponState state = gp.getWeaponForSlot(player.getInventory().getHeldItemSlot(), held);
        final WeaponState.FireResult result = state.tryFire(now, gp.getFireIntervalMillis(held, state));
        if (result != WeaponState.FireResult.FIRED) {
            event.setCancelled(true);
            return;
        }
        final LivingEntity primary = (LivingEntity) event.getEntity();
        final double baseMeleeDamage = held.getDamage();
        // The primary melee hit is the one player-damage path that does not go
        // through damageZombieFromSession. Apply the same balance + ULTIMATE
        // PERK multiplier here. Puncher splash below still passes the RAW
        // baseMeleeDamage to damageZombieFromSession, where it is scaled once.
        final double scaledMeleeDamage = baseMeleeDamage
                * session().getOutgoingDamageMultiplier(gp.getUuid())
                * skillService.outgoingDamageMultiplier(player)
                * state.getOverclockDamageMultiplier();
        final double damage = host.withInstaKill(primary, scaledMeleeDamage, now);
        event.setDamage(damage);
        skillService.onSessionDamageDealt(player);
        if (BowlerRules.isBowler(held) && primary.isValid() && !primary.isDead()) {
            // 2024 Prison melee control weapon: hit applies a [remake] heavy
            // Slowness root for the published 1.0 s base / 1.5 s upgraded
            // duration. No AI toggle, so stationary mobs keep their state.
            primary.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                    BowlerRules.stunDurationTicks(held), BowlerRules.STUN_SLOWNESS_AMPLIFIER,
                    false, false, false));
        }
        final TrackedZombie tracked = host.zombies().get(primary.getUniqueId());
        final String targetName = tracked == null ? primary.getName() : tracked.kind().displayName();
        final boolean lethal = primary.getHealth() <= damage;
        // 2026-12-19 Insta Kill: the primary melee target is settled by the
        // EntityDamageByEntityEvent itself (not damageZombieFromSession), so its
        // flat +50 kill reward is credited here when the boosted hit is lethal.
        // G-06 (2026-12-20): a Ghast / Giant / Boss is immune to Insta Kill, so
        // primaryInstaKill is false for it: no boost, no +50, and its normal
        // melee hit gold is paid through awardWeaponHitGoldFor (which returns 0
        // only for the zombies() Insta Kill can one-shot).
        final boolean primaryInstaKill = host.isInstaKillActiveFor(primary, now);
        final long primaryGold = host.awardWeaponHitGoldFor(player, primary, held.getHitGold(), now);
        final long primaryKillGold = primaryInstaKill && lethal
                ? host.session().awardInstaKillKillGold(player.getUniqueId(), now) : 0L;
        final Map<UUID, HitAccumulator> hits = new LinkedHashMap<>();
        final HitAccumulator primaryAcc = new HitAccumulator(targetName);
        primaryAcc.damage = damage;
        primaryAcc.gold = primaryGold + primaryKillGold;
        primaryAcc.projectilesHit = 1;
        primaryAcc.killed = lethal;
        hits.put(primary.getUniqueId(), primaryAcc);
        long totalGold = primaryGold;
        int killCount = lethal ? 1 : 0;
        int targetsHit = 1;
        boolean anyInstaKillHit = primaryInstaKill;

        // The Puncher: every swing can hit several zombies(), but the wider
        // multi-target knockback has its own 5 s (base) / 3 s (upgraded)
        // cooldown. Its normal 0.5 s swing cooldown still applies to the
        // primary target.
        final boolean puncher = held.getShotBehavior() == ShotBehavior.PUNCHER;
        final boolean special = puncher
                && gp.tryUseSpecial(held.getFamily(), now, held.getSpecialCooldownMillis());
        if (special && held.getSpecialTargets() > 1) {
            final List<LivingEntity> extras = new ArrayList<>();
            for (final TrackedZombie candidate : host.zombies().values()) {
                final LivingEntity other = candidate.entity();
                if (other == primary || !other.isValid() || other.isDead() || other.getHealth() <= 0.0) {
                    continue;
                }
                if (other.getLocation().distanceSquared(primary.getLocation())
                        <= PUNCHER_SPLASH_RADIUS * PUNCHER_SPLASH_RADIUS) {
                    extras.add(other);
                }
            }
            extras.sort((a, b) -> Double.compare(
                    a.getLocation().distanceSquared(primary.getLocation()),
                    b.getLocation().distanceSquared(primary.getLocation())));
            for (final LivingEntity other : extras) {
                if (targetsHit >= held.getSpecialTargets() || host.session() == null
                        || host.session().getPhase() != GamePhase.RUNNING) {
                    break;
                }
                if (!other.isValid() || other.isDead() || other.getHealth() <= 0.0) {
                    continue;
                }
                final TrackedZombie otherTracked = host.zombies().get(other.getUniqueId());
                final String otherName = otherTracked == null ? other.getName() : otherTracked.kind().displayName();
                // Puncher splash goes through damageZombieFromSession, which
                // pays + announces the flat +50 Insta Kill kill reward itself.
                final boolean otherInstaKill = host.isInstaKillActiveFor(other, now);
                anyInstaKillHit |= otherInstaKill;
                final long gold = host.awardWeaponHitGoldFor(player, other, held.getHitGold(), now);
                // G-06: pass the UN-boosted melee damage; damageZombieFromSession
                // boosts per target via withInstaKill, so an immune splash target
                // (e.g. a Ghast/Giant/Boss next to the primary) never inherits
                // the primary's boosted lethal damage.
                host.damageZombieFromSession(other, player, baseMeleeDamage);
                final boolean otherKilled = !other.isValid() || other.isDead() || other.getHealth() <= 0.0;
                final HitAccumulator acc = hits.computeIfAbsent(other.getUniqueId(),
                        ignored -> new HitAccumulator(otherName));
                acc.damage += baseMeleeDamage;
                acc.gold += gold;
                acc.projectilesHit++;
                acc.killed |= otherKilled;
                totalGold += gold;
                if (otherKilled) {
                    killCount++;
                }
                targetsHit++;
                host.applyKnockback(player, other, 0.85);
            }
        }
        if (special) {
            host.applyKnockback(player, primary, 0.85);
        }
        final boolean anyNonLethal = hits.values().stream().anyMatch(acc -> !acc.killed);
        if (anyNonLethal) {
        playHitSound(player, held, false);
        }
        if (primaryKillGold > 0L) {
            // Insta Kill primary kill: one "+50 Gold" line, never critical.
            sendHitGold(player, primaryKillGold, false);
        }
        // Regular melee hit gold behaves exactly as before outside Insta Kill
        // (including its old "+0 Gold" edge when the multiplier is 0%). While
        // Insta Kill is active the hit gold is suppressed and each kill has
        // already printed its own "+<reward> Gold" line.
        if (!anyInstaKillHit || totalGold > 0L) {
            sendHitGold(player, totalGold, false);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG,
                puncher ? 0.95f : 0.8f, puncher ? 0.82f : 1.2f);
        if (special && targetsHit > 1) {
            player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.35f, 1.55f);
        }
    }

    /**
     * Called at HIGHEST priority for item durability changes. Weapon items use
     * their durability bar exclusively for runtime-driven visuals (the reload
     * fill animation and the out-of-ammo empty bar written by
     * {@link #syncWeaponItems}), so ordinary melee use (Puncher/Knife) and any
     * other source must not consume or break that bar: real durability loss is
     * still cancelled here.
     */
    public void handlePlayerItemDamage(final PlayerItemDamageEvent event) {
        if (host.session() == null || host.cleaningUp()) {
            return;
        }
        if (host.session().getPlayer(event.getPlayer().getUniqueId()) == null) {
            return;
        }
        if (host.weaponItems().weaponOf(event.getItem()) != null) {
            event.setCancelled(true);
        }
    }

    /**
     * Safety net for the silent consumable data component used by hold-to-fire.
     * Its 24-hour duration is never reached in normal play, but a tagged
     * firearm must never be eaten or shrink by one if some external plugin() or
     * an extreme session() somehow completes the use.
     */
    public void handlePlayerItemConsume(final PlayerItemConsumeEvent event) {
        if (host.weaponItems().weaponOf(event.getItem()) != null) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------- WeaponContext implementation

    @Override
    public GameSession session() {
        return host.session();
    }

    @Override
    public boolean isCleaningUp() {
        return host.cleaningUp();
    }

    @Override
    public World activeWorld() {
        return host.activeWorld();
    }

    @Override
    public Map<UUID, TrackedZombie> zombies() {
        return host.zombies();
    }

    @Override
    public WeaponItemFactory weaponItems() {
        return host.weaponItems();
    }

    @Override
    public boolean beginBurst(final UUID playerId) {
        return host.activeBursts().add(playerId);
    }

    @Override
    public void endBurst(final UUID playerId) {
        host.activeBursts().remove(playerId);
    }

    @Override
    public BukkitTask scheduleBurst(final Runnable task) {
        final BukkitTask scheduled = Bukkit.getScheduler().runTaskTimer(host.plugin(), task,
                MULTI_SHOT_BURST_TICKS, MULTI_SHOT_BURST_TICKS);
        host.burstTasks().add(scheduled);
        return scheduled;
    }

    @Override
    public void cancelBurstTask(final BukkitTask task) {
        cancelTask(task);
        host.burstTasks().remove(task);
    }

    @Override
    public BukkitTask scheduleWeaponTask(final Runnable task, final long periodTicks) {
        final long period = Math.max(1L, periodTicks);
        final BukkitTask scheduled = Bukkit.getScheduler().runTaskTimer(host.plugin(), task, period, period);
        host.burstTasks().add(scheduled);
        return scheduled;
    }

    @Override
    public void cancelWeaponTask(final BukkitTask task) {
        cancelTask(task);
        host.burstTasks().remove(task);
    }

    @Override
    public boolean instaKillActiveFor(final LivingEntity target, final long now) {
        return host.isInstaKillActiveFor(target, now);
    }

    @Override
    public long awardHitGold(final Player player, final LivingEntity target,
                             final long baseGold, final long now) {
        return host.awardWeaponHitGoldFor(player, target, baseGold, now);
    }

    @Override
    public void goldFeedback(final Player player, final long gold, final boolean critical) {
        sendHitGold(player, gold, critical);
    }

    @Override
    public Location jitter(final Location center, final double radius) {
        return jitterLocation(center, radius);
    }

    @Override
    public Vector coneDirection(final Vector aim, final double coneAngleRadians) {
        return randomConeDirection(aim, coneAngleRadians);
    }

    /**
     * Zapper discharge sound (moved out of {@link ChainLightningBehavior} in
     * 2026-12-20 task-47 so the behavior class can be unit-tested without a
     * Bukkit server registry): same {@code ENTITY_LIGHTNING_BOLT_IMPACT}
     * sound, volume 0.55 and pitch 1.35 at the primary target's location.
     */
    @Override
    public void playChainLightningSound(final Location location) {
        if (host.activeWorld() != null && location != null) {
            host.activeWorld().playSound(location, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.55f, 1.35f);
        }
    }
}
