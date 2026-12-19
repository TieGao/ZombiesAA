package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.WindowDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Power-ups: applying the six AA team effects, the per-kill glowing drop
 * (NETHER_STAR item with a PDC tag), pickup handling, timed expiry and debug
 * hooks. Only one unclaimed drop is kept at a time; Bonus Gold is not offered
 * after it has been used or after round 15. Drops near a window are moved to
 * that window's repair strip so they stay reachable.
 */
public final class PowerUpService {
    /** Vanilla item entity despawn age; a drop's starting age is set from the configured lifetime. */
    private static final int VANILLA_ITEM_DESPAWN_TICKS = 6_000;

    private final M4Runtime host;
    private final NamespacedKey powerUpKey;
    private final Map<UUID, PowerUpType> powerUpDrops = new HashMap<>();

    PowerUpService(final M4Runtime host) {
        this.host = host;
        this.powerUpKey = new NamespacedKey(host.plugin, "m4_power_up");
    }

    // ------------------------------------------------------------------
    // Applying a power-up
    // ------------------------------------------------------------------

    /** Applies a power-up to the active session and performs its runtime side effects. */
    public boolean applyPowerUp(final Player source, final PowerUpType type, final String reason) {
        final GameSession session = host.game.currentSession();
        if (session == null) {
            return false;
        }
        final long now = System.currentTimeMillis();
        final GameSession.PowerUpResult result = session.activatePowerUp(type, now);
        switch (result.outcome()) {
            case ACTIVATED -> {
                if (type == PowerUpType.CARPENTER) {
                    host.game.restoreAllBrokenWindows();
                }
                final String text = switch (type) {
                    case INSTA_KILL -> "Insta Kill activated for 10s!";
                    case MAX_AMMO -> "Max Ammo! All guns are refilled.";
                    case DOUBLE_GOLD -> "Double Gold activated for 30s!";
                    case SHOPPING_SPREE -> "Shopping Spree! Lucky Chest costs 100 G for 20s!";
                    case CARPENTER -> "Carpenter! All windows repaired and +200 G to everyone.";
                    case BONUS_GOLD -> "Bonus Gold! +500 G to everyone.";
                };
                M4Runtime.broadcast(session, text + (reason == null || reason.isBlank() ? "" : " [" + reason + "]"),
                        type == PowerUpType.INSTA_KILL || type == PowerUpType.DOUBLE_GOLD
                                ? NamedTextColor.RED : NamedTextColor.GOLD);
                if (source != null) {
                    source.playSound(source.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
                }
                host.game.refreshHud();
                return true;
            }
            case ALREADY_USED -> {
                if (source != null) {
                    M4Runtime.message(source, "Bonus Gold has already been used this game.", NamedTextColor.YELLOW);
                }
                return false;
            }
            case NOT_RUNNING -> {
                if (source != null) {
                    M4Runtime.message(source, "The game is not running.", NamedTextColor.RED);
                }
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    /** Admin command hook: /zombies debug powerup <player> <id>. */
    public boolean debugPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            M4Runtime.send(sender, "No RUNNING game to apply a power-up to.", NamedTextColor.RED);
            return false;
        }
        final PowerUpType type = PowerUpType.byId(powerUpId == null ? null
                : powerUpId.trim().toLowerCase(Locale.ROOT));
        if (type == null) {
            M4Runtime.send(sender, "Unknown power-up '" + powerUpId + "'. Known: insta_kill, max_ammo, "
                    + "double_gold, shopping_spree, carpenter, bonus_gold.", NamedTextColor.RED);
            return false;
        }
        final Player target = Bukkit.getPlayerExact(playerName);
        final GamePlayer gp = target == null ? null : session.getPlayer(target.getUniqueId());
        if (target == null || gp == null) {
            M4Runtime.send(sender, "Not a player in the active game: " + playerName, NamedTextColor.RED);
            return false;
        }
        final boolean applied = applyPowerUp(target, type, "admin test");
        M4Runtime.send(sender, (applied ? "Applied " : "Could not apply ") + type.getId()
                + " to " + target.getName() + ".", applied ? NamedTextColor.GREEN : NamedTextColor.YELLOW);
        return applied;
    }

    // ------------------------------------------------------------------
    // Drops (zombie kills -> glowing drop -> pickup by a player)
    // ------------------------------------------------------------------

    /**
     * Called when a tracked zombie dies. With {@code dropChance} (0..1) a
     * single random AA power-up item is dropped at the death spot.
     */
    public void onZombieKilled(final Location deathLocation, final double dropChance, final int lifetimeSeconds) {
        final GameSession session = host.game.currentSession();
        prunePowerUpDrops();
        if (session == null || session.getPhase() != GamePhase.RUNNING || deathLocation == null
                || deathLocation.getWorld() == null || dropChance <= 0.0 || !powerUpDrops.isEmpty()) {
            return;
        }
        if (ThreadLocalRandom.current().nextDouble() >= Math.min(1.0, dropChance)) {
            return;
        }
        final List<PowerUpType> candidates = new ArrayList<>();
        for (final PowerUpType type : PowerUpType.values()) {
            if (type == PowerUpType.BONUS_GOLD
                    && (session.hasUsedBonusGold() || session.getRound() > 15)) {
                continue;
            }
            candidates.add(type);
        }
        if (candidates.isEmpty()) {
            return;
        }
        final PowerUpType chosen = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        spawnPowerUpDrop(deathLocation, chosen, lifetimeSeconds);
    }

    /** Drops a visible tagged power-up item; exposed for admin/testing hooks. */
    void spawnPowerUpDrop(final Location location, final PowerUpType type, final int lifetimeSeconds) {
        if (location == null || location.getWorld() == null || type == null) {
            return;
        }
        final Location dropLoc = relocateDropOutOfWindow(location);
        final ItemStack stack = new ItemStack(Material.NETHER_STAR);
        final ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.displayName(Component.text(type.getDisplayName() + " Power-up", NamedTextColor.LIGHT_PURPLE));
        meta.lore(List.of(
                Component.text(type.isTimed()
                        ? "Team effect for " + (type.getDurationMillis() / 1000L) + "s"
                        : "Instant team effect", NamedTextColor.GRAY),
                Component.text("Pick up to activate", NamedTextColor.YELLOW)));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(powerUpKey, PersistentDataType.STRING, type.getId());
        stack.setItemMeta(meta);
        final Item dropped;
        try {
            dropped = dropLoc.getWorld().dropItemNaturally(dropLoc, stack);
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().warning("Could not drop " + type.getId() + " power-up: " + ex);
            return;
        }
        dropped.setPickupDelay(10);
        dropped.setTicksLived(Math.max(1, VANILLA_ITEM_DESPAWN_TICKS
                - Math.max(1, lifetimeSeconds) * 20));
        dropped.customName(Component.text(type.getDisplayName() + " Power-up", NamedTextColor.LIGHT_PURPLE));
        dropped.setCustomNameVisible(true);
        dropped.getPersistentDataContainer().set(powerUpKey, PersistentDataType.STRING, type.getId());
        powerUpDrops.put(dropped.getUniqueId(), type);
        dropLoc.getWorld().playSound(dropLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
    }

    /**
     * If a power-up would drop inside/next to a window (unreachable), move it to
     * the window's 3-wide wool-carpet repair strip so players can pick it up
     * (matches the original game, where drops fly out between the carpet).
     */
    private Location relocateDropOutOfWindow(final Location loc) {
        final MapDefinition map = host.game.currentMap();
        if (map == null || loc.getWorld() == null) {
            return loc;
        }
        WindowDefinition best = null;
        double bestD = 3.5 * 3.5;
        for (final WindowDefinition window : map.windows()) {
            final BlockPos t = window.trigger();
            final double dx = loc.getX() - t.centerX();
            final double dz = loc.getZ() - t.centerZ();
            final double d = dx * dx + dz * dz;
            if (d <= bestD) {
                bestD = d;
                best = window;
            }
        }
        if (best == null) {
            return loc;
        }
        final BlockPos t = best.trigger();
        return new Location(loc.getWorld(), t.centerX(), t.y() + 0.5, t.centerZ());
    }

    /** Places a pending power-up drop at the player, for deterministic admin testing. */
    boolean spawnDebugPowerUpDrop(final Player player, final PowerUpType type, final int lifetimeSeconds) {
        if (player == null || type == null || host.game.currentSession() == null) {
            return false;
        }
        spawnPowerUpDrop(player.getLocation().clone().add(0.0, 0.2, 0.0), type, lifetimeSeconds);
        return true;
    }

    public int pendingPowerUpDrops() {
        prunePowerUpDrops();
        return powerUpDrops.size();
    }

    /** Drops can despawn naturally or be removed externally; forget invalid UUIDs. */
    private void prunePowerUpDrops() {
        final World world = host.game.activeWorld();
        if (world == null) {
            powerUpDrops.clear();
            return;
        }
        final Set<UUID> loaded = new HashSet<>();
        for (final Item item : world.getEntitiesByClass(Item.class)) {
            if (item.isValid() && isPowerUpStack(item.getItemStack())) {
                loaded.add(item.getUniqueId());
            }
        }
        powerUpDrops.keySet().retainAll(loaded);
    }

    /** Admin hook: /zombies debug drop <player> <powerUpId> places a pickup drop at the player. */
    public boolean debugDrop(final CommandSender sender, final String playerName, final String powerUpId) {
        final GameSession session = host.game.currentSession();
        final Player target = Bukkit.getPlayerExact(playerName);
        final GamePlayer gp = session == null || target == null ? null
                : session.getPlayer(target.getUniqueId());
        if (session == null || session.getPhase() != GamePhase.RUNNING || target == null || gp == null) {
            M4Runtime.send(sender, "Not a player in a RUNNING game: " + playerName, NamedTextColor.RED);
            return false;
        }
        final PowerUpType type = PowerUpType.byId(powerUpId == null ? null
                : powerUpId.trim().toLowerCase(Locale.ROOT));
        if (type == null) {
            M4Runtime.send(sender, "Unknown power-up '" + powerUpId + "'.", NamedTextColor.RED);
            return false;
        }
        if (type == PowerUpType.BONUS_GOLD && (session.hasUsedBonusGold() || session.getRound() > 15)) {
            M4Runtime.send(sender, "Bonus Gold is not available now (used or round > 15).", NamedTextColor.YELLOW);
            return false;
        }
        spawnPowerUpDrop(target.getLocation().clone().add(0.0, 0.2, 0.0), type, 30);
        M4Runtime.send(sender, "Dropped " + type.getId() + " power-up at " + target.getName()
                + " (pick it up to activate).", NamedTextColor.GREEN);
        return true;
    }

    void onPickupPowerUp(final EntityPickupItemEvent event) {
        final Item item = event.getItem();
        if (item == null || item.getItemStack().getItemMeta() == null) {
            return;
        }
        final String id = item.getItemStack().getItemMeta().getPersistentDataContainer()
                .get(powerUpKey, PersistentDataType.STRING);
        if (id == null) {
            return;
        }
        // Only session participants may claim it; other players/lobby visitors
        // and mobs must not consume or steal the drop.
        event.setCancelled(true);
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        final GameSession session = host.game.currentSession();
        final GamePlayer gp = session == null ? null : session.getPlayer(player.getUniqueId());
        if (session == null || session.getPhase() != GamePhase.RUNNING || gp == null || gp.isDowned()) {
            return;
        }
        final PowerUpType type = PowerUpType.byId(id);
        powerUpDrops.remove(item.getUniqueId());
        item.remove();
        if (type == null) {
            return;
        }
        applyPowerUp(player, type, "pickup");
    }

    private boolean isPowerUpStack(final ItemStack stack) {
        return stack != null && stack.getItemMeta() != null
                && stack.getItemMeta().getPersistentDataContainer().has(powerUpKey, PersistentDataType.STRING);
    }

    // ------------------------------------------------------------------
    // Tick / lifecycle
    // ------------------------------------------------------------------

    /** Called once per HUD tick while a session exists: expires timed power-ups. */
    public void tick(final long now) {
        final GameSession session = host.game.currentSession();
        if (session == null) {
            return;
        }
        final List<PowerUpType> expired = session.expirePowerUps(now);
        if (!expired.isEmpty()) {
            final StringBuilder names = new StringBuilder();
            for (final PowerUpType type : expired) {
                if (names.length() > 0) {
                    names.append(", ");
                }
                names.append(type.getDisplayName());
            }
            M4Runtime.broadcast(session, "Power-up ended: " + names + ".", NamedTextColor.GRAY);
            host.game.refreshHud();
        }
    }

    /** Removes tracked drops and any PDC-tagged power-up items left in loaded worlds. */
    void onSessionEnd() {
        for (final UUID itemId : new ArrayList<>(powerUpDrops.keySet())) {
            final org.bukkit.entity.Entity entity = Bukkit.getEntity(itemId);
            if (entity != null && entity.isValid()) {
                entity.remove();
            }
        }
        powerUpDrops.clear();
        // Also sweep by PDC, so an item that unloaded and lost its UUID
        // tracking entry cannot survive the session in a loaded chunk.
        for (final World world : Bukkit.getWorlds()) {
            for (final Item item : world.getEntitiesByClass(Item.class)) {
                if (isPowerUpStack(item.getItemStack())) {
                    item.remove();
                }
            }
        }
    }

    /** Startup/reload safety sweep for power-up items left in loaded worlds. */
    void sweepStaleMarkers() {
        for (final World world : Bukkit.getWorlds()) {
            for (final Item item : world.getEntitiesByClass(Item.class)) {
                if (isPowerUpStack(item.getItemStack())) {
                    item.remove();
                }
            }
        }
    }
}
