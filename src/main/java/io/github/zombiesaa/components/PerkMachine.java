package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.map.ComponentDefinition;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Perk Machine: sells one configured AA Bumper Cars perk (Speed, Frozen
 * Bullets, Quick Fire, Quick Revive, Extra Health tiers). Requires power.
 */
public final class PerkMachine implements MachineHandler {
    @Override
    public void handle(final M4Runtime host, final Player player, final GamePlayer gp,
                       final GameSession session, final ComponentDefinition definition) {
        final PerkType perk = PerkType.byId(definition.perkId());
        if (perk == null) {
            M4Runtime.message(player, "This Perk machine is misconfigured.", NamedTextColor.RED);
            return;
        }
        if (definition.requiresPower() && !session.isPowerOn()) {
            M4Runtime.message(player, "Power is off — activate the Power Switch first.", NamedTextColor.RED);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        final GameSession.PerkPurchaseResult result = session.tryBuyPerk(gp.getUuid(), perk);
        switch (result.outcome()) {
            case PURCHASED -> {
                host.game.syncPerkEffects(player, gp);
                final String tier = perk == PerkType.EXTRA_HEALTH
                        ? " (" + result.tier() + "/" + PerkType.MAX_EXTRA_HEALTH_TIER + ")" : "";
                M4Runtime.message(player, "Bought " + perk.getDisplayName() + tier + " for " + result.cost()
                        + " G (" + result.remainingGold() + " G left).", NamedTextColor.GREEN);
                M4Runtime.playPurchaseSound(player);
                host.game.refreshHud();
            }
            case ALREADY_OWNED -> M4Runtime.message(player, perk.getDisplayName() + " is already owned.",
                    NamedTextColor.YELLOW);
            case MAX_TIER -> M4Runtime.message(player, "Extra Health is already at tier "
                    + PerkType.MAX_EXTRA_HEALTH_TIER + ".", NamedTextColor.YELLOW);
            case INSUFFICIENT_GOLD -> {
                M4Runtime.message(player, perk.getDisplayName() + " costs " + result.cost()
                        + " G (you have " + result.remainingGold() + " G).", NamedTextColor.RED);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, "You cannot buy that perk now.", NamedTextColor.RED);
        }
    }
}
