package io.github.zombiesaa.components;
import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.core.content.TeamService;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.ArmorTier;

import org.bukkit.plugin.Plugin;
import io.github.zombiesaa.platform.M4Host;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * M4 runtime adapter for the pure component state in {@link GameSession} and
 * {@link GamePlayer}. This class is the facade/listener only: it routes a
 * component click to the matching {@link MachineHandler} (one class per
 * machine type in this package) and forwards Bukkit events to the
 * {@link PowerUpService} and {@link ReviveService}.
 *
 * <p>All Bukkit side effects live in the component classes; prices, ownership,
 * sequential armor rules, cooldowns and power-up timers remain in the
 * dependency-free core. The bundled map's triggers are provisional
 * practice-hall fixtures ({@code confirmed:false}), not official AA machine
 * locations.</p>
 */
public final class M4Runtime implements Listener {
    final M4Host game;
    final Plugin plugin;
    final WeaponItemFactory weaponItems;
    final SkillItemFactory skillItems;

    private final Map<ComponentType, MachineHandler> handlers = new EnumMap<>(ComponentType.class);
    final TeamMachine teamMachine;
    final PerkVendingMachine perkVending;
    final PerkReplacementMenu perkReplacement;
    final PowerUpService powerUps;
    final ReviveService revives;
    final LuckyChestClaimService luckyClaims;

    /**
     * Per-player last floating-shop use timestamp (epoch ms). One physical
     * right-click can arrive through a block/air interact, a display-entity
     * interact, the armor-stand manipulate subtype, and/or both the shared
     * aim-cell ray and the entity hit. This 200 ms throttle collapses them
     * into one purchase so armor, ammo and weapon shops can never charge
     * twice (2026-12-23, generalizing the armor-only 2026-12-20 throttle).
     */
    private static final long FLOATING_SHOP_THROTTLE_MILLIS = 200L;
    private final Map<UUID, Long> lastFloatingShopAt = new HashMap<>();

    public M4Runtime(final M4Host game, final Plugin plugin,
                     final WeaponItemFactory weaponItems, final SkillItemFactory skillItems) {
        this.game = game;
        this.plugin = plugin;
        this.weaponItems = weaponItems;
        this.skillItems = skillItems;
        this.powerUps = new PowerUpService(this);
        this.revives = new ReviveService(this);
        this.luckyClaims = new LuckyChestClaimService(this);
        this.teamMachine = new TeamMachine(this);
        this.perkVending = new PerkVendingMachine(this);
        this.perkReplacement = new PerkReplacementMenu(this);
        handlers.put(ComponentType.POWER_SWITCH, new PowerSwitchMachine());
        handlers.put(ComponentType.ARMOR_SHOP, new ArmorShopMachine());
        handlers.put(ComponentType.PERK_MACHINE, new PerkMachine());
        handlers.put(ComponentType.PERK_VENDING, perkVending);
        handlers.put(ComponentType.LUCKY_CHEST, new LuckyChestMachine());
        handlers.put(ComponentType.TEAM_MACHINE, teamMachine);
        handlers.put(ComponentType.ULTIMATE_MACHINE, new UltimateMachine());
        handlers.put(ComponentType.AMMO_REFILL, new AmmoRefillMachine());
        handlers.put(ComponentType.WEAPON_SHOP, new WeaponShopMachine());
        // NOTE: do NOT register this listener here. Plugin.onEnable
        // registers it once; registering in both places made every
        // @EventHandler fire twice (2026-12-19 21:0x feedback: a picked-up
        // power-up printed its chat message twice).
        luckyClaims.sweepStaleMarkers();
        revives.sweepStaleMarkers();
        powerUps.sweepStaleMarkers();
    }

    /** Exposes the live PowerUpService for RNG inspection/admin controls (/zb debug & /zbgui). */
    public PowerUpService powerUps() {
        return powerUps;
    }

    // ------------------------------------------------------------------
    // Machine / switch routing
    // ------------------------------------------------------------------

    /** Handles a right-click on a configured M4 component trigger. */
    public void handleComponentClick(final Player player, final GamePlayer gp,
                                     final ComponentDefinition definition) {
        final GameSession session = game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING || gp.isDowned()
                || definition == null) {
            return;
        }
        final MachineHandler handler = handlers.get(definition.type());
        if (handler != null) {
            handler.handle(this, player, gp, session, definition);
        }
    }

    /** Opens the "replace a perk" picker for a paid vending/perk-machine purchase. */
    void openPaidPerkReplacementMenu(final Player player, final GamePlayer gp,
                                     final GameSession session, final PerkType newPerk,
                                     final ComponentDefinition returnDefinition,
                                     final MachineHandler returnHandler) {
        perkReplacement.openPaid(player, gp, session, newPerk, returnDefinition, returnHandler);
    }

    /**
     * Opens the same picker in free mode for the admin Quick Menu (no gold
     * charge); {@code onReturn} reopens the quick menu when replacing/cancelling.
     */
    public void openFreePerkReplacementMenu(final Player player, final GamePlayer gp,
                                            final PerkType newPerk, final Runnable onReturn) {
        perkReplacement.openFree(player, gp, newPerk, onReturn);
    }

    // ------------------------------------------------------------------
    // Event forwarding
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(final InventoryClickEvent event) {
        teamMachine.onInventoryClick(event);
        perkVending.onInventoryClick(event);
        perkReplacement.onInventoryClick(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(final InventoryDragEvent event) {
        teamMachine.onInventoryDrag(event);
        perkVending.onInventoryDrag(event);
        perkReplacement.onInventoryDrag(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(final InventoryCloseEvent event) {
        teamMachine.onInventoryClose(event);
        perkVending.onInventoryClose(event);
        perkReplacement.onInventoryClose(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPickupPowerUp(final EntityPickupItemEvent event) {
        powerUps.onPickupPowerUp(event);
    }

    /**
     * 2026-12-20 task-43: the Lucky Chest reward is now a floating drop Item,
     * so it must stay unpickable. Attempt-pickup fires before the vanilla
     * pickup; the service only cancels items it owns (tagged display ids).
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onLuckyItemPickup(final PlayerAttemptPickupItemEvent event) {
        luckyClaims.onItemPickup(event);
    }

    /** Prevent two Lucky Chest display items (or one and a loose drop) from merging. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onLuckyItemMerge(final ItemMergeEvent event) {
        luckyClaims.onItemMerge(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onArmorStandManipulate(final PlayerArmorStandManipulateEvent event) {
        // Lucky-chest claim first (it ignores ids it does not own), then the
        // armor shop, per the 2026-12-20 routing order.
        luckyClaims.onArmorStandManipulate(event);
        // 2026-12-20 user feedback: right-clicking the visible armor-shop mini
        // stand must buy the next tier. Cancel the manipulation so the
        // preview's clothes stay on the stand; the purchase path itself
        // re-checks RUNNING / downed inside handleComponentClick.
        final ComponentDefinition armorShop =
                game.armorShopForEntity(event.getRightClicked().getUniqueId());
        if (armorShop != null) {
            event.setCancelled(true);
            buyArmorFromStand(event.getPlayer(), armorShop, event.getHand());
            return;
        }
        // Machine / shop display armor stands are decoration only: their
        // clothes must not be removable (2026-12-19 19:2x feedback).
        if (game.isComponentDisplayEntity(event.getRightClicked().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteractEntity(final PlayerInteractEntityEvent event) {
        if (revives.onInteractCorpse(event.getPlayer(), event.getRightClicked())) {
            event.setCancelled(true);
            return;
        }
        luckyClaims.onInteractEntity(event);
        // Armor-stand right-clicks also arrive here (the manipulate event is a
        // PlayerInteractEntityEvent subtype), so cancel to stop the vanilla
        // stand editor from opening. The purchase is throttled in
        // buyArmorFromStand, so buying from both handlers still charges once.
        final ComponentDefinition armorShop =
                game.armorShopForEntity(event.getRightClicked().getUniqueId());
        if (armorShop != null) {
            event.setCancelled(true);
            buyArmorFromStand(event.getPlayer(), armorShop, event.getHand());
            return;
        }
        // Visible floating drop icon of an aim-cell shop (Ammo Refill / Rifle /
        // Shotgun): a right-click aimed directly at the icon produces an entity
        // interact, not a block/air interact. Route it through the same
        // throttled shop entry as the shared two-cell ray.
        final ComponentDefinition floatingShop =
                game.floatingShopForEntity(event.getRightClicked().getUniqueId());
        if (floatingShop != null) {
            event.setCancelled(true);
            if (event.getHand() == EquipmentSlot.HAND) {
                useFloatingShop(event.getPlayer(), floatingShop);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamageCorpse(final org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player attacker
                && revives.onInteractCorpse(attacker, event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDownedSpectatorTeleport(final org.bukkit.event.player.PlayerTeleportEvent event) {
        if (event.getCause() == org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.SPECTATE
                && revives.isDownedAnchored(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDownedStartSpectating(
            final com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent event) {
        if (revives.isDownedAnchored(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /**
     * Buys the next armor tier when {@code player} clicks an armor-shop mini
     * stand. Gated on the main hand; throttling is handled by the shared
     * floating-shop entry below.
     */
    private void buyArmorFromStand(final Player player, final ComponentDefinition armorShop,
                                   final EquipmentSlot hand) {
        if (player == null || armorShop == null || hand != EquipmentSlot.HAND) {
            return;
        }
        useFloatingShop(player, armorShop);
    }

    /**
     * Single throttled entry for the Armor Shop, Ammo Refill and both weapon
     * shops. Called by the shared look-ray gate, the visible mini-armor-stand
     * entity click, and a visible floating-icon entity click. The session,
     * phase and downed checks remain inside {@link #handleComponentClick}.
     */
    public void useFloatingShop(final Player player, final ComponentDefinition definition) {
        if (player == null || definition == null) {
            return;
        }
        final GameSession session = game.currentSession();
        final GamePlayer gp = session == null ? null : session.getPlayer(player.getUniqueId());
        if (session == null || gp == null || session.getPhase() != GamePhase.RUNNING || gp.isDowned()) {
            return;
        }
        final long now = System.currentTimeMillis();
        final Long last = lastFloatingShopAt.get(player.getUniqueId());
        if (last != null && now - last < FLOATING_SHOP_THROTTLE_MILLIS) {
            return;
        }
        lastFloatingShopAt.put(player.getUniqueId(), now);
        handleComponentClick(player, gp, definition);
    }

    // ------------------------------------------------------------------
    // Public hooks used by GameManager / DebugCommands
    // ------------------------------------------------------------------

    /**
     * Classic Hypixel "ding" for floating-item machine/shop purchases
     * (2026-12-20 user listening check: crisp note-block ding at pitch 2.0;
     * {@code 10_武器音效与特效/游戏事件音效考证.md} §3C "其它悬浮物品购买 =
     * BLOCK_NOTE_BLOCK_PLING pitch 2"). Covers Armor Shop, Weapon Shop
     * (buy + refill), Ammo Refill, Team Machine (Ammo / Revive / Wrath) and
     * the single-perk Perk Machine. The Ultimate Machine is intentionally not
     * covered: its success plays only the player level-up jingle (see
     * {@link UltimateMachine}). Volume 0.9 and the exact pitch are [remake]
     * values; volume is kept modest.
     *
     * <p>Perk Vending Machine (AA Bumper Cars, the all-perks menu) is the one
     * exception: it uses {@link #playVendingPurchaseSound(Player)} (firework
     * crackle) instead of this ding.</p>
     */
    static void playPurchaseSound(final Player player) {
        if (player == null) {
            return;
        }
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 2.0f);
    }

    /**
     * [remake] Perk Vending Machine purchase-success sound: the firework
     * crackle heard in the original (§3C of 游戏事件音效考证.md, 2026-12-19 user
     * listening check: "自动贩卖机买 perk = 烟花的劈里啪啦声"). The exact sound
     * IDs have no A-level evidence, so this is a reconstruction:
     *
     * <ul>
     *   <li>{@code ENTITY_FIREWORK_ROCKET_BLAST} (1.0 / 1.0) plays immediately
     *       as the purchase confirmation;</li>
     *   <li>{@code ENTITY_FIREWORK_ROCKET_TWINKLE} (0.9 / 1.0) follows 8 ticks
     *       (0.4 s) later, the way a glowstone-dusted firework's glitter crackle
     *       follows its burst (plain fireworks have no twinkle);</li>
     *   <li>{@code LAUNCH} is intentionally left out: the doc only says the
     *       original "may" include it, and a rocket lead-in would delay the
     *       purchase feedback.</li>
     * </ul>
     *
     * Only the buyer hears it (same audience as the purchase ding). The delayed
     * twinkle is skipped if the player has gone offline meanwhile.
     */
    void playVendingPurchaseSound(final Player player) {
        if (player == null) {
            return;
        }
        final Location at = player.getLocation();
        player.playSound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.0f, 1.0f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                player.playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.9f, 1.0f);
            }
        }, 8L);
    }

    /** Applies a power-up to the active session and performs its runtime side effects. */
    public boolean applyPowerUp(final Player source, final PowerUpType type, final String reason) {
        return powerUps.applyPowerUp(source, type, reason);
    }

    /** Admin command hook: /zombies debug powerup <player> <id>. */
    public boolean debugPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        return powerUps.debugPowerUp(sender, playerName, powerUpId);
    }

    /**
     * Called by the zombie layer when a tracked zombie dies. Power-up drops are
     * non-critical cosmetics: any runtime failure is logged and swallowed here
     * so it can never abort {@code ZombieManager.handleEntityDeath} (cube
     * split / worm spawn / round-clear / HUD update run after this hook).
     */
    public void onZombieKilled(final Location deathLocation, final double dropChance, final int lifetimeSeconds) {
        try {
            powerUps.onZombieKilled(deathLocation, dropChance, lifetimeSeconds);
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Power-up drop hook failed — ignored so the death event can finish", ex);
        }
    }

    /**
     * task-52 round-start hook: prepares the fixed-round power-up
     * designated-monster table for {@code round}. Called from
     * {@code ZombieManager.spawnRound} right after {@code session.beginRound}
     * succeeds and before any wave/zombie of the round spawns. Power-up drops
     * are non-critical cosmetics: failures are logged and swallowed.
     */
    public void onRoundStartedPowerUps(final int round, final int totalZombies) {
        try {
            powerUps.onRoundStarted(round, totalZombies);
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Power-up round-start schedule hook failed — ignored", ex);
        }
    }

    /**
     * task-52 spawn hook: counts one tracked zombie spawn in the round's
     * designated-monster power-up table. Called from
     * {@code ZombieManager.spawnZombieAt} on its successful path (after the
     * tracked registration). Failures are logged and swallowed.
     */
    public void onZombieSpawned(final UUID entityId, final int round) {
        try {
            powerUps.onZombieSpawned(entityId, round);
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Power-up spawn assignment hook failed — ignored", ex);
        }
    }

    /**
     * task-52 identity death hook: drops the fixed-round power-up assigned to
     * this tracked monster at its own death location (exactly once) and then
     * runs the preserved per-kill random roll. Called from
     * {@code ZombieManager.handleEntityDeath} with the dying entity's UUID.
     * The legacy location-only overload above remains for compatibility.
     */
    public void onZombieKilled(final UUID entityId, final Location deathLocation,
                               final double dropChance, final int lifetimeSeconds) {
        try {
            powerUps.onZombieKilled(entityId, deathLocation, dropChance, lifetimeSeconds);
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Power-up drop hook failed — ignored so the death event can finish", ex);
        }
    }

    /**
     * task-52 round-cleared cleanup: discards every still-undropped
     * designated-monster assignment of the round. Called from
     * {@code ZombieManager.onRoundCleared}. Returns the discarded types.
     */
    public List<PowerUpType> onRoundClearedPowerUps() {
        try {
            return powerUps.onRoundCleared();
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Power-up round-clear cleanup failed — ignored", ex);
            return List.of();
        }
    }

    /**
     * task-52 {@code clearZombies()} cleanup: forgets every pending
     * designation / bound carrier of the current round. Called from
     * {@code ZombieManager.clearZombies}.
     */
    public void onZombiesClearedPowerUps() {
        try {
            powerUps.onZombiesCleared();
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Power-up clearZombies cleanup failed — ignored", ex);
        }
    }

    /**
     * task-52 skip-round cleanup: discards the skipped round's power-up
     * assignments and resets the round tracker. Called at the start of
     * {@code ZombieManager.jumpToRound} (the path used by {@code /skipround}
     * and {@code /zombies skip}); the destination round's {@code spawnRound}
     * then prepares a fresh table via {@link #onRoundStartedPowerUps}.
     */
    public void onRoundSkippedPowerUps() {
        try {
            powerUps.onRoundSkipped();
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Power-up round-skip cleanup failed — ignored", ex);
        }
    }

    /** Drops a visible tagged power-up item; exposed for admin/testing hooks. */
    void spawnPowerUpDrop(final Location location, final PowerUpType type, final int lifetimeSeconds) {
        powerUps.spawnPowerUpDrop(location, type, lifetimeSeconds);
    }

    /** Places a pending power-up drop at the player, for deterministic admin testing. */
    boolean spawnDebugPowerUpDrop(final Player player, final PowerUpType type, final int lifetimeSeconds) {
        return powerUps.spawnDebugPowerUpDrop(player, type, lifetimeSeconds);
    }

    public int pendingPowerUpDrops() {
        return powerUps.pendingPowerUpDrops();
    }

    /** Admin hook: /zombies debug drop <player> <powerUpId> places a pickup drop at the player. */
    public boolean debugDrop(final CommandSender sender, final String playerName, final String powerUpId) {
        return powerUps.debugDrop(sender, playerName, powerUpId);
    }

    /** Whether a dropped item carries the power-up PDC tag. */
    public boolean isPowerUpItem(final org.bukkit.entity.Item item) {
        return powerUps.isPowerUpItem(item);
    }

    /**
     * Admin command hook: trigger a configured component as if {@code player}
     * right-clicked it. For the Team Machine the optional {@code option} is
     * {@code ammo_supply}, {@code full_revive} or {@code dragons_wrath}.
     */
    public boolean debugMachine(final CommandSender sender, final String playerName,
                                final String componentId, final String option) {
        final GameSession session = game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, lang -> Component.text(TextLang.pick(lang,
                    "No RUNNING game to trigger a component in.",
                    "当前没有进行中的对局，无法触发组件。"), NamedTextColor.RED));
            return false;
        }
        final Player target = Bukkit.getPlayerExact(playerName);
        final GamePlayer gp = target == null ? null : session.getPlayer(target.getUniqueId());
        if (target == null || gp == null) {
            send(sender, lang -> Component.text(TextLang.fmt(lang,
                    "Not a player in the active game: {0}",
                    "{0} 不是当前对局中的玩家。", playerName), NamedTextColor.RED));
            return false;
        }
        final MapDefinition map = game.currentMap();
        final ComponentDefinition definition = map == null ? null
                : map.component(componentId).orElse(null);
        if (definition == null) {
            send(sender, lang -> Component.text(TextLang.fmt(lang,
                    "Unknown component id: {0}.",
                    "未知组件 id：{0}。", componentId), NamedTextColor.RED));
            return false;
        }
        if (definition.type() != ComponentType.TEAM_MACHINE) {
            handleComponentClick(target, gp, definition);
            send(sender, lang -> Component.text(TextLang.fmt(lang,
                    "Triggered component {0} for {1}.",
                    "已为 {1} 触发组件 {0}。", definition.id(), target.getName()),
                    NamedTextColor.GREEN));
            return true;
        }
        final TeamService service = TeamService.byId(option == null ? null
                : option.trim().toLowerCase(java.util.Locale.ROOT));
        if (service == null) {
            send(sender, lang -> Component.text(TextLang.pick(lang,
                    "Team Machine needs an option: ammo_supply | full_revive | dragons_wrath.",
                    "团队机器需要指定选项：ammo_supply | full_revive | dragons_wrath。"),
                    NamedTextColor.RED));
            return false;
        }
        teamMachine.debugUseService(target, gp, session, definition, service);
        send(sender, lang -> Component.text(TextLang.fmt(lang,
                "Triggered Team Machine {0} for {1}.",
                "已为 {1} 触发团队机器服务 {0}。", service.getId(), target.getName()),
                NamedTextColor.GREEN));
        return true;
    }

    /** Called once per HUD tick while a session exists. */
    public void tick(final long now) {
        luckyClaims.tick(now);
        powerUps.tick(now);
    }

    /** Called when the runtime marks a participant downed (no attributed killer: "Unknown"). */
    public void onDown(final Player player, final GamePlayer gp) {
        onDown(player, gp, "Unknown");
    }

    /**
     * Called when the runtime marks a participant downed. {@code killerName} is
     * the display name used in the original knocked-down chat line
     * ({@code <player> was knocked down by <killer> in <Area>!}); it is passed
     * through to {@link ReviveService#onDown(Player, GamePlayer, String)}.
     */
    public void onDown(final Player player, final GamePlayer gp, final String killerName) {
        luckyClaims.onPlayerDown(player.getUniqueId());
        revives.onDown(player, gp, killerName);
    }

    /**
     * Next-round resurrection: brings every still-downed / DEAD participant
     * back at {@code spawn} (full health, ADVENTURE, armor, corpse removed).
     *
     * @return how many participants were brought back
     */
    public int reviveAtRoundStart(final Location spawn) {
        return revives.reviveAtRoundStart(spawn);
    }

    /**
     * Debug/admin force revive: clears the player's QUIT/DOWNED/DEAD state and
     * restores them through the normal revive body path. Used by
     * {@code /zombies debug revive} so a dead tester can self-revive.
     */
    public boolean debugRevive(final org.bukkit.entity.Player player, final GamePlayer gp) {
        if (player == null || gp == null || !gp.forceRevive()) {
            return false;
        }
        revives.reviveRuntime(player, gp, game.activeSpawn());
        game.refreshHud();
        return true;
    }

    void sweepStaleMarkers() {
        luckyClaims.sweepStaleMarkers();
        revives.sweepStaleMarkers();
        powerUps.sweepStaleMarkers();
    }

    /** Called on quit: cancel pending revives, remove target marker, close menu. */
    public void onPlayerQuit(final UUID playerId) {
        lastFloatingShopAt.remove(playerId);
        luckyClaims.onPlayerQuit(playerId);
        teamMachine.onPlayerQuit(playerId);
        perkVending.onPlayerQuit(playerId);
        perkReplacement.onPlayerQuit(playerId);
        revives.onPlayerQuit(playerId);
    }

    /** Cancels every M4 task, marker, drop and open menu when a session ends. */
    public void onSessionEnd() {
        lastFloatingShopAt.clear();
        luckyClaims.onSessionEnd();
        teamMachine.onSessionEnd();
        perkVending.onSessionEnd();
        perkReplacement.onSessionEnd();
        powerUps.onSessionEnd();
        revives.onSessionEnd();
    }

    // ------------------------------------------------------------------
    // Shared helpers for the machine handlers / services
    // ------------------------------------------------------------------

    Location triggerCenter(final ComponentDefinition definition) {
        final World world = game.activeWorld();
        if (world == null) {
            return null;
        }
        return new Location(world, definition.trigger().x() + 0.5,
                definition.trigger().y() + 0.5, definition.trigger().z() + 0.5);
    }

    // ------------------------------------------------------------------
    // Armor and perk visual application
    // ------------------------------------------------------------------

    /**
     * Re-applies the unbreakable armor pieces for {@code gp.getArmorTier()} to
     * the player's armor slots (no-op when no tier was bought). Public so
     * {@code GameManager}'s /rejoin and /forcejoin restore paths reuse the
     * exact same piece mapping as the Armor Shop and ReviveService.
     */
    public void applyArmor(final Player player, final GamePlayer gp) {
        final ArmorTier tier = gp.getArmorTier();
        if (tier == null) {
            return;
        }
        final int order = tier.getOrder();
        player.getInventory().setHelmet(armorPiece(switch (order) {
            case 1 -> Material.LEATHER_HELMET;
            case 2 -> Material.GOLDEN_HELMET;
            case 3, 4 -> Material.IRON_HELMET;
            default -> Material.DIAMOND_HELMET;
        }));
        player.getInventory().setChestplate(armorPiece(switch (order) {
            case 1 -> Material.LEATHER_CHESTPLATE;
            case 2 -> Material.GOLDEN_CHESTPLATE;
            case 3, 4, 5, 6 -> Material.IRON_CHESTPLATE;
            default -> Material.DIAMOND_CHESTPLATE;
        }));
        player.getInventory().setLeggings(armorPiece(switch (order) {
            case 1 -> Material.LEATHER_LEGGINGS;
            case 2 -> Material.GOLDEN_LEGGINGS;
            case 3, 4, 5 -> Material.IRON_LEGGINGS;
            default -> Material.DIAMOND_LEGGINGS;
        }));
        player.getInventory().setBoots(armorPiece(switch (order) {
            case 1 -> Material.LEATHER_BOOTS;
            case 2 -> Material.GOLDEN_BOOTS;
            case 3 -> Material.IRON_BOOTS;
            default -> Material.DIAMOND_BOOTS;
        }));
    }

    private static ItemStack armorPiece(final Material material) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setUnbreakable(true);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    // ------------------------------------------------------------------
    // Small helpers
    // ------------------------------------------------------------------

    static void message(final Player player, final String text, final NamedTextColor color) {
        if (player != null && player.isOnline()) {
            player.sendMessage(Component.text(text, color));
        }
    }

    /** task-49: per-player localised chat line; {@code line} is rendered for the player's own language. */
    static void message(final Player player, final LocalizedText.LocalizedLine line) {
        LocalizedText.send(player, line);
    }

    static void send(final CommandSender sender, final String text, final NamedTextColor color) {
        if (sender != null) {
            sender.sendMessage(Component.text(text, color));
        }
    }

    /** task-49: localised sender feedback (players use their locale, console English). */
    static void send(final CommandSender sender, final LocalizedText.LocalizedLine line) {
        LocalizedText.send(sender, line);
    }

    static void broadcast(final GameSession session, final String text, final NamedTextColor color) {
        if (session == null) {
            return;
        }
        for (final GamePlayer gp : session.getPlayers()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online != null && online.isOnline()) {
                online.sendMessage(Component.text(text, color));
            }
        }
    }

    /**
     * task-49: team broadcast in each online participant's own language; the
     * renderer is invoked once per online participant.
     */
    static void broadcast(final GameSession session, final LocalizedText.LocalizedLine line) {
        if (session == null || line == null) {
            return;
        }
        for (final GamePlayer gp : session.getPlayers()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online != null && online.isOnline()) {
                LocalizedText.send(online, line);
            }
        }
    }
}
