package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Teammate revive markers: a downed participant becomes a <b>lying corpse</b>
 * (2026-12-19 feedback "死了表现应该为横躺的尸体 还原它"). The corpse is a
 * vanilla {@link Mannequin} — the 26.2 player-model entity — spawned at the
 * death spot with the player's skin/profile, equipped with the player's armor
 * and set to {@link Pose#SLEEPING}, so it reads as a body lying on the ground.
 * A living teammate right-clicks the corpse to start a revive whose duration
 * comes from {@link GamePlayer#getReviveDurationMillis()} (1.5 s normally,
 * 0.3 s with Quick Revive). The reviver also gets the original post-revive
 * Speed II boost (2026-12-19: about 3–5 s). Also used by the Team Machine's
 * Full Revive service and by the startup stale-marker sweep.
 */
public final class ReviveService {
    /** Post-revive Speed II given to the reviver (original ~3-5 s; 4 s here). */
    private static final int REVIVE_SPEED_TICKS = 80;
    private static final int REVIVE_SPEED_AMPLIFIER = 1;
    private static final class PendingRevive {
        private final UUID target;
        private final UUID reviver;
        private final Location location;
        private BukkitTask task;

        private PendingRevive(final UUID target, final UUID reviver, final Location location) {
            this.target = target;
            this.reviver = reviver;
            this.location = location;
        }
    }

    private final M4Runtime host;
    private final NamespacedKey markerKey;
    private final Map<UUID, UUID> markerToDowned = new HashMap<>();
    private final Map<UUID, Mannequin> downedMarkers = new HashMap<>();
    private final Map<UUID, PendingRevive> pendingRevives = new HashMap<>();

    ReviveService(final M4Runtime host) {
        this.host = host;
        this.markerKey = new NamespacedKey(host.plugin, "m4_revive_marker");
    }

    /** Called when the runtime marks a participant downed. */
    public void onDown(final Player player, final GamePlayer gp) {
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        removeMarker(player.getUniqueId());
        final Mannequin corpse;
        try {
            corpse = player.getWorld().spawn(player.getLocation().clone(), Mannequin.class, m -> {
                m.setProfile(ResolvableProfile.resolvableProfile(player.getPlayerProfile()));
                m.setImmovable(true);
                m.setGravity(false);
                m.setInvulnerable(true);
                m.setSilent(true);
                m.setPersistent(true);
                m.setRemoveWhenFarAway(false);
                try {
                    m.setPose(Pose.SLEEPING);
                } catch (final RuntimeException ignored) {
                    // Older API without the sleeping pose on mannequins.
                }
                m.setDescription(Component.text(gp.getName() + " — RIGHT-CLICK to revive",
                        NamedTextColor.RED));
                final var equipment = m.getEquipment();
                if (equipment != null) {
                    final var inventory = player.getInventory();
                    equipment.setHelmet(copyOf(inventory.getHelmet()));
                    equipment.setChestplate(copyOf(inventory.getChestplate()));
                    equipment.setLeggings(copyOf(inventory.getLeggings()));
                    equipment.setBoots(copyOf(inventory.getBoots()));
                    equipment.setItemInMainHand(copyOf(inventory.getItemInMainHand()));
                    for (final EquipmentSlot slot : EquipmentSlot.values()) {
                        equipment.setDropChance(slot, 0.0f);
                    }
                }
            });
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().warning("Could not create revive corpse for " + player.getName()
                    + ": " + ex);
            return;
        }
        corpse.getPersistentDataContainer().set(markerKey, PersistentDataType.BYTE, (byte) 1);
        downedMarkers.put(player.getUniqueId(), corpse);
        markerToDowned.put(corpse.getUniqueId(), player.getUniqueId());
    }

    private static ItemStack copyOf(final ItemStack item) {
        return item == null ? new ItemStack(org.bukkit.Material.AIR) : item.clone();
    }

    /**
     * Removes revive markers left behind by a previous crash/restart. Normal
     * session end and quit already remove their own markers; this is only a
     * safety sweep over currently loaded worlds at enable/reload time.
     */
    void sweepStaleMarkers() {
        for (final World world : Bukkit.getWorlds()) {
            for (final org.bukkit.entity.Entity entity : world.getEntities()) {
                if (entity.getPersistentDataContainer().has(markerKey, PersistentDataType.BYTE)) {
                    entity.remove();
                }
            }
        }
    }

    void onArmorStandManipulate(final PlayerArmorStandManipulateEvent event) {
        final UUID targetId = markerToDowned.get(event.getRightClicked().getUniqueId());
        if (targetId == null) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND) {
            tryStartRevive(event.getPlayer(), targetId);
        }
    }

    void onInteractEntity(final PlayerInteractEntityEvent event) {
        // The armor-stand-specific event is handled above; avoid starting the
        // same revive twice when both events are delivered.
        if (event instanceof PlayerArmorStandManipulateEvent) {
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        final UUID targetId = markerToDowned.get(event.getRightClicked().getUniqueId());
        if (targetId == null) {
            return;
        }
        event.setCancelled(true);
        tryStartRevive(event.getPlayer(), targetId);
    }

    private void tryStartRevive(final Player reviver, final UUID targetId) {
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final GamePlayer reviverGp = session.getPlayer(reviver.getUniqueId());
        final GamePlayer targetGp = session.getPlayer(targetId);
        if (reviverGp == null || reviverGp.isDowned() || targetGp == null || !targetGp.isDowned()) {
            return;
        }
        if (pendingRevives.containsKey(targetId)) {
            return;
        }
        final Mannequin marker = downedMarkers.get(targetId);
        final Location location = marker != null && marker.isValid()
                ? marker.getLocation().clone() : null;
        if (location == null) {
            return;
        }
        final long duration = reviverGp.getReviveDurationMillis();
        final PendingRevive pending = new PendingRevive(targetId, reviver.getUniqueId(), location);
        pending.task = Bukkit.getScheduler().runTaskLater(host.plugin, () -> finishRevive(targetId),
                Math.max(1L, (duration + 49L) / 50L));
        pendingRevives.put(targetId, pending);
        M4Runtime.message(reviver, "Reviving " + targetGp.getName() + " (" + duration + " ms)...",
                NamedTextColor.YELLOW);
        reviver.playSound(reviver.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.6f);
    }

    private void finishRevive(final UUID targetId) {
        final PendingRevive pending = pendingRevives.remove(targetId);
        if (pending == null) {
            return;
        }
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final GamePlayer targetGp = session.getPlayer(targetId);
        final Player reviver = Bukkit.getPlayer(pending.reviver);
        final GamePlayer reviverGp = reviver == null ? null : session.getPlayer(reviver.getUniqueId());
        if (targetGp == null || !targetGp.isDowned() || reviver == null || !reviver.isOnline()
                || reviverGp == null || reviverGp.isDowned()) {
            // Reviver died/left: leave the marker so another teammate can try.
            return;
        }
        if (!session.revivePlayer(targetId)) {
            return;
        }
        final Player target = Bukkit.getPlayer(targetId);
        reviveRuntime(target, targetGp, pending.location);
        M4Runtime.broadcast(session, targetGp.getName() + " was revived by " + reviver.getName() + ".",
                NamedTextColor.GREEN);
        // Original post-revive boost: the reviver gets Speed II for ~4 s.
        reviver.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, REVIVE_SPEED_TICKS,
                REVIVE_SPEED_AMPLIFIER, false, true, true));
        reviver.playSound(reviver.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.9f);
        host.game.refreshHud();
    }

    /** Restores a downed player at {@code location} (also used by Team Machine Full Revive). */
    void reviveRuntime(final Player target, final GamePlayer gp, final Location location) {
        removeMarker(gp.getUuid());
        if (target == null || !target.isOnline()) {
            return;
        }
        // Wake the lying corpse before restoring the normal body state.
        target.wakeup(true);
        target.setGameMode(org.bukkit.GameMode.ADVENTURE);
        if (location != null) {
            target.teleport(location);
        }
        final AttributeInstance maxHealth = target.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(gp.getMaxHealth());
        }
        target.setHealth(gp.getMaxHealth());
        target.setFireTicks(0);
        host.applyArmor(target, gp);
        host.game.syncPerkEffects(target, gp);
    }

    private void removeMarker(final UUID targetId) {
        final Mannequin marker = downedMarkers.remove(targetId);
        if (marker != null) {
            markerToDowned.remove(marker.getUniqueId());
            if (marker.isValid()) {
                marker.remove();
            }
        }
    }

    void onPlayerQuit(final UUID playerId) {
        removeMarker(playerId);
        final Iterator<Map.Entry<UUID, PendingRevive>> iterator = pendingRevives.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, PendingRevive> entry = iterator.next();
            final PendingRevive pending = entry.getValue();
            if (pending.target.equals(playerId) || pending.reviver.equals(playerId)) {
                if (pending.task != null) {
                    pending.task.cancel();
                }
                iterator.remove();
            }
        }
    }

    void onSessionEnd() {
        for (final PendingRevive pending : pendingRevives.values()) {
            if (pending.task != null) {
                try {
                    pending.task.cancel();
                } catch (final RuntimeException ignored) {
                    // already cancelled
                }
            }
        }
        pendingRevives.clear();
        for (final Mannequin marker : downedMarkers.values()) {
            if (marker != null && marker.isValid()) {
                marker.remove();
            }
        }
        downedMarkers.clear();
        markerToDowned.clear();
    }
}
