package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.core.content.ZombieKind;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import io.github.zombiesaa.zombie.ZombieManager;
import io.github.zombiesaa.zombie.SpecialMobRules;
import io.github.zombiesaa.zombie.VanillaMobVariants;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import io.github.zombiesaa.zombie.ZombieTags;

/**
 * Zombie carrier service (R4-03d): the hidden Chagluglu squid carrier
 * lifecycle (attach/validate/remove/death) that used to live in ZombieManager.
 * Owns the carrier map + PDC ownership key; the live runtime is reached
 * through the {@link ZombieManager} host (no state copies).
 */
public final class ZombieCarrierService implements ZombieOperations.CarrierOperations {

    private final GameManager host;
    private final Map<UUID, UUID> chaglugluCarriers = new HashMap<>();
    private final NamespacedKey chaglugluCarrierKey;

    public ZombieCarrierService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
        this.chaglugluCarrierKey = new NamespacedKey(host.plugin(), "aa_chagluglu_carrier");
    }

    public NamespacedKey chaglugluCarrierKey() {
        return chaglugluCarrierKey;
    }

    // ------------------------------------------ Chagluglu zombie carrier (task-25)
    //
    // 2026-12-20 15:0x feedback ("Changluglu似乎应该套个僵尸移动 总之现在它们
    // 躺平在窗户里 不会移动"): a Squid's pathfinder only navigates in water, so
    // on land the tracked squid never moved from its window spawn point. Each
    // CHAGLUGLU squid now rides a hidden zombie carrier that walks, targets
    // players and melees exactly like any other zombie; the squid follows as
    // its passenger (~2 m above the ground). Carriers are NOT in `zombies()`.

    /**
     * Spawns and configures the hidden zombie carrier for a Chagluglu squid and
     * mounts the squid on it. The carrier gets the kind's movement speed and
     * melee attack damage, no equipment, no visible name and a hidden
     * "Chagluglu" display name; it is stamped with {@link #chaglugluCarrierKey}
     * and recorded in {@link #chaglugluCarriers}. On failure the half-created
     * carrier is removed and {@code false} is returned (the caller then undoes
     * the squid spawn so the remaining-zombie count stays consistent).
     */
    public boolean attachChaglugluCarrier(final org.bukkit.entity.Squid squid, final ZombieKind kind,
                                           final Location location) {
        final World world = location.getWorld();
        if (world == null) {
            return false;
        }
        Entity spawnedCarrier = null;
        try {
            // Same randomizeData=false spawn as every tracked monster: a
            // hidden carrier must never randomize into a baby / chicken jockey
            // or receive random vanilla bonuses.
            spawnedCarrier = VanillaMobVariants.spawnUnrandomized(world, location, EntityType.ZOMBIE);
            if (!(spawnedCarrier instanceof Zombie carrier)) {
                if (spawnedCarrier != null) {
                    spawnedCarrier.remove();
                }
                return false;
            }
            // Baby zombie carrier keeps the riding Chagluglu squid at a natural reachable hover
            // height (~1.0m lower than an adult zombie); strip the vanilla baby +50% speed modifier
            // right after so the Chagluglu moves at its exact configured movement speed!
            carrier.setBaby();
            carrier.setShouldBurnInDay(false);
            carrier.setInvisible(true);
            carrier.setSilent(true);
            carrier.setInvulnerable(true);
            carrier.setCanPickupItems(false);
            carrier.setPersistent(true);
            carrier.setRemoveWhenFarAway(false);
            carrier.setAI(true);
            carrier.setAware(true);
            carrier.setGravity(true);
            carrier.setFireTicks(0);
            // 2026-12-22: no custom name (it would render when aimed at); the
            // carrier's attribution identity is the scoreboard-tag pair below.
            carrier.customName(null);
            carrier.setCustomNameVisible(false);
            for (final String tag : ZombieTags.carrierTags(kind)) {
                carrier.addScoreboardTag(tag);
            }
            final EntityEquipment carrierEquipment = carrier.getEquipment();
            if (carrierEquipment != null) {
                carrierEquipment.clear();
                for (final EquipmentSlot slot : EquipmentSlot.values()) {
                    carrierEquipment.setDropChance(slot, 0.0f);
                }
            }
            final AttributeInstance carrierAttack = carrier.getAttribute(Attribute.ATTACK_DAMAGE);
            if (carrierAttack != null) {
                // Task-35 real behaviour: Chagluglu cannot melee — zeroing the
                // carrier's attack damage is independent of the pending ink
                // attack (disabled by default; no ink is scheduled without
                // authoritative values).
                carrierAttack.setBaseValue(SpecialMobRules.isMeleeDisabled(kind) ? 0.0 : kind.attackDamage());
            }
            VanillaMobVariants.sanitize(carrier);
            final AttributeInstance carrierSpeed = carrier.getAttribute(Attribute.MOVEMENT_SPEED);
            if (carrierSpeed != null) {
                for (final org.bukkit.attribute.AttributeModifier mod
                        : new java.util.ArrayList<>(carrierSpeed.getModifiers())) {
                    carrierSpeed.removeModifier(mod);
                }
                carrierSpeed.setBaseValue(ZombieRoundStats.movementSpeed(kind,
                        host.session() == null ? 1 : host.session().getRound(),
                        host.spawningWaveIndex(), host.spawningWaveAtSeconds()));
            }
            carrier.getPersistentDataContainer().set(chaglugluCarrierKey,
                    PersistentDataType.STRING, squid.getUniqueId().toString());
            // The squid rides on the carrier's head; the zombie's pathfinder then
            // moves the squid for free (passengers follow their vehicle).
            if (!carrier.addPassenger(squid)) {
                carrier.remove();
                return false;
            }
            chaglugluCarriers.put(squid.getUniqueId(), carrier.getUniqueId());
            return true;
        } catch (final RuntimeException ex) {
            host.plugin().getLogger().log(Level.WARNING,
                    "Failed to spawn the hidden Chagluglu carrier at " + location, ex);
            if (spawnedCarrier != null && spawnedCarrier.isValid()) {
                spawnedCarrier.remove();
            }
            return false;
        }
    }

    /** The carrier entity paired with a Chagluglu squid, or null when it is gone / not loaded. */
    public Entity chaglugluCarrierEntity(final UUID squidId) {
        final UUID carrierId = squidId == null ? null : chaglugluCarriers.get(squidId);
        return carrierId == null ? null : Bukkit.getEntity(carrierId);
    }

    /** True while the Chagluglu squid still has a valid, living carrier zombie. */
    public boolean hasValidChaglugluCarrier(final UUID squidId) {
        final Entity carrier = chaglugluCarrierEntity(squidId);
        return carrier != null && carrier.isValid() && !carrier.isDead();
    }

    /** True when {@code entity} is a hidden Chagluglu carrier zombie (live map or PDC marker). */
    public boolean isChaglugluCarrier(final Entity entity) {
        if (entity == null) {
            return false;
        }
        if (chaglugluCarriers.containsValue(entity.getUniqueId())) {
            return true;
        }
        return entity.getPersistentDataContainer().has(chaglugluCarrierKey, PersistentDataType.STRING);
    }

    /**
     * Removes the hidden carrier zombie paired with {@code squidId} (if any)
     * and forgets the pair. Called whenever a tracked Chagluglu squid dies or
     * is removed; a no-op for every other kind and when already cleaned up.
     */
    public void removeChaglugluCarrier(final UUID squidId) {
        if (squidId == null) {
            return;
        }
        final UUID carrierId = chaglugluCarriers.remove(squidId);
        if (carrierId == null) {
            return;
        }
        final Entity carrier = Bukkit.getEntity(carrierId);
        if (carrier != null && carrier.isValid()) {
            carrier.remove();
        }
    }

    /** Removes every paired carrier zombie and clears the map (clearZombies / cleanup finally). */
    public void removeAllChaglugluCarriers() {
        if (chaglugluCarriers.isEmpty()) {
            return;
        }
        final Set<UUID> carrierIds = new HashSet<>(chaglugluCarriers.values());
        chaglugluCarriers.clear();
        for (final UUID carrierId : carrierIds) {
            final Entity carrier = Bukkit.getEntity(carrierId);
            if (carrier != null && carrier.isValid()) {
                carrier.remove();
            }
        }
    }

    /**
     * A hidden carrier zombie died without its squid: the squid is the tracked
     * Chagluglu and must not be left behind. It is killed through the normal
     * EntityDeathEvent flow ({@link #handleEntityDeath}) so drop clearing,
     * remaining-zombie accounting and the round-clear check all run as usual
     * (the no-killer branch discards it: the carrier is invulnerable, so no
     * player ever gets kill credit for it). If the damage does not go through,
     * the next {@link #maintainZombies} pass sees the lost carrier and removes
     * the squid through its invalid-entity branch.
     */
    public void handleChaglugluCarrierDeath(final Entity dead) {
        if (dead == null || dead instanceof Player) {
            return;
        }
        final UUID carrierId = dead.getUniqueId();
        UUID squidId = null;
        for (final Map.Entry<UUID, UUID> pair : chaglugluCarriers.entrySet()) {
            if (pair.getValue().equals(carrierId)) {
                squidId = pair.getKey();
                break;
            }
        }
        if (squidId == null && dead.getPersistentDataContainer()
                .has(chaglugluCarrierKey, PersistentDataType.STRING)) {
            final String tagged = dead.getPersistentDataContainer()
                    .get(chaglugluCarrierKey, PersistentDataType.STRING);
            if (tagged == null) {
                return;
            }
            try {
                squidId = UUID.fromString(tagged);
            } catch (final IllegalArgumentException ignored) {
                return;
            }
        }
        if (squidId == null) {
            return;
        }
        chaglugluCarriers.remove(squidId);
        host.zombieNavNext().remove(squidId);
        final Entity squid = Bukkit.getEntity(squidId);
        if (!(squid instanceof LivingEntity living) || !living.isValid() || living.isDead()
                || !host.zombies().containsKey(squidId)) {
            return;
        }
        living.setNoDamageTicks(0);
        living.damage(Math.max(1.0, living.getHealth() + 1.0));
    }
}
