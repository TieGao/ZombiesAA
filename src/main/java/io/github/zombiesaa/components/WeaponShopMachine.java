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
 * {@code weapon: rifle} or {@code weapon: shotgun}). Two branches:
 *
 * <ul>
 *   <li><b>Family not owned</b> — buys the family's base gun for the configured
 *       price (500 G by default / in {@code maps/aa.yml}): checks for a free
 *       gun hotbar slot first (same predicate as
 *       {@code DebugCommands.debugGiveWeapon}), charges through
 *       {@link GameSession#tryBuyWeapon}, places the tagged item and creates
 *       the {@code GamePlayer} weapon state (full magazine/reserve).</li>
 *   <li><b>Family already owned</b> — refills the ammo of every owned weapon
 *       state of that family for the round-dependent price shared with the
 *       generic Ammo Refill point ({@link AmmoRefillRules#costForRound(int)}:
 *       400/500/600 G). If everything is already full nothing is charged.</li>
 * </ul>
 *
 * <p>Insufficient gold, no free gun slot and already-full weapons are reported
 * clearly and never charge or overwrite anything.</p>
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
        // Ownership is read from the actual inventory items of the family:
        // owning any form (base, Ultimate or another upgraded tier) counts.
        final List<WeaponState> ownedFamily = new ArrayList<>();
        for (final ItemStack item : player.getInventory().getContents()) {
            final WeaponType type = host.weaponItems.weaponOf(item);
            if (type != null && type.getFamily() == base.getFamily()) {
                final WeaponState state = gp.getWeapon(type);
                if (state != null && !ownedFamily.contains(state)) {
                    ownedFamily.add(state);
                }
            }
        }
        if (ownedFamily.isEmpty()) {
            buyBase(host, player, gp, session, definition, base);
        } else {
            refillOwned(host, player, gp, session, base, ownedFamily);
        }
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

    private void refillOwned(final M4Runtime host, final Player player, final GamePlayer gp,
                             final GameSession session, final WeaponType base,
                             final List<WeaponState> ownedFamily) {
        final String familyName = base.getFamily().getDisplayName();
        final List<WeaponState> toRefill = new ArrayList<>();
        for (final WeaponState state : ownedFamily) {
            if (AmmoRefillRules.needsRefill(state)) {
                toRefill.add(state);
            }
        }
        if (toRefill.isEmpty()) {
            M4Runtime.message(player, "Your " + familyName + " is already fully loaded.",
                    NamedTextColor.YELLOW);
            return;
        }
        final int round = session.getRound();
        final long cost = AmmoRefillRules.costForRound(round);
        if (!gp.spendGold(cost)) {
            M4Runtime.message(player, "Refilling " + familyName + " costs " + cost + " G in round "
                    + round + " (you have " + gp.getGold() + " G).", NamedTextColor.RED);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        for (final WeaponState state : ownedFamily) {
            state.refill();
        }
        M4Runtime.message(player, "Ammo Refill: your " + familyName + " is fully reloaded for " + cost
                + " G (round " + round + "; " + gp.getGold() + " G left).", NamedTextColor.GREEN);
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
