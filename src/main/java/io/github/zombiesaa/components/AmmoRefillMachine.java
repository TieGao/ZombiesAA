package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Park Entrance generic Ammo Refill point ({@code ammo_refill}): fully refills
 * (magazine + reserve) every owned firearm except the Rifle and Shotgun
 * families, for the round-dependent price from
 * {@link AmmoRefillRules#costForRound(int)} (R1–20 = 400 G, R21–40 = 500 G,
 * R41+ = 600 G). Pistol forms and every Lucky-Chest / Ultimate / upgraded gun
 * of the covered families are included; Ultimate Rifle and Ultimate Shotgun
 * belong to the excluded families and are left to their own shops.
 *
 * <p>Nothing is charged when the player owns no eligible firearm or when every
 * eligible firearm is already fully loaded; insufficient gold is refused
 * without refilling anything.</p>
 */
public final class AmmoRefillMachine implements MachineHandler {
    @Override
    public void handle(final M4Runtime host, final Player player, final GamePlayer gp,
                       final GameSession session, final ComponentDefinition definition) {
        // Owned = the tagged weapon item is actually in the player's inventory.
        final Map<WeaponType, WeaponState> eligible = new LinkedHashMap<>();
        for (final ItemStack item : player.getInventory().getContents()) {
            final WeaponType type = host.weaponItems.weaponOf(item);
            if (AmmoRefillRules.isEligible(type)) {
                eligible.put(type, gp.getWeapon(type));
            }
        }
        if (eligible.isEmpty()) {
            M4Runtime.message(player, "No eligible firearms to refill — the Rifle and Shotgun "
                    + "families have their own ammo shops.", NamedTextColor.YELLOW);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        final List<WeaponState> toRefill = new ArrayList<>();
        for (final WeaponState state : eligible.values()) {
            if (AmmoRefillRules.needsRefill(state)) {
                toRefill.add(state);
            }
        }
        if (toRefill.isEmpty()) {
            M4Runtime.message(player, "Your eligible firearms are already fully loaded.",
                    NamedTextColor.YELLOW);
            return;
        }
        final int round = session.getRound();
        final long cost = AmmoRefillRules.costForRound(round);
        if (!gp.spendGold(cost)) {
            M4Runtime.message(player, "Ammo Refill costs " + cost + " G in round " + round
                    + " (you have " + gp.getGold() + " G).", NamedTextColor.RED);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        for (final WeaponState state : toRefill) {
            state.refill();
        }
        M4Runtime.message(player, "Ammo Refill: " + toRefill.size() + " firearm(s) fully reloaded for "
                + cost + " G (round " + round + "; " + gp.getGold() + " G left).", NamedTextColor.GREEN);
        M4Runtime.playPurchaseSound(player);
        host.game.refreshHud();
    }
}
