package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Park Entrance weapon shop ({@code weapon_shop}, configured with
 * {@code weapon: rifle} or {@code weapon: shotgun}). Two branches, decided
 * only from the clicking player's own inventory (purchases are never shared
 * between players):
 *
 * <ul>
 *   <li><b>Family not owned by this player</b> — buys the family's base gun
 *       for the configured price (500 G by default / in {@code maps/aa.yml}):
 *       checks for a free gun hotbar slot first (same predicate as
 *       {@code DebugCommands.debugGiveWeapon}), charges through
 *       {@link GameSession#tryBuyWeapon}, places the tagged item and creates
 *       the {@code GamePlayer} weapon state (full magazine/reserve).</li>
 *   <li><b>Family already owned by this player</b> — 2026-12-19 latest
 *       feedback ("霰弹枪/步枪购买后在对应位置 refill 的 cost 为 400"): the
 *       player must be holding a form of this shop's family; only that held
 *       weapon is refilled (magazine + reserve) for the fixed
 *       {@link AmmoRefillRules#WEAPON_SHOP_REFILL_COST} (400 G), never the
 *       round-dependent generic Ammo Refill price. An empty hand or another
 *       family is told to hold the gun and is not charged; an already-full
 *       held weapon costs nothing.</li>
 * </ul>
 *
 * <p>Insufficient gold, no free gun slot and already-full weapons are reported
 * clearly and never charge or overwrite anything. Everything here touches only
 * the clicking player's own gold, inventory and weapon states.</p>
 */
public final class WeaponShopMachine implements MachineHandler {
    @Override
    public void handle(final M4Runtime host, final Player player, final GamePlayer gp,
                       final GameSession session, final ComponentDefinition definition) {
        final WeaponType base = WeaponType.byId(definition.weaponId());
        if (!WeaponShopRules.isShopWeapon(base)) {
            M4Runtime.message(player, "This weapon shop is misconfigured.", NamedTextColor.RED);
            return;
        }
        // Ownership is read from the actual inventory items of the clicking
        // player only: owning any form of the shop's family (base, Ultimate or
        // another upgraded tier) counts, and another player's purchase can
        // never affect this decision.
        final List<WeaponType> ownInventoryTypes = new ArrayList<>();
        for (final ItemStack item : player.getInventory().getContents()) {
            final WeaponType type = host.weaponItems.weaponOf(item);
            if (type != null) {
                ownInventoryTypes.add(type);
            }
        }
        if (!WeaponShopRules.ownsFamily(base, ownInventoryTypes)) {
            buyBase(host, player, gp, session, definition, base);
            return;
        }
        // The player owns the family: only the form held in the main hand is
        // refilled. Empty hand / other family → ask to hold it, charge nothing.
        final WeaponType heldType = host.weaponItems.weaponOf(
                player.getInventory().getItemInMainHand());
        final WeaponType held = WeaponShopRules.heldFamilyForm(base, heldType);
        if (held == null) {
            M4Runtime.message(player, "Hold your " + base.getFamily().getDisplayName()
                    + " to refill it here.", NamedTextColor.YELLOW);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        refillHeld(host, player, gp, held);
    }

    private void buyBase(final M4Runtime host, final Player player, final GamePlayer gp,
                         final GameSession session, final ComponentDefinition definition,
                         final WeaponType base) {
        final int slot = findFreeGunSlot(host, player);
        if (slot < 0) {
            M4Runtime.message(player, "No free gun slot for " + base.getDisplayName()
                    + " — free one of gun slots 2–4 first.", NamedTextColor.YELLOW);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        final long cost = definition.cost();
        final GameSession.WeaponPurchaseResult result = session.tryBuyWeapon(gp.getUuid(), base, cost);
        switch (result.outcome()) {
            case PURCHASED -> {
                player.getInventory().setItem(slot, host.weaponItems.create(base));
                M4Runtime.message(player, "Bought " + base.getDisplayName() + " for " + result.cost()
                        + " G (" + result.remainingGold() + " G left).", NamedTextColor.GREEN);
                M4Runtime.playPurchaseSound(player);
                host.game.refreshHud();
            }
            case INSUFFICIENT_GOLD -> {
                M4Runtime.message(player, base.getDisplayName() + " costs " + result.cost()
                        + " G (you have " + result.remainingGold() + " G).", NamedTextColor.RED);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, "You cannot buy that weapon now.", NamedTextColor.RED);
        }
    }

    /**
     * Refills only {@code heldType} — the family form in the player's main
     * hand — for the fixed {@link AmmoRefillRules#WEAPON_SHOP_REFILL_COST}
     * (400 G). Other owned forms of the same family are left untouched.
     */
    private void refillHeld(final M4Runtime host, final Player player, final GamePlayer gp,
                            final WeaponType heldType) {
        final WeaponState state = gp.getWeapon(heldType);
        if (!AmmoRefillRules.needsRefill(state)) {
            M4Runtime.message(player, "Your " + heldType.getDisplayName() + " is already fully loaded.",
                    NamedTextColor.YELLOW);
            return;
        }
        final long cost = AmmoRefillRules.WEAPON_SHOP_REFILL_COST;
        if (!gp.spendGold(cost)) {
            M4Runtime.message(player, "Refilling your " + heldType.getDisplayName() + " at this shop costs "
                    + cost + " G (you have " + gp.getGold() + " G).", NamedTextColor.RED);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        state.refill();
        M4Runtime.message(player, "Ammo Refill: your " + heldType.getDisplayName() + " is fully reloaded for "
                + cost + " G (" + gp.getGold() + " G left).", NamedTextColor.GREEN);
        M4Runtime.playPurchaseSound(player);
        host.game.refreshHud();
    }

    /**
     * First gun hotbar slot (2–4) with no firearm in it, following the
     * {@code DebugCommands.debugGiveWeapon} free-slot rule, or {@code -1} when
     * all three gun slots already hold firearms.
     */
    private static int findFreeGunSlot(final M4Runtime host, final Player player) {
        for (int slot = HotbarLayout.FIRST_GUN_SLOT; slot <= HotbarLayout.LAST_GUN_SLOT; slot++) {
            final WeaponType existing = host.weaponItems.weaponOf(player.getInventory().getItem(slot));
            if (existing == null || !existing.isFirearm()) {
                return slot;
            }
        }
        return -1;
    }
}
