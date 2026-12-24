package io.github.zombiesaa.zombie;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.CreatureSpawnEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Vanilla-spawn-variant guards for every monster the plugin creates.
 *
 * <p>Paper's {@code World#spawnEntity(Location, EntityType)} randomizes spawn
 * data: it calls {@code Mob#finalizeSpawn} with {@code EntitySpawnReason.COMMAND}
 * (see {@code CraftRegionAccessor#addEntity}). For a Zombie that is where the
 * baby/chicken-jockey variant, random armour/weapons (including 26.2 iron spear),
 * the random follow-range and knockback-resistance bonuses, the "leader zombie"
 * (+100–400% max health, +0.5–0.75 reinforcement chance, door breaking) and the
 * 0–10% SPAWN_REINFORCEMENTS roll come from. The plugin sets its own stats and
 * equipment afterwards, but those hidden attribute modifiers / mounts, door
 * breaking and reinforcements would survive.
 *
 * <p>This helper therefore does two things:
 * <ul>
 *   <li>{@link #spawnUnrandomized} spawns through the Paper overload with
 *       {@code randomizeData = false}, so {@code finalizeSpawn} never runs at
 *       all (no vanilla chicken, no random baby, no gear, no modifiers).</li>
 *   <li>{@link #sanitize} is the belt-and-braces pass after the appearance is
 *       applied: it removes any vanilla spawn modifiers, zeroes the zombie
 *       reinforcement chance, forbids door breaking/loot pickup, stops drowned
 *       conversion and detaches (and removes) a chicken-jockey mount.</li>
 * </ul>
 * The plugin's own appearance (intended baby kinds, custom heads/armour,
 * charged creeper, angry wolf, slime sizes) is applied separately; sanitize
 * never changes the intended age or equipment.
 */
public final class VanillaMobVariants {
    /** Attribute modifiers added by vanilla {@code Zombie#handleAttributes} / reinforcement code. */
    public static final Set<String> VANILLA_SPAWN_MODIFIER_KEYS = Set.of(
            "minecraft:random_spawn_bonus",
            "minecraft:zombie_random_spawn_bonus",
            "minecraft:leader_zombie_bonus",
            "minecraft:reinforcement_caller_charge",
            "minecraft:reinforcement_callee_charge");

    private VanillaMobVariants() {
    }

    /**
     * Resolved lazily: Bukkit's {@link Attribute} constants need a live server
     * registry, so the class must stay loadable by dependency-free pure tests
     * that only check {@link #VANILLA_SPAWN_MODIFIER_KEYS}.
     */
    private static List<Attribute> spawnAttributes() {
        return List.of(
                Attribute.MAX_HEALTH,
                Attribute.FOLLOW_RANGE,
                Attribute.KNOCKBACK_RESISTANCE,
                Attribute.MOVEMENT_SPEED,
                Attribute.ATTACK_DAMAGE,
                Attribute.ATTACK_KNOCKBACK,
                Attribute.ARMOR,
                Attribute.ARMOR_TOUGHNESS,
                Attribute.SPAWN_REINFORCEMENTS);
    }

    /** Pure predicate: is {@code key} one of the modifiers vanilla spawn randomization adds? */
    public static boolean isVanillaSpawnModifier(final String key) {
        return key != null && VANILLA_SPAWN_MODIFIER_KEYS.contains(key);
    }

    /**
     * Spawns {@code type} with {@code randomizeData = false} so Paper does not
     * call {@code finalizeSpawn}. Returns null when the type is not a living
     * entity type or the world/location is missing.
     */
    public static LivingEntity spawnUnrandomized(final World world, final Location location,
                                                 final EntityType type) {
        return spawnUnrandomized(world, location, type, null);
    }

    /**
     * Spawns {@code type} with {@code randomizeData = false} and applies
     * {@code beforeAdd} inside Paper's spawn callback.
     *
     * <p>Paper 26.2's {@code CraftRegionAccessor.addEntity(entity, reason,
     * consumer, randomizeData)} runs the consumer <b>before</b>
     * {@code addEntityToWorld(entity, reason)}: the entity is not in the world,
     * not ticked and not tracked while the callback runs. Everything the
     * callback sets (age / equipment / attributes) is therefore already part of
     * the entity's initial tracking state, and {@code ServerEntity}'s first
     * {@code ClientboundBundlePacket} (add entity + non-default synched data +
     * attributes + equipment, built by {@code sendPairingData} from the state
     * at pairing time) carries it atomically - the same order a vanilla
     * {@code finalizeSpawn} spawn has.</p>
     *
     * <p>This matters for the baby zombie kinds: if the age and the equipment
     * are written <b>after</b> {@code world.spawn} returned, the entity enters
     * tracking as an adult with no equipment and the real state has to arrive
     * in later, separate sync rounds (the baby flag via
     * {@code ServerEntity.sendDirtyEntityData()}, the equipment only through
     * {@code LivingEntity.tick() -> detectEquipmentUpdates()} on a following
     * tick, because {@code setItemSlot} never broadcasts by itself). The
     * spawn callback keeps the appearance in the initial bundle instead.</p>
     */
    @SuppressWarnings("unchecked")
    public static LivingEntity spawnUnrandomized(final World world, final Location location,
                                                 final EntityType type,
                                                 final Consumer<? super LivingEntity> beforeAdd) {
        if (world == null || location == null || type == null) {
            return null;
        }
        final Class<?> rawClass = type.getEntityClass();
        if (rawClass == null || !LivingEntity.class.isAssignableFrom(rawClass)) {
            return null;
        }
        try {
            final Class<LivingEntity> spawnClass = (Class<LivingEntity>) rawClass;
            final Consumer<LivingEntity> callback = beforeAdd == null ? null : beforeAdd::accept;
            return world.spawn(location, spawnClass,
                    CreatureSpawnEvent.SpawnReason.CUSTOM, false, callback);
        } catch (final RuntimeException ex) {
            // Covers both a World#spawn failure and an exception thrown by the
            // before-add callback (e.g. the appearance/equipment loadout): log
            // it instead of silently reporting "no zombie spawned".
            org.bukkit.Bukkit.getLogger().log(java.util.logging.Level.WARNING,
                    "Failed to spawn unrandomized " + type + " at " + location, ex);
            return null;
        }
    }

    /**
     * Removes every vanilla spawn-time special variant from {@code living}.
     * Call after the plugin's own appearance (age / equipment / attributes)
     * has been applied. Intended baby kinds stay baby; only vanilla spawn
     * randomness is stripped.
     */
    public static void sanitize(final LivingEntity living) {
        if (living == null) {
            return;
        }
        if (living instanceof Zombie zombie) {
            if (zombie.getType() == EntityType.ZOMBIE) {
                // Paper 26.2: CraftZombie#setVillager(false) throws
                // UnsupportedOperationException("Not supported."). It is not
                // needed: spawnUnrandomized already skips finalizeSpawn, so a
                // ZOMBIE body can never be created as a zombie villager here;
                // GameListener's EntityTransformEvent guard blocks any later
                // Drowned conversion (stopDrowning cancels one already begun).
                zombie.stopDrowning();
            }
            zombie.setCanBreakDoors(false);
            zombie.setShouldBurnInDay(false);
            zombie.setCanPickupItems(false);
            final AttributeInstance reinforcements = zombie.getAttribute(Attribute.SPAWN_REINFORCEMENTS);
            if (reinforcements != null) {
                removeVanillaSpawnModifiers(reinforcements);
                reinforcements.setBaseValue(0.0);
            }
            stripIllegalMount(zombie);
        } else if (living instanceof AbstractSkeleton skeleton) {
            skeleton.setShouldBurnInDay(false);
        }
        removeVanillaSpawnModifiers(living);
    }

    /** Removes all known vanilla spawn modifiers from one attribute instance. */
    public static void removeVanillaSpawnModifiers(final AttributeInstance instance) {
        if (instance == null) {
            return;
        }
        for (final AttributeModifier modifier : new ArrayList<>(instance.getModifiers())) {
            try {
                if (isVanillaSpawnModifier(modifier.getKey().asString())) {
                    instance.removeModifier(modifier);
                }
            } catch (final RuntimeException ignored) {
                // A third-party modifier with a legacy UUID key must not abort
                // the spawn sanitation; it is not a vanilla spawn modifier.
            }
        }
    }

    /** Removes vanilla spawn attribute modifiers (if any) from every spawn-affected attribute. */
    public static void removeVanillaSpawnModifiers(final LivingEntity living) {
        if (living == null) {
            return;
        }
        for (final Attribute attribute : spawnAttributes()) {
            final AttributeInstance instance;
            try {
                instance = living.getAttribute(attribute);
            } catch (final RuntimeException ex) {
                continue;
            }
            removeVanillaSpawnModifiers(instance);
        }
    }

    /**
     * Detaches a zombie from any vanilla jockey mount and deletes the chicken
     * when it is a chicken-jockey chicken. Safe to call every maintenance
     * pass; a no-op for ordinary zombies (and never touches passengers carried
     * by a zombie, such as Chagluglu's squid or the hidden zombie carrier).
     */
    public static void stripIllegalMount(final LivingEntity rider) {
        if (rider == null) {
            return;
        }
        final Entity vehicle = rider.getVehicle();
        if (vehicle == null) {
            return;
        }
        rider.leaveVehicle();
        if (vehicle instanceof Chicken chicken && chicken.isChickenJockey()) {
            chicken.eject();
            chicken.remove();
        }
    }

    /** Removes leftover chicken-jockey chickens in {@code world}; returns how many were removed. */
    public static int removeJockeyChickens(final World world) {
        if (world == null) {
            return 0;
        }
        int removed = 0;
        for (final Chicken chicken : new ArrayList<>(world.getEntitiesByClass(Chicken.class))) {
            if (chicken.isValid() && chicken.isChickenJockey()) {
                chicken.eject();
                chicken.remove();
                removed++;
            }
        }
        return removed;
    }
}
