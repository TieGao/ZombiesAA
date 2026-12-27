package io.github.zombiesaa.api;

import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GameSession;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * Narrow, controlled action surface for server-side companions.
 *
 * <p>All methods execute on the server main thread and reuse the existing
 * gameplay services. Companion code must not synthesize {@code PlayerInteractEvent}s,
 * duplicate damage formulas or modify session state directly.</p>
 */
public interface CompanionActions {

    GameSession session();

    WeaponType weaponOf(final ItemStack item);

    boolean selectHotbar(final Player player, final int slot);

    /** Fires one explicit weapon (the weapon need not be the selected hotbar slot). */
    boolean fire(final Player player, final String weaponId);

    boolean reload(final Player player, final String weaponId);

    boolean useSkill(final Player player, final String skillId);

    boolean attack(final Player player, final LivingEntity target);

    boolean setSneaking(final Player player, final boolean sneaking);

    boolean setLook(final Player player, final float yaw, final float pitch);

    boolean setVelocity(final Player player, final Vector velocity);

    boolean setGravity(final Player player, final boolean gravity);

    boolean startUsingItem(final Player player, final EquipmentSlot hand);

    boolean clearActiveItem(final Player player);

    /**
     * Adds an already spawned companion player to the current COUNTDOWN/RUNNING
     * session and applies the normal loadout.
     */
    boolean joinCurrentSession(final Player player);

    /** Removes a companion from the COUNTDOWN participant list (never RUNNING). */
    boolean removeFromCurrentSession(final Player player);

    /**
     * Right-click semantics for a world block: first a configured door trigger,
     * then a configured M4 component trigger/radius.
     */
    boolean interactBlock(final Player player, final Block block);

    boolean openDoor(final Player player, final String doorId);

    boolean useComponent(final Player player, final String componentId);

    /** Convenience: buy the next armor tier from the nearest armor shop. */
    boolean buyArmor(final Player player);

    /** Convenience: buy/refill the configured base weapon family. */
    boolean buyWeapon(final Player player, final String weaponId);

    /** Convenience: refill the held firearm at the nearest ammo station. */
    boolean refillAmmo(final Player player);

    boolean isPowerUpItem(final org.bukkit.entity.Item item);

    /** Server-side safety valve for an all-companion-down state. */
    boolean reviveCompanion(final Player player);

    /** Server-side cleanup for an unreachable <=3 straggler group. */
    int eliminateNearbyZombies(final Player player, final org.bukkit.Location center,
                               final double radius);

    /**
     * Uses a floating shop through the same throttled handler as a real
     * right-click. Callers should first move within interaction range.
     */
    boolean useFloatingShop(final Player player, final String componentId);

}
