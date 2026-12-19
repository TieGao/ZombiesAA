package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.weapon.WeaponType;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Ultimate Machine: upgrades the weapon in the player's main hand one tier for
 * 1500 G. Each family has its own chain (e.g. Gold Digger I-V, Rainbow Rifle
 * I-III, DBSG I-III); already-maxed or non-upgradable items are refused
 * without charging. Puncher (melee) is upgradable too.
 */
public final class UltimateMachine implements MachineHandler {
    @Override
    public void handle(final M4Runtime host, final Player player, final GamePlayer gp,
                       final GameSession session, final ComponentDefinition definition) {
        final WeaponType held = host.weaponItems.weaponOf(player.getInventory().getItemInMainHand());
        if (held == null) {
            M4Runtime.message(player, "Hold the weapon you want to upgrade, then right-click again.", NamedTextColor.RED);
            return;
        }
        final GameSession.UpgradeResult result = session.tryUpgradeWeapon(gp.getUuid(), held);
        switch (result.outcome()) {
            case UPGRADED -> {
                player.getInventory().setItem(player.getInventory().getHeldItemSlot(),
                        host.weaponItems.create(result.upgraded()));
                M4Runtime.message(player, "Upgraded " + held.getDisplayName() + " -> " + result.upgraded().getDisplayName()
                        + " for " + result.cost() + " G (" + result.remainingGold() + " G left).",
                        NamedTextColor.GREEN);
                M4Runtime.playPurchaseSound(player);
                host.game.refreshHud();
            }
            case MAX_TIER -> M4Runtime.message(player, held.getDisplayName() + " is already at its maximum tier.",
                    NamedTextColor.YELLOW);
            case NOT_UPGRADABLE -> M4Runtime.message(player, held.getDisplayName() + " cannot be upgraded.",
                    NamedTextColor.YELLOW);
            case INSUFFICIENT_GOLD -> {
                M4Runtime.message(player, "Upgrading " + held.getDisplayName() + " costs " + result.cost()
                        + " G (you have " + result.remainingGold() + " G).", NamedTextColor.RED);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, "You cannot use the Ultimate Machine now.", NamedTextColor.RED);
        }
    }
}
