package io.github.zombiesaa.runtime;
import io.github.zombiesaa.core.session.InventorySlotRules;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;

import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.map.HotbarPolicy;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.core.content.WeaponType;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Map;

/**
 * Session inventory protection:
 * <ul>
 *   <li>a gun cannot be dropped or moved to the offhand. The blocked drop /
 *       off-hand swap (Q / F) cancels the move and <b>triggers the normal
 *       reload flow</b> for that weapon (reload time, reserve ammo) — it never
 *       instantly refills magazine + reserve, so Q/F cannot be used as a free
 *       infinite-ammo button;</li>
 *   <li>guns may be picked up and swapped only among hotbar slots 2-4. A gun
 *       clicked anywhere it may not live (backpack, armor, offhand, another
 *       role slot) goes back into a gun slot and the cursor is cleared;</li>
 *   <li>the "Gun #N" placeholder dye is a HUD marker, not an item: it is never
 *       picked up onto the cursor and is replaced by air when a gun is put
 *       into its slot;</li>
 *   <li>the Knife/Puncher, Guide, Skill, Perk icons/placeholders and Settings
 *       stay in their role slots and cannot be moved or put in the offhand;</li>
 *   <li>shift-click, double-click, dragging and number-key swaps that would
 *       move a restricted item out of its role slot are cancelled.</li>
 * </ul>
 */
public final class LoadoutProtectionListener implements Listener {
    private final GameManager game;
    private final WeaponItemFactory weaponItems;
    private final SkillItemFactory skillItems;
    private final GameSettingsMenu settingsMenu;

    public LoadoutProtectionListener(final GameManager game, final WeaponItemFactory weaponItems,
                                     final SkillItemFactory skillItems,
                                     final GameSettingsMenu settingsMenu) {
        this.game = game;
        this.weaponItems = weaponItems;
        this.skillItems = skillItems;
        this.settingsMenu = settingsMenu;
    }

    // ------------------------------------------------------------------ drops

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerDropItem(final PlayerDropItemEvent event) {
        final Player player = event.getPlayer();
        final GamePlayer gp = activeParticipant(player);
        if (gp == null) {
            return;
        }
        event.setCancelled(true);
        triggerReloadIfGun(player, gp, event.getItemDrop().getItemStack());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerSwapHandItems(final PlayerSwapHandItemsEvent event) {
        final Player player = event.getPlayer();
        final GamePlayer gp = activeParticipant(player);
        if (gp == null) {
            return;
        }
        event.setCancelled(true);
        triggerReloadIfGun(player, gp, player.getInventory().getItemInMainHand());
        triggerReloadIfGun(player, gp, player.getInventory().getItemInOffHand());
    }

    // ------------------------------------------------------------------ inventory

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(final InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final GameSession session = game.currentSession();
        if (session == null || session.getPlayer(player.getUniqueId()) == null) {
            return;
        }
        // Custom plugin-container menus (settings, quick menu, vending, etc.)
        // own and cancel all clicks while open. We only guard the player's own
        // inventory view.
        if (event.getView().getTopInventory().getType() != InventoryType.CRAFTING) {
            return;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        final ItemStack slotItem = event.getCurrentItem();
        final ItemStack cursorItem = event.getCursor();
        final InventorySlotRules.ItemKind slotKind = kindOf(slotItem);
        final InventorySlotRules.ItemKind cursorKind = kindOf(cursorItem);
        final ClickType click = event.getClick();

        if (event.getClickedInventory() == null) {
            // Click outside the window: this is an attempted cursor drop.
            if (cursorKind != InventorySlotRules.ItemKind.EMPTY) {
                event.setCancelled(true);
                triggerReloadIfGun(player, gp, cursorItem);
            }
            return;
        }

        switch (click) {
            case SWAP_OFFHAND -> {
                event.setCancelled(true);
                triggerReloadIfGun(player, gp, slotItem);
                triggerReloadIfGun(player, gp, player.getInventory().getItemInOffHand());
                return;
            }
            case DROP, CONTROL_DROP -> {
                event.setCancelled(true);
                triggerReloadIfGun(player, gp, slotItem);
                triggerReloadIfGun(player, gp, cursorItem);
                return;
            }
            case SHIFT_LEFT, SHIFT_RIGHT, DOUBLE_CLICK -> {
                if (usesRestricted(slotKind) || usesRestricted(cursorKind)
                        || click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
                    event.setCancelled(true);
                }
                return;
            }
            case NUMBER_KEY -> {
                handleNumberKey(event, player, session, slotKind, cursorKind);
                return;
            }
            default -> {
            }
        }

        if (click != ClickType.LEFT && click != ClickType.RIGHT) {
            if (usesRestricted(slotKind) || usesRestricted(cursorKind)) {
                event.setCancelled(true);
            }
            return;
        }

        final int hotbarSlot = hotbarIndex(event.getRawSlot());
        // R2-04: AA (3 gun slots) keeps its exact behaviour; Standard30 uses
        // 2 gun slots, so index 3 is no longer a valid gun/placeholder slot.
        final HotbarPolicy hotbar = game.currentMapRules().hotbar();
        final GamePlayer clickPlayer = session.getPlayer(player.getUniqueId());
        final boolean hasExtraWeapon = clickPlayer != null
                && clickPlayer.hasPerk(io.github.zombiesaa.core.content.PerkType.EXTRA_WEAPON);
        InventorySlotRules.ClickAction action = InventorySlotRules.decideClick(
                cursorKind, slotKind, hotbarSlot, session.getPhase(), hotbar, hasExtraWeapon);
        if (action == InventorySlotRules.ClickAction.ALLOW && click == ClickType.RIGHT
                && (isProtected(slotKind) || isProtected(cursorKind))) {
            // Right-click would split stack counts (guns use stack count =
            // magazine ammo, so that must never happen) and can split
            // placeholder dyes: a right-click never mutates a protected item.
            action = InventorySlotRules.ClickAction.DENY;
        }
        switch (action) {
            case ALLOW -> {
            }
            case DENY -> event.setCancelled(true);
            case CLEAR_CURSOR -> {
                // Defensive: a placeholder marker must never stay on the cursor.
                event.setCancelled(true);
                player.setItemOnCursor(null);
            }
            case PLACE_GUN_CLEAR_CURSOR -> {
                // Putting a gun into a slot showing the "Gun #N" placeholder:
                // the gun goes in and the placeholder is replaced by air on
                // the cursor instead of being handed to the player (it is a
                // HUD marker, not an item that could be dropped or kept).
                event.setCancelled(true);
                event.getClickedInventory().setItem(event.getSlot(), cursorItem);
                player.setItemOnCursor(null);
                game.refreshHud();
            }
            case RETURN_CURSOR_GUN -> {
                // The clicked slot cannot hold the gun (backpack / armor /
                // offhand / another role slot): cancel the swap, put the gun
                // back into a gun slot and clear the cursor instead of leaving
                // it stuck on the cursor.
                event.setCancelled(true);
                returnCursorGunToGunSlot(player);
            }
        }
    }

    private void handleNumberKey(final InventoryClickEvent event, final Player player,
                                 final GameSession session,
                                 final InventorySlotRules.ItemKind slotKind,
                                 final InventorySlotRules.ItemKind cursorKind) {
        if (cursorKind != InventorySlotRules.ItemKind.EMPTY) {
            event.setCancelled(true);
            return;
        }
        final int targetHotbar = event.getHotbarButton();
        if (targetHotbar < 0 || targetHotbar >= 9) {
            event.setCancelled(true);
            return;
        }
        final int sourceHotbar = hotbarIndex(event.getRawSlot());
        final ItemStack targetItem = player.getInventory().getItem(targetHotbar);
        final InventorySlotRules.ItemKind targetKind = kindOf(targetItem);
        final HotbarPolicy hotbar = game.currentMapRules().hotbar();
        final GamePlayer numberKeyPlayer = session.getPlayer(player.getUniqueId());
        final boolean hasExtraWeapon = numberKeyPlayer != null
                && numberKeyPlayer.hasPerk(io.github.zombiesaa.core.content.PerkType.EXTRA_WEAPON);
        if (sourceHotbar < 0) {
            // Swapping a backpack/armor/offhand slot with a hotbar slot: only
            // harmless non-loadout items may participate.
            if (usesRestricted(slotKind) || usesRestricted(targetKind)) {
                event.setCancelled(true);
            }
            return;
        }
        final boolean allowed = InventorySlotRules.allowedAt(slotKind, targetHotbar, session.getPhase(),
                        hotbar, hasExtraWeapon)
                && InventorySlotRules.allowedAt(targetKind, sourceHotbar, session.getPhase(),
                        hotbar, hasExtraWeapon)
                && InventorySlotRules.isMovable(slotKind)
                && InventorySlotRules.isMovable(targetKind);
        if (!allowed) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(final InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        final GameSession session = game.currentSession();
        if (session == null || session.getPlayer(player.getUniqueId()) == null) {
            return;
        }
        if (event.getView().getTopInventory().getType() == InventoryType.CRAFTING) {
            // Dragging cannot split/misroute a gun's ammo-count stack or move a
            // protected dye/skill/perk slot. Reordering guns is done with
            // normal left-click pick-up/swap or number keys inside slots 2-4.
            event.setCancelled(true);
        }
    }

    /**
     * If the player closes the inventory (or quits) while carrying a gun on the
     * cursor (a valid temporary state while swapping gun slots), put it back
     * into a gun slot instead of letting vanilla return it to an arbitrary
     * backpack slot or drop it. A placeholder marker on the cursor is simply
     * discarded.
     */
    @EventHandler
    public void onInventoryClose(final InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        restoreCursorGun(player);
    }

    /** Must run before GameManager saves a RUNNING quitter's inventory for rejoin. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerQuit(final PlayerQuitEvent event) {
        restoreCursorGun(event.getPlayer());
    }

    private void restoreCursorGun(final Player player) {
        final GameSession session = game.currentSession();
        if (session == null || session.getPlayer(player.getUniqueId()) == null) {
            return;
        }
        final ItemStack cursor = player.getItemOnCursor();
        final InventorySlotRules.ItemKind cursorKind = kindOf(cursor);
        if ((cursorKind == InventorySlotRules.ItemKind.GUN
                || cursorKind == InventorySlotRules.ItemKind.GUN_PLACEHOLDER)
                && !returnCursorGunToGunSlot(player)) {
            // Defensive fallback: never destroy the weapon. (Normally moving
            // one item to the cursor always leaves at least one empty or
            // placeholder gun slot.)
            final Map<Integer, ItemStack> leftover = player.getInventory().addItem(cursor);
            player.setItemOnCursor(null);
            for (final ItemStack item : leftover.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), item);
            }
            game.refreshHud();
        }
        purgeStrayGunPlaceholders(player);
    }

    /**
     * Puts the gun currently held on the cursor back into a gun slot: the first
     * empty gun slot, otherwise the first gun slot still holding a "Gun #N"
     * placeholder (the marker is replaced by the real gun). The cursor is
     * cleared. A placeholder marker on the cursor is discarded without adding
     * anything to the inventory.
     *
     * @return true if the cursor was a gun/placeholder and has been handled;
     *         false when all three gun slots hold real guns (the caller decides
     *         what to do with the gun, which stays on the cursor)
     */
    private boolean returnCursorGunToGunSlot(final Player player) {
        final ItemStack cursor = player.getItemOnCursor();
        final InventorySlotRules.ItemKind cursorKind = kindOf(cursor);
        if (cursorKind != InventorySlotRules.ItemKind.GUN
                && cursorKind != InventorySlotRules.ItemKind.GUN_PLACEHOLDER) {
            return false;
        }
        if (weaponItems.weaponOf(cursor) == null) {
            // A placeholder marker (or any non-weapon tagged GUN item) must
            // never remain on the cursor.
            player.setItemOnCursor(null);
            return true;
        }
        final PlayerInventory inventory = player.getInventory();
        final GamePlayer participant = activeParticipant(player);
        final boolean hasExtraWeapon = participant != null
                && participant.hasPerk(io.github.zombiesaa.core.content.PerkType.EXTRA_WEAPON);
        final int lastGunSlot = HotbarLayout.lastGunSlot(game.currentMapRules(), hasExtraWeapon);
        int target = -1;
        for (int slot = HotbarLayout.FIRST_GUN_SLOT; slot <= lastGunSlot; slot++) {
            final ItemStack current = inventory.getItem(slot);
            if (current == null || current.getType().isAir()) {
                target = slot;
                break;
            }
        }
        if (target < 0) {
            for (int slot = HotbarLayout.FIRST_GUN_SLOT; slot <= lastGunSlot; slot++) {
                if (kindOf(inventory.getItem(slot)) == InventorySlotRules.ItemKind.GUN_PLACEHOLDER) {
                    target = slot;
                    break;
                }
            }
        }
        if (target < 0) {
            return false;
        }
        inventory.setItem(target, cursor);
        player.setItemOnCursor(null);
        game.refreshHud();
        return true;
    }

    /**
     * Removes gun-slot placeholder markers that leaked into ordinary inventory
     * slots (older builds let a placeholder sit on the cursor and then added it
     * to the backpack on close). Placeholders are HUD markers and must only
     * ever exist in the three gun slots.
     */
    private void purgeStrayGunPlaceholders(final Player player) {
        final Inventory inventory = player.getInventory();
        final io.github.zombiesaa.core.map.MapRules rules = game.currentMapRules();
        final GamePlayer participant = activeParticipant(player);
        final boolean hasExtraWeapon = participant != null
                && participant.hasPerk(io.github.zombiesaa.core.content.PerkType.EXTRA_WEAPON);
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (HotbarLayout.isGunSlot(slot, rules, hasExtraWeapon)) {
                continue;
            }
            if (kindOf(inventory.getItem(slot)) == InventorySlotRules.ItemKind.GUN_PLACEHOLDER) {
                inventory.setItem(slot, null);
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private GamePlayer activeParticipant(final Player player) {
        final GameSession session = game.currentSession();
        return session == null ? null : session.getPlayer(player.getUniqueId());
    }

    private static boolean isProtected(final InventorySlotRules.ItemKind kind) {
        return InventorySlotRules.isProtected(kind);
    }

    private static boolean usesRestricted(final InventorySlotRules.ItemKind kind) {
        return kind != null && kind != InventorySlotRules.ItemKind.EMPTY
                && kind != InventorySlotRules.ItemKind.OTHER;
    }

    /**
     * Maps a raw PlayerInventoryView slot to the 0-8 hotbar index, or -1 for
     * backpack/armor/offhand/crafting slots. In the standard view raw 36..44
     * are the nine hotbar slots.
     */
    private static int hotbarIndex(final int rawSlot) {
        return rawSlot >= 36 && rawSlot <= 44
                ? rawSlot - 36 : InventorySlotRules.NOT_HOTBAR;
    }

    private InventorySlotRules.ItemKind kindOf(final ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return InventorySlotRules.ItemKind.EMPTY;
        }
        final WeaponType weapon = weaponItems.weaponOf(item);
        if (weapon != null) {
            return weapon.isFirearm() ? InventorySlotRules.ItemKind.GUN
                    : InventorySlotRules.ItemKind.MELEE;
        }
        if (skillItems.isMagicArmorBlade(item)) {
            return InventorySlotRules.ItemKind.MELEE;
        }
        final SkillType skill = skillItems.skillOf(item);
        if (skill != null) {
            return InventorySlotRules.ItemKind.SKILL;
        }
        if (settingsMenu.isSettingsItem(item)) {
            return InventorySlotRules.ItemKind.SETTINGS;
        }
        final HotbarPlaceholders.Tag tag = HotbarPlaceholders.tagOf(item);
        if (tag != null) {
            return switch (tag) {
                case GUN -> InventorySlotRules.ItemKind.GUN_PLACEHOLDER;
                case SKILL -> InventorySlotRules.ItemKind.SKILL;
                case PERK -> InventorySlotRules.ItemKind.PERK;
                case GUIDE -> InventorySlotRules.ItemKind.GUIDE;
                case BED -> InventorySlotRules.ItemKind.BED;
            };
        }
        return item.getType() == Material.WRITTEN_BOOK
                ? InventorySlotRules.ItemKind.GUIDE : InventorySlotRules.ItemKind.OTHER;
    }

    /**
     * A blocked drop / off-hand swap of a firearm: instead of instantly filling
     * magazine AND reserve (which made Q / F a free infinite-ammo button),
     * trigger the weapon's normal reload flow — it takes the weapon's reload
     * time and draws rounds from the reserve, exactly like a left-click reload.
     */
    private void triggerReloadIfGun(final Player player, final GamePlayer gp, final ItemStack item) {
        final WeaponType type = weaponItems.weaponOf(item);
        if (type == null || !type.isFirearm()) {
            return;
        }
        game.triggerLoadoutReload(player, gp, type);
    }
}
