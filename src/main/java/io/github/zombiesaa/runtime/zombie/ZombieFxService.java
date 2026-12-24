package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.compat.SoundCompat;
import org.bukkit.Color;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.util.Vector;
import java.util.concurrent.ThreadLocalRandom;
import io.github.zombiesaa.zombie.ZombieManager;
import io.github.zombiesaa.zombie.HiddenNameTagTeams;
import io.github.zombiesaa.zombie.RainbowArmorPalette;
import io.github.zombiesaa.zombie.ZombieAppearance;

/**
 * Zombie FX service (R4-03d): rainbow-armour dye tick / frame counter, the
 * equip-sound muting + dyed-leather helpers, the cone spread helper and the
 * floating name-tag hide/release helpers that used to live in ZombieManager.
 * Pure static helpers stay static; the frame counter is the only state.
 */
public final class ZombieFxService implements ZombieOperations.FxOperations {

    private final GameManager host;
    private int rainbowArmorFrame;

    public ZombieFxService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }

    @Override
    public int rainbowArmorFrame() {
        return rainbowArmorFrame;
    }

    /**
     * Registers a living entity's name tag as hidden on the main board and on
     * every online player's active (per-player HUD) scoreboard. Only the Ghast
     * needs this: its Dinnerbone custom name is kept solely for the vanilla
     * upside-down renderer. See {@link HiddenNameTagTeams} for the full why.
     */
    public static void hideFloatingNameTag(final LivingEntity entity) {
        HiddenNameTagTeams.hide(entity);
    }

    /** Releases the hidden-name-tag team entry when an entity dies or is cleared. */
    public static void releaseFloatingNameTag(final Entity entity) {
        HiddenNameTagTeams.release(entity);
    }

    /**
     * 彩虹皮革盔甲 (DYE_AURORA, user attachment 16:59): advance one palette frame
     * (100 ms = 2 ticks) and re-dye the leather armour pieces of every tracked
     * rainbow zombie / rainbow giant. Rainbow Zombie's player head and all
     * hand items are untouched; every LeatherArmor piece gets a new colour,
     * including Rainbow Giant's helmet hat (2026-12-22 user).
     */
    public void tickRainbowArmor() {
        if (host.session() == null || host.zombies().isEmpty()) {
            return;
        }
        final org.bukkit.Color dye = org.bukkit.Color.fromRGB(RainbowArmorPalette.colorAt(rainbowArmorFrame++));
        for (final TrackedZombie tracked : host.zombies().values()) {
            final ZombieAppearance skin = ZombieAppearance.of(tracked.kind());
            if (skin == null || !skin.rainbowArmor()) {
                continue;
            }
            final LivingEntity living = tracked.entity();
            if (living == null || !living.isValid()) {
                continue;
            }
            final EntityEquipment eq = living.getEquipment();
            if (eq == null) {
                continue;
            }
            final ItemStack h = dyedLeather(eq.getHelmet(), dye);
            // silent=true: no equip sound on the every-2-tick slot update (the
            // item also has its equippable.equip_sound muted — belt & braces).
            if (h != null) eq.setHelmet(h, true);
            final ItemStack c = dyedLeather(eq.getChestplate(), dye);
            if (c != null) eq.setChestplate(c, true);
            final ItemStack l = dyedLeather(eq.getLeggings(), dye);
            if (l != null) eq.setLeggings(l, true);
            final ItemStack b = dyedLeather(eq.getBoots(), dye);
            if (b != null) eq.setBoots(b, true);
        }
    }

    /** Sets the leather-armour dye colour on a copy-safe item; returns null when the item is not a leather piece. */
    private static ItemStack dyedLeather(final ItemStack item, final org.bukkit.Color dye) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        final org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof org.bukkit.inventory.meta.LeatherArmorMeta leather)) {
            return null;
        }
        leather.setColor(dye);
        // Strip the vanilla equippable.equip_sound so the every-2-tick re-dye
        // does not replay an armour-equip sound on each slot change.
        muteEquipSound(leather);
        item.setItemMeta(leather);
        return item;
    }

    /** Rotates {@code direction} by a random offset inside a cone of {@code angleDegrees}. */
    public static Vector spreadDirection(final Vector direction, final double angleDegrees) {
        if (angleDegrees <= 0.0) {
            return direction;
        }
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final double radius = Math.tan(Math.toRadians(angleDegrees)) * Math.sqrt(random.nextDouble());
        final double phi = random.nextDouble() * Math.PI * 2.0;
        final Vector forward = direction.clone().normalize();
        final Vector reference = Math.abs(forward.getY()) < 0.99
                ? new Vector(0.0, 1.0, 0.0) : new Vector(1.0, 0.0, 0.0);
        final Vector right = forward.clone().crossProduct(reference).normalize();
        final Vector up = right.clone().crossProduct(forward).normalize();
        return forward.add(right.multiply(radius * Math.cos(phi)))
                .add(up.multiply(radius * Math.sin(phi))).normalize();
    }

    /** Mutes the equip sound of the four armour slots of a rainbow-armoured zombie. */
    public static void muteRainbowArmorEquipSounds(final EntityEquipment equipment) {
        muteEquipSound(equipment, EquipmentSlot.HEAD);
        muteEquipSound(equipment, EquipmentSlot.CHEST);
        muteEquipSound(equipment, EquipmentSlot.LEGS);
        muteEquipSound(equipment, EquipmentSlot.FEET);
    }

    /** Replaces one equipment slot's item with the same item minus its equip sound. */
    public static void muteEquipSound(final EntityEquipment equipment, final EquipmentSlot slot) {
        final ItemStack item = equipment.getItem(slot);
        if (item == null || item.getType().isAir()) {
            return;
        }
        final ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasEquippable()) {
            return;
        }
        muteEquipSound(meta);
        item.setItemMeta(meta);
        equipment.setItem(slot, item);
    }

    /**
     * Silences an item's {@code equippable.equip_sound} using the API-appropriate
     * value from {@link SoundCompat} (intentionally_empty on 26.1.x–26.3, an
     * inlined zombiesaa:silent sound on 26.4+). The item stays a normal, valid
     * armour piece (slot / model / allowed entities untouched).
     */
    public static void muteEquipSound(final ItemMeta meta) {
        if (meta == null || !meta.hasEquippable()) {
            return;
        }
        final EquippableComponent equippable = meta.getEquippable();
        SoundCompat.muteEquipSound(equippable);
        meta.setEquippable(equippable);
    }
}
