package io.github.zombiesaa.lobby;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.game.GameManager;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Lobby (main world) comfort/permissions for players who are NOT in an active
 * game session:
 * <ul>
 *   <li>permanent Saturation effect (plus food/saturation kept full);</li>
 *   <li>permanent Speed I;</li>
 *   <li>permanent invulnerability (setInvulnerable + damage cancel);</li>
 *   <li>flight permission (allowFlight; double-tap space to fly).</li>
 * </ul>
 *
 * <p>All four are strictly limited to the lobby world. Starting a game or
 * changing to another world strips them immediately via
 * {@link PlayerChangedWorldEvent}; {@link GameManager#preparePlayer} also
 * explicitly clears invulnerability/flight so lobby protection can never leak
 * into a game session. A 1-second task re-applies the buffs to make them
 * "permanent" against milk, death/respawn, /effect clear, etc.</p>
 */
public final class LobbyManager implements Listener {
    private static final long REFRESH_PERIOD_TICKS = 20L;
    private static final float FULL_SATURATION = 20.0f;

    private final ZombiesAAPlugin plugin;
    private final WorldManager worldManager;
    private final GameManager gameManager;
    private final Set<UUID> buffed = new HashSet<>();
    private BukkitTask refreshTask;

    public LobbyManager(final ZombiesAAPlugin plugin, final WorldManager worldManager,
                        final GameManager gameManager) {
        this.plugin = plugin;
        this.worldManager = worldManager;
        this.gameManager = gameManager;
    }

    public void enable() {
        cancelTask();
        refreshTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refreshAll, 1L, REFRESH_PERIOD_TICKS);
        for (final Player player : Bukkit.getOnlinePlayers()) {
            update(player);
        }
    }

    public void disable() {
        cancelTask();
        for (final UUID id : List.copyOf(buffed)) {
            final Player player = Bukkit.getPlayer(id);
            if (player != null && player.isOnline()) {
                clearBuffs(player);
            }
        }
        buffed.clear();
    }

    /** True if the player is in the configured lobby world and is not part of the current game. */
    public boolean isLobbyEligible(final Player player) {
        if (player == null || !player.isOnline() || player.isDead()) {
            return false;
        }
        final World lobbyWorld = lobbyWorld();
        if (lobbyWorld == null || !player.getWorld().equals(lobbyWorld)) {
            return false;
        }
        return !gameManager.isParticipant(player.getUniqueId());
    }

    private World lobbyWorld() {
        final Location spawn = worldManager.getSpawn("lobby");
        if (spawn != null && spawn.getWorld() != null) {
            return spawn.getWorld();
        }
        final List<World> worlds = Bukkit.getWorlds();
        return worlds.isEmpty() ? null : worlds.get(0);
    }

    private void refreshAll() {
        for (final Player player : Bukkit.getOnlinePlayers()) {
            update(player);
        }
        buffed.removeIf(id -> Bukkit.getPlayer(id) == null || !Bukkit.getPlayer(id).isOnline());
    }

    private void update(final Player player) {
        if (isLobbyEligible(player)) {
            applyBuffs(player);
            buffed.add(player.getUniqueId());
        } else if (buffed.remove(player.getUniqueId())) {
            clearBuffs(player);
        }
    }

    private void applyBuffs(final Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.SATURATION,
                PotionEffect.INFINITE_DURATION, 0, false, false, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,
                PotionEffect.INFINITE_DURATION, 0, false, false, true));
        player.setFoodLevel(20);
        player.setSaturation(FULL_SATURATION);
        player.setInvulnerable(true);
        player.setAllowFlight(true);
        if (player.getFireTicks() > 0) {
            player.setFireTicks(0);
        }
    }

    /**
     * Removes the lobby-only buffs/permissions. Flight is only revoked for
     * non-creative/non-spectator modes so creative building and spectator mode
     * are not broken when leaving the lobby.
     */
    public void clearBuffs(final Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        player.removePotionEffect(PotionEffectType.SATURATION);
        player.removePotionEffect(PotionEffectType.SPEED);
        player.setInvulnerable(false);
        if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
            player.setAllowFlight(false);
            player.setFlying(false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(final PlayerJoinEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> update(event.getPlayer()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(final PlayerRespawnEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> update(event.getPlayer()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangedWorld(final PlayerChangedWorldEvent event) {
        update(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(final PlayerQuitEvent event) {
        buffed.remove(event.getPlayer().getUniqueId());
    }

    /** Lobby players are invulnerable even if something bypasses setInvulnerable. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityDamage(final EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && isLobbyEligible(player)) {
            event.setCancelled(true);
        }
    }

    private void cancelTask() {
        if (refreshTask != null) {
            try {
                refreshTask.cancel();
            } catch (final RuntimeException ignored) {
                // already cancelled
            }
            refreshTask = null;
        }
    }
}
