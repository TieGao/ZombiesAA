package io.github.zombiesaa.runtime;

import org.bukkit.plugin.Plugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Two original-style pre-game target dummies in the waiting hall:
 * zombie entities at the carpet marks {@code (-6,72,12)} and {@code (6,72,12)}
 * (block centres x=-5.5 / +6.5, z=12.5), each with a red custom NameTag
 * {@code Practice Dummy} and a separate shop-style marker hologram
 * {@code RIGHT-CLICK to shoot!}. They exist only during COUNTDOWN, are not
 * tracked as round zombies, and reset to 20 HP instead of dying.
 */
public final class PracticeDummyManager implements Listener {
    private static final double[][] TARGETS = {
            {-5.5, 12.5, -135.0, -6.0, 12.0},
            {6.5, 12.5, 135.0, 6.0, 12.0}
    };
    private static final double PROMPT_OFFSET_Y = 2.46875;
    private static final double DUMMY_MAX_HEALTH = 20.0;

    private final GameManager game;
    private final Plugin plugin;
    private final NamespacedKey dummyKey;
    private final Map<UUID, UUID> promptIds = new LinkedHashMap<>();

    public PracticeDummyManager(final GameManager game, final Plugin plugin) {
        this.game = game;
        this.plugin = plugin;
        this.dummyKey = new NamespacedKey(plugin, "practice_dummy");
    }

    /** Spawns fresh dummies for the preparation phase (after old fixtures are swept). */
    public void spawnAll() {
        removeAll();
        final World world = game.activeWorld();
        if (world == null) {
            return;
        }
        for (final double[] target : TARGETS) {
            final int blockX = (int) Math.floor(target[3]);
            final int blockZ = (int) Math.floor(target[4]);
            world.getChunkAt(blockX >> 4, blockZ >> 4).load();
            final double feetY = standingSurfaceY(world, blockX, 72, blockZ);
            final Location feet = new Location(world, target[0], feetY, target[1],
                    (float) target[2], 0.0f);
            final Zombie dummy = world.spawn(feet, Zombie.class, zombie -> {
                zombie.setAdult();
                zombie.setAI(false);
                zombie.setGravity(true);
                zombie.setSilent(true);
                zombie.setCanBreakDoors(false);
                zombie.setShouldBurnInDay(false);
                zombie.setPersistent(true);
                zombie.setRemoveWhenFarAway(false);
                zombie.customName(Component.text("Practice Dummy", NamedTextColor.RED)
                        .decoration(TextDecoration.ITALIC, false));
                zombie.setCustomNameVisible(true);
                final AttributeInstance maxHealth = zombie.getAttribute(Attribute.MAX_HEALTH);
                if (maxHealth != null) {
                    maxHealth.setBaseValue(DUMMY_MAX_HEALTH);
                }
                final AttributeInstance knockback = zombie.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                if (knockback != null) {
                    knockback.setBaseValue(1.0);
                }
                zombie.setHealth(DUMMY_MAX_HEALTH);
                zombie.getPersistentDataContainer().set(dummyKey, PersistentDataType.STRING, "dummy");
            });
            final ArmorStand prompt = world.spawn(
                    feet.clone().add(0.0, PROMPT_OFFSET_Y, 0.0), ArmorStand.class, stand -> {
                        stand.setMarker(true);
                        stand.setSmall(true);
                        stand.setInvisible(true);
                        stand.setGravity(false);
                        stand.setInvulnerable(true);
                        stand.setSilent(true);
                        stand.setBasePlate(false);
                        stand.setPersistent(true);
                        stand.setRemoveWhenFarAway(false);
                        stand.setCustomNameVisible(true);
                        stand.customName(Component.text("RIGHT-CLICK ", NamedTextColor.YELLOW)
                                .decorate(TextDecoration.BOLD)
                                .append(Component.text("to shoot!", NamedTextColor.GRAY)));
                        stand.getPersistentDataContainer().set(dummyKey, PersistentDataType.STRING, "prompt");
                    });
            promptIds.put(dummy.getUniqueId(), prompt.getUniqueId());
        }
        plugin.getLogger().info("[practice] spawned 2 Practice Dummy targets in the waiting hall");
    }

    /** Removes both dummies and their prompt holograms (round start / cleanup). */
    public void removeAll() {
        for (final Map.Entry<UUID, UUID> entry : new ArrayList<>(promptIds.entrySet())) {
            removeEntity(entry.getKey());
            removeEntity(entry.getValue());
        }
        promptIds.clear();
        final World world = game.activeWorld();
        if (world != null) {
            for (final Entity entity : new ArrayList<>(world.getEntities())) {
                if (isDummyTagged(entity)) {
                    entity.remove();
                }
            }
        }
    }

    /** If lethal damage would kill a dummy, cancel it and restore full 20 HP instead. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDummyDamage(final EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity living) || !isDummy(living)) {
            return;
        }
        if (event.getFinalDamage() < living.getHealth()) {
            return;
        }
        event.setCancelled(true);
        living.setFireTicks(0);
        final AttributeInstance maxHealth = living.getAttribute(Attribute.MAX_HEALTH);
        living.setHealth(maxHealth == null ? DUMMY_MAX_HEALTH : maxHealth.getValue());
    }

    /** Public so the weapon hitscan target predicate can include the pre-game dummies. */
    public boolean isDummy(final Entity entity) {
        if (entity == null) {
            return false;
        }
        final String tag = entity.getPersistentDataContainer().get(dummyKey, PersistentDataType.STRING);
        return "dummy".equals(tag);
    }

    /** Live dummy entities for the weapon-target port (COUNTDOWN shooting range). */
    public List<LivingEntity> liveDummies() {
        final List<LivingEntity> result = new ArrayList<>();
        for (final UUID id : promptIds.keySet()) {
            final Entity entity = org.bukkit.Bukkit.getEntity(id);
            if (entity instanceof LivingEntity living && living.isValid() && !living.isDead()) {
                result.add(living);
            }
        }
        return result;
    }

    private boolean isDummyTagged(final Entity entity) {
        return entity != null && entity.getPersistentDataContainer()
                .has(dummyKey, PersistentDataType.STRING);
    }

    private static void removeEntity(final UUID id) {
        final Entity entity = org.bukkit.Bukkit.getEntity(id);
        if (entity != null && entity.isValid()) {
            entity.remove();
        }
    }

    /** Top collision surface of the marked block (carpet y=72 gives 72.0625). */
    private static double standingSurfaceY(final World world, final int x, final int blockY,
                                           final int z) {
        double top = blockY;
        boolean found = false;
        for (final BoundingBox box : world.getBlockAt(x, blockY, z).getCollisionShape().getBoundingBoxes()) {
            found = true;
            top = Math.max(top, blockY + box.getMaxY());
        }
        return found ? top : blockY;
    }
}
