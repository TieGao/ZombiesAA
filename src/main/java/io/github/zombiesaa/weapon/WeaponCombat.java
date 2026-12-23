package io.github.zombiesaa.weapon;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameFeedbackText;
import io.github.zombiesaa.game.GameRuntimeBase.HitAccumulator;
import io.github.zombiesaa.game.GameRuntimeBase.PelletTrace;
import io.github.zombiesaa.game.GameRuntimeBase.ShotgunTarget;
import io.github.zombiesaa.game.GameRuntimeBase.TrackedZombie;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.game.PreGameRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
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
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.FloatingShopInteractionRules;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.map.VendingInteractionRules;
import io.github.zombiesaa.map.WindowDefinition;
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
import io.papermc.paper.datacomponent.DataComponentTypes;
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
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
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
import java.util.Deque;
import java.util.EnumMap;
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
import io.github.zombiesaa.game.GameRuntimeBase;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.map.MapRuntime;
import io.github.zombiesaa.weapon.WeaponCombat;
import io.github.zombiesaa.zombie.ZombieManager;

/**
 * Weapon layer: per-weapon cooldown firing, held right-click auto fire, reload,
 * burst/shotgun/chain/flame behaviours, melee/Puncher, knockback and weapon
 * item sync.
 */
public abstract class WeaponCombat extends WeaponSkills implements WeaponContext {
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

    protected WeaponCombat(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
        behaviors.put(ShotBehavior.HITSCAN, new HitscanBehavior());
        behaviors.put(ShotBehavior.SHOTGUN_PELLETS, new ShotgunBehavior());
        behaviors.put(ShotBehavior.MULTI_HITSCAN, new MultiHitscanBehavior());
        behaviors.put(ShotBehavior.CHAIN_LIGHTNING, new ChainLightningBehavior());
        behaviors.put(ShotBehavior.FLAME_STREAM, new FlameStreamBehavior());
    }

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

    protected void tickWeaponItems() {
        if (session == null || cleaningUp) {
            return;
        }
        // 彩虹皮革盔甲 (DYE_AURORA): one palette frame every 2 ticks (100 ms).
        if ((rainbowArmorTickCounter++ & 1) == 0) {
            tickRainbowArmor();
        }
        final long now = System.currentTimeMillis();
        for (final GamePlayer gp : session.getPlayers()) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline()) {
                continue;
            }
            syncWeaponItems(player, gp, now);
            tickHeldFire(player, gp, now);
            updateXpBar(player, gp, now);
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
    protected void tickHeldFire(final Player player, final GamePlayer gp, final long now) {
        if (!player.isHandRaised() || player.getActiveItemHand() != EquipmentSlot.HAND) {
            return;
        }
        final WeaponType type = weaponItems.weaponOf(player.getActiveItem());
        if (type == null || !type.isFirearm()) {
            return;
        }
        // The active item must still be the firearm in the main hand.
        if (weaponItems.weaponOf(player.getInventory().getItemInMainHand()) != type) {
            return;
        }
        final WeaponState state = gp.getWeapon(type);
        if (state == null || type.isInfiniteAmmo()) {
            return;
        }
        if (state.isReloading(now) || activeBursts.contains(player.getUniqueId())) {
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
        final long interval = gp.getFireIntervalMillis(type);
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
     * restore puts the pre-session items back, so the out-of-ammo bar never
     * survives a refill, upgrade or session cleanup.
     */
    protected void syncWeaponItems(final Player player, final GamePlayer gp, final long now) {
        for (int slot = 0; slot < 9; slot++) {
            final ItemStack item = player.getInventory().getItem(slot);
            if (item == null || item.getType().isAir()) {
                continue;
            }
            final WeaponType type = weaponItems.weaponOf(item);
            if (type == null) {
                continue;
            }
            final WeaponState state = gp.getWeapon(type);
            if (state == null) {
                continue;
            }
            // Defensive migration: items created by the 2026-12-22 morning
            // build still carry the removed minecraft:use_cooldown component
            // (e.g. a hotbar restored from a pre-update snapshot). Strip it
            // on the first sync tick instead of letting it block right-click
            // use again.
            final boolean legacyUseCooldown = item.hasData(DataComponentTypes.USE_COOLDOWN);
            final int desiredAmount = type.isInfiniteAmmo()
                    ? 1 : Math.max(1, Math.min(64, state.getAmmoInMagazine()));
            final int desiredDamage = weaponBarDamage(type, state, now, item,
                    gp.getFireIntervalMillis(type));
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

    protected static int currentItemDamage(final ItemStack item) {
        if (item == null || !(item.getItemMeta() instanceof Damageable damageable)) {
            return 0;
        }
        return damageable.hasDamage() ? damageable.getDamage() : 0;
    }

    /**
     * Durability damage for reload progress in [0,1]. At progress 0 the item
     * has max-1 damage (a tiny bar), at progress 1 damage is 1 (full green
     * bar); the next tick hides the bar by resetting damage to 0. Materials
     * without durability (max <= 1) never get a bar.
     */
    public static int reloadBarDamage(final ItemStack item, final double progress) {
        if (item == null) {
            return 0;
        }
        return WeaponCooldownRules.barDamage(item.getType().getMaxDurability(), progress);
    }

    /**
     * Desired durability damage for one tagged weapon item at {@code now} --
     * the single pure rule behind {@link #syncWeaponItems}. Never mutates
     * {@code state} or {@code item}.
     *
     * <ul>
     *   <li>Reloading (and the weapon actually has a reload time): the reload
     *       fill bar, {@link #reloadBarDamage(ItemStack, double)} from max-1 at
     *       progress 0 down to 1 at progress 1.</li>
     *   <li>Firearm with an empty magazine that is not reloading (reserve 0,
     *       or an idle empty gun that still has reserve): the out-of-ammo bar
     *       {@link #emptyMagazineBarDamage(ItemStack)} = max-1, i.e. the bar
     *       completely empty/red (the "-1 durability" effect). A reload that
     *       has reached its completion time but has not been settled yet is
     *       excluded: see {@link #reloadSettlementPending}.</li>
     *   <li>A firearm with rounds in the magazine and an active shot cooldown:
     *       the shot-cooldown fill bar from {@link WeaponCooldownRules}, 0
     *       (empty) right after the shot and filling to 1 as the next shot
     *       becomes legal.</li>
     *   <li>Everything else (melee Knife/Puncher, ready firearm, materials
     *       without durability): 0, the bar hidden.</li>
     * </ul>
     */
    public static int weaponBarDamage(final WeaponType type, final WeaponState state,
                                      final long now, final ItemStack item) {
        return weaponBarDamage(type, state, now, item,
                type == null ? 0L : type.getFireIntervalMillis());
    }

    /**
     * Variant using the player's effective fire interval (Quick Fire
     * included), so the hotbar cooldown fill matches the real shot cadence.
     */
    public static int weaponBarDamage(final WeaponType type, final WeaponState state,
                                      final long now, final ItemStack item,
                                      final long intervalMillis) {
        if (type == null || state == null || item == null) {
            return 0;
        }
        if (state.isReloading(now)) {
            if (type.getReloadMillis() <= 0L) {
                return 0;
            }
            final long remaining = state.getReloadRemainingMillis(now);
            final double progress = 1.0 - Math.min(1.0,
                    Math.max(0.0, (double) remaining / (double) type.getReloadMillis()));
            return reloadBarDamage(item, progress);
        }
        if (type.isFirearm() && state.getAmmoInMagazine() <= 0
                && !reloadSettlementPending(state, now)) {
            return emptyMagazineBarDamage(item);
        }
        final long nextFireAt = state.getNextFireAtMillis();
        if (type.isFirearm() && state.getAmmoInMagazine() > 0
                && WeaponCooldownRules.isCoolingDown(now, nextFireAt)) {
            return WeaponCooldownRules.barDamage(item.getType().getMaxDurability(),
                    WeaponCooldownRules.progress(now, nextFireAt, intervalMillis));
        }
        return 0;
    }

    /**
     * Durability damage for the out-of-ammo bar: a firearm with an empty
     * magazine shows the bar completely empty -- damage {@code max-1}
     * (remaining durability 1), the same look the reload fill animation starts
     * from at progress 0 ("-1 durability" effect). Materials without a usable
     * durability bar ({@code max <= 1}) return 0 so they are never touched;
     * {@code null} also returns 0. Pure helper: only the item's material is
     * read, no state is modified. The firearm-only rule (melee Knife/Puncher
     * never get a bar) lives in {@link #weaponBarDamage}; this helper is just
     * the item-only max-1 mapping, mirroring
     * {@link #reloadBarDamage(ItemStack, double)} at progress 0.
     */
    public static int emptyMagazineBarDamage(final ItemStack item) {
        if (item == null) {
            return 0;
        }
        return reloadBarDamage(item, 0.0);
    }

    /**
     * True only for the short window in which an empty-magazine firearm's
     * reload has already reached its completion time but
     * {@link WeaponState#tick(long)} has not settled it yet. Settlement runs on
     * the 10-tick HUD task ({@code tickSession}) while
     * {@link #syncWeaponItems} runs every tick, so for a few ticks
     * {@link WeaponState#isReloading(long)} already reports {@code false}
     * while {@link WeaponState#getAmmoInMagazine()} still reads 0. Those ticks
     * must keep the bar hidden (damage 0) instead of flashing the out-of-ammo
     * max-1 bar just before the reloaded rounds arrive.
     *
     * <p>Uses pure queries only: with an empty magazine and positive reserve,
     * {@link WeaponState#canReload(long)} is {@code true} for a truly idle
     * weapon and {@code false} once a due reload is evaluated as settled
     * (settlement fills the magazine and/or spends the remaining reserve).</p>
     */
    private static boolean reloadSettlementPending(final WeaponState state, final long now) {
        return !state.isReloading(now)
                && state.getAmmoInMagazine() <= 0
                && state.getReserveAmmo() > 0
                && !state.canReload(now);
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
        if (session == null || cleaningUp || session.getPlayer(event.getPlayer().getUniqueId()) == null) {
            return;
        }
        // A slot change always ends a held trigger. The client sends a release
        // too, but clearing server-side makes sure a stale active item can
        // never keep the automatic-fire loop firing the old weapon.
        final Player player = event.getPlayer();
        final WeaponType activeType = weaponItems.weaponOf(player.getActiveItem());
        if (activeType != null && activeType.isFirearm()) {
            player.clearActiveItem();
        }
        Bukkit.getScheduler().runTask(plugin, this::updateHud);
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
        if (session == null || cleaningUp) {
            return;
        }
        final Player player = event.getPlayer();
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null || event.getHand() == EquipmentSlot.OFF_HAND) {
            return;
        }
        final Action action = event.getAction();
        final boolean rightClick = action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK;
        final boolean leftClick = action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK;
        if (!rightClick && !leftClick) {
            return;
        }
        plugin.getLogger().fine("[gun] interact " + player.getName() + " action=" + action
                + " hand=" + event.getHand() + " held=" + weaponItems.weaponOf(event.getItem()));
        if (session.getPhase() == GamePhase.COUNTDOWN) {
            handleCountdownInteract(event, player, gp, action);
            return;
        }
        if (session.getPhase() != GamePhase.RUNNING) {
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
            final ComponentDefinition aimedShop = floatingShopLookingAt(
                    player, FloatingShopInteractionRules.MAX_INTERACTION_REACH);
            if (aimedShop != null) {
                event.setCancelled(true);
                m4Runtime.useFloatingShop(player, aimedShop);
                return;
            }
            if (clicked != null) {
                final BlockPos pos = new BlockPos(clicked.getX(), clicked.getY(), clicked.getZ());
                final Optional<ComponentDefinition> component = activeMap.componentAt(pos);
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
                    m4Runtime.handleComponentClick(player, gp, component.get());
                    return;
                }
                // Area triggers: only components configured with radius > 0
                // match nearby blocks; exact-only machines (the Ultimate
                // Machine, the Lucky Chest and — now that the whole body is
                // marked — the Bumper Cars perk vending machine) stay
                // exact-block-only.
                final Optional<ComponentDefinition> nearby = activeMap.componentNear(pos);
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
                    m4Runtime.handleComponentClick(player, gp, nearby.get());
                    return;
                }
                final Optional<DoorDefinition> door = doorForInteraction(pos);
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
            final SkillType skill = skillItems.skillOf(event.getItem());
            if (skill != null) {
                event.setCancelled(true);
                handleSkillUse(player, gp, skill);
                return;
            }
            final WeaponType held = weaponItems.weaponOf(event.getItem());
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
        final WeaponType held = weaponItems.weaponOf(event.getItem());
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
        final WeaponType held = weaponItems.weaponOf(item);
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
        if (session == null) {
            return false;
        }
        return session.getPhase() == GamePhase.RUNNING
                || (session.getPhase() == GamePhase.COUNTDOWN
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
        final boolean refusal = !session.isDoorOpen(door.id()) && gp.getGold() < door.cost();
        if (!refusal) {
            handleDoorClick(player, gp, door);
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
        handleDoorClick(player, gp, door);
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
    protected void handleFire(final Player player, final GamePlayer gp, final WeaponType type) {
        handleFire(player, gp, type, System.currentTimeMillis());
    }

    /**
     * Fire attempt with an explicit timestamp. Immediate clicks pass
     * {@code System.currentTimeMillis()}; held auto-fire passes its logical
     * cooldown timestamp so the cadence does not drift to the next server
     * tick (see {@link HeldFireCadence}).
     */
    protected void handleFire(final Player player, final GamePlayer gp, final WeaponType type,
                            final long now) {
        if (session == null || !weaponUsableNow(type) || gp.isDowned()) {
            return;
        }
        final WeaponState state = gp.getWeapon(type);
        if (state == null || !type.isFirearm()) {
            return;
        }
        // A multi-round burst owns the trigger until its last projectile is
        // delivered (one round every 2 ticks). A manual click inside that
        // window must not consume another magazine round or replay the muzzle
        // flash / shot sound / cooldown for a shot that MultiHitscanBehavior
        // will refuse because the burst is already active.
        if (activeBursts.contains(player.getUniqueId())) {
            return;
        }
        final long interval = gp.getFireIntervalMillis(type);
        final WeaponState.FireResult result = state.tryFire(now, interval);
        // Diagnostic for gun-swap / per-weapon cooldown reports (FINE, off by
        // default — 2026-12-20 log-noise cleanup): one line per trigger attempt
        // showing which gun was asked to fire and whether its OWN cooldown
        // accepted it.
        plugin.getLogger().fine("[gun] fire " + player.getName() + " " + type.getId()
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

    /**
     * Chat line shown when the player tries to fire with an empty magazine and
     * no reserve ammo (2026-12-20 screenshot ③):
     * {@code This weapon is out of ammo! You can refill ammo at the place that
     * you purchased the weapon, with the Max Ammo Power Up, or at the Refill
     * Ammo wall shop.}
     * Red sentence, with "Max Ammo" and "Power Up" highlighted in bold blue.
     * Sent through chat, never the actionbar, and throttled per player.
     */
    static Component outOfAmmoMessage() {
        return outOfAmmoMessage(TextLang.EN);
    }

    /** task-49: localised out-of-ammo chat hint with the same colour breakdown as EN. */
    static Component outOfAmmoMessage(final String lang) {
        final GameFeedbackText.OutOfAmmoParts parts = GameFeedbackText.outOfAmmoParts(lang);
        final Component message = Component.text(parts.prefix(), NamedTextColor.RED)
                .append(Component.text(parts.maxAmmo(), NamedTextColor.BLUE, TextDecoration.BOLD));
        final Component spaced = TextLang.isChinese(lang)
                ? message.append(Component.text(parts.powerUp(), NamedTextColor.BLUE, TextDecoration.BOLD))
                : message.append(Component.text(" "))
                        .append(Component.text(parts.powerUp(), NamedTextColor.BLUE, TextDecoration.BOLD));
        return spaced
                .append(Component.text(parts.middle(), NamedTextColor.RED))
                .append(Component.text(parts.wallShop(), NamedTextColor.RED))
                .append(Component.text(parts.suffix(), NamedTextColor.RED));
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
    protected boolean maybeAutoReload(final Player player, final GamePlayer gp, final WeaponType type, final long now) {
        final WeaponState state = gp.getWeapon(type);
        if (state == null) {
            return false;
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
        plugin.getLogger().fine("[gun] auto-reload started for " + player.getName() + " " + type.getId()
                + " (magazine reached 0/" + type.getMagazineSize() + ", reserve=" + state.getReserveAmmo() + ")");
        // 2026-12-20 task-50: no transient "Reloading..." actionbar any more;
        // updateHud() below puts the persistent red bold RELOADING indicator
        // on screen while this gun stays held and reloading.
        // 2026-12-20 A-level capture: every gun's reload is one horse gallop at
        // volume 1.0 / pitch 0.4920635 (15/15 EXACT left-click captures).
        player.playSound(player.getLocation(), Sound.ENTITY_HORSE_GALLOP, 1.0f, reloadPitch(type));
        updateHud();
        return true;
    }

    protected void fireShot(final Player player, final GamePlayer gp, final WeaponType type,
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
        updateHud();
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
        if (gp.hasPerk(PerkType.FROZEN_BULLETS)) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                    (int) (CombatRules.FROZEN_BULLETS_DURATION_MILLIS / 50L), 1,
                    false, false, true));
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
        burnUntil.merge(target.getUniqueId(), deadline, Math::max);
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
    protected void sendHitGold(final Player player, final long gold, final boolean critical) {
        sendGoldChat(player, gold, critical);
    }

    protected void handleReload(final Player player, final GamePlayer gp, final WeaponType type) {
        if (session == null || !weaponUsableNow(type) || gp.isDowned()) {
            return;
        }
        final WeaponState state = gp.getWeapon(type);
        if (state == null || !type.isFirearm()) {
            return;
        }
        final long now = System.currentTimeMillis();
        plugin.getLogger().fine("[gun] manual reload requested for " + player.getName() + " " + type.getId()
                + " (mag=" + state.getAmmoInMagazine() + "/" + type.getMagazineSize()
                + ", reserve=" + state.getReserveAmmo() + ", reloading=" + state.isReloading(now) + ")");
        if (state.isReloading(now)) {
            feedback(player, TextLang.pick(LocalizedText.lang(player),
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
            feedback(player, TextLang.pick(LocalizedText.lang(player),
                    "No reserve ammo.", "没有备用弹药了。"), NamedTextColor.RED);
            return;
        }
        if (state.beginReload(now)) {
            // 2026-12-20 task-50: keep the reload-start gallop; the actionbar is
            // now the persistent red bold RELOADING refreshed by updateHud()
            // (no transient yellow "Reloading...").
            player.playSound(player.getLocation(), Sound.ENTITY_HORSE_GALLOP,
                    1.0f, reloadPitch(type));
            updateHud();
        }
    }

    /** Called at HIGHEST priority for entity melee hits. */
    public void handleEntityDamageByEntity(final EntityDamageByEntityEvent event) {
        if (session == null || cleaningUp) {
            return;
        }
        final Entity victim = event.getEntity();
        final Entity damager = event.getDamager();
        // Participants must never be able to hit each other (Knife/Puncher or
        // any other vanilla melee path). Cancel before the zombie-vs-zombie and
        // weapon-specific logic so friendly fire never reaches the health pool.
        if (victim instanceof Player victimPlayer && damager instanceof Player attacker
                && session.getPlayer(victimPlayer.getUniqueId()) != null
                && session.getPlayer(attacker.getUniqueId()) != null) {
            event.setCancelled(true);
            return;
        }
        // Session zombies must never hurt each other. This happened in the
        // 12:38 live run: a Skeleton's stray arrow provoked an Alien, and the
        // Alien killed the R1 Eye Hunter ("Eye Hunter was slain by Alien").
        // Cancel zombie-vs-zombie melee and zombie-owned projectile hits.
        if (zombies.containsKey(victim.getUniqueId()) && isZombieOrOwnedProjectile(damager)) {
            event.setCancelled(true);
            return;
        }
        if (!(damager instanceof Player player)) {
            return;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null) {
            return;
        }
        final boolean victimIsZombie = zombies.containsKey(event.getEntity().getUniqueId());
        final WeaponType held = weaponItems.weaponOf(player.getInventory().getItemInMainHand());
        if (!victimIsZombie) {
            return;
        }
        // Our hitscan pistol shot and the admin killzombies helper both call
        // LivingEntity#damage, which fires this same event. Let exactly that
        // internally requested hit through; only real left-click melee
        // attacks are subject to the Knife-only gate below.
        if (internalDamageVictims.remove(event.getEntity().getUniqueId())) {
            return;
        }
        if (gp.isDowned() || session.getPhase() != GamePhase.RUNNING) {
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
        final WeaponState state = gp.getWeapon(held);
        final WeaponState.FireResult result = state.tryFire(now, gp.getFireIntervalMillis(held));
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
                * session.getOutgoingDamageMultiplier(gp.getUuid());
        final double damage = withInstaKill(primary, scaledMeleeDamage, now);
        event.setDamage(damage);
        final TrackedZombie tracked = zombies.get(primary.getUniqueId());
        final String targetName = tracked == null ? primary.getName() : tracked.kind().displayName();
        final boolean lethal = primary.getHealth() <= damage;
        // 2026-12-19 Insta Kill: the primary melee target is settled by the
        // EntityDamageByEntityEvent itself (not damageZombieFromSession), so its
        // flat +50 kill reward is credited here when the boosted hit is lethal.
        // G-06 (2026-12-20): a Ghast / Giant / Boss is immune to Insta Kill, so
        // primaryInstaKill is false for it: no boost, no +50, and its normal
        // melee hit gold is paid through awardWeaponHitGoldFor (which returns 0
        // only for the zombies Insta Kill can one-shot).
        final boolean primaryInstaKill = isInstaKillActiveFor(primary, now);
        final long primaryGold = awardWeaponHitGoldFor(player, primary, held.getHitGold(), now);
        final long primaryKillGold = primaryInstaKill && lethal
                ? session.awardInstaKillKillGold(player.getUniqueId(), now) : 0L;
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

        // The Puncher: every swing can hit several zombies, but the wider
        // multi-target knockback has its own 5 s (base) / 3 s (upgraded)
        // cooldown. Its normal 0.5 s swing cooldown still applies to the
        // primary target.
        final boolean puncher = held.getShotBehavior() == ShotBehavior.PUNCHER;
        final boolean special = puncher
                && gp.tryUseSpecial(held.getFamily(), now, held.getSpecialCooldownMillis());
        if (special && held.getSpecialTargets() > 1) {
            final List<LivingEntity> extras = new ArrayList<>();
            for (final TrackedZombie candidate : zombies.values()) {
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
                if (targetsHit >= held.getSpecialTargets() || session == null
                        || session.getPhase() != GamePhase.RUNNING) {
                    break;
                }
                if (!other.isValid() || other.isDead() || other.getHealth() <= 0.0) {
                    continue;
                }
                final TrackedZombie otherTracked = zombies.get(other.getUniqueId());
                final String otherName = otherTracked == null ? other.getName() : otherTracked.kind().displayName();
                // Puncher splash goes through damageZombieFromSession, which
                // pays + announces the flat +50 Insta Kill kill reward itself.
                final boolean otherInstaKill = isInstaKillActiveFor(other, now);
                anyInstaKillHit |= otherInstaKill;
                final long gold = awardWeaponHitGoldFor(player, other, held.getHitGold(), now);
                // G-06: pass the UN-boosted melee damage; damageZombieFromSession
                // boosts per target via withInstaKill, so an immune splash target
                // (e.g. a Ghast/Giant/Boss next to the primary) never inherits
                // the primary's boosted lethal damage.
                damageZombieFromSession(other, player, baseMeleeDamage);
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
                applyKnockback(player, other, 0.85);
            }
        }
        if (special) {
            applyKnockback(player, primary, 0.85);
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
        if (session == null || cleaningUp) {
            return;
        }
        if (session.getPlayer(event.getPlayer().getUniqueId()) == null) {
            return;
        }
        if (weaponItems.weaponOf(event.getItem()) != null) {
            event.setCancelled(true);
        }
    }

    /**
     * Safety net for the silent consumable data component used by hold-to-fire.
     * Its 24-hour duration is never reached in normal play, but a tagged
     * firearm must never be eaten or shrink by one if some external plugin or
     * an extreme session somehow completes the use.
     */
    public void handlePlayerItemConsume(final PlayerItemConsumeEvent event) {
        if (weaponItems.weaponOf(event.getItem()) != null) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------- WeaponContext implementation

    @Override
    public GameSession session() {
        return session;
    }

    @Override
    public boolean isCleaningUp() {
        return cleaningUp;
    }

    @Override
    public World activeWorld() {
        return activeWorld;
    }

    @Override
    public Map<UUID, TrackedZombie> zombies() {
        return zombies;
    }

    @Override
    public WeaponItemFactory weaponItems() {
        return weaponItems;
    }

    @Override
    public boolean beginBurst(final UUID playerId) {
        return activeBursts.add(playerId);
    }

    @Override
    public void endBurst(final UUID playerId) {
        activeBursts.remove(playerId);
    }

    @Override
    public BukkitTask scheduleBurst(final Runnable task) {
        final BukkitTask scheduled = Bukkit.getScheduler().runTaskTimer(plugin, task,
                MULTI_SHOT_BURST_TICKS, MULTI_SHOT_BURST_TICKS);
        burstTasks.add(scheduled);
        return scheduled;
    }

    @Override
    public void cancelBurstTask(final BukkitTask task) {
        cancelTask(task);
        burstTasks.remove(task);
    }

    @Override
    public boolean instaKillActiveFor(final LivingEntity target, final long now) {
        return isInstaKillActiveFor(target, now);
    }

    @Override
    public long awardHitGold(final Player player, final LivingEntity target,
                             final long baseGold, final long now) {
        return awardWeaponHitGoldFor(player, target, baseGold, now);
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
        if (activeWorld != null && location != null) {
            activeWorld.playSound(location, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.55f, 1.35f);
        }
    }

}
