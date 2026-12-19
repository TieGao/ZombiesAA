package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameFeedbackText;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.map.ComponentDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Perk Machine: sells one configured AA Bumper Cars perk (Speed, Frozen
 * Bullets, Quick Fire, Fast Revive, Extra Health tiers). Requires power.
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
                // 2026-12-20 in-game chat screen: "You activated <Perk> Perk!"
                sendActivated(player, perk, result.tier());
                M4Runtime.playPurchaseSound(player);
                host.game.refreshHud();
            }
            case ALREADY_OWNED -> M4Runtime.message(player, perk.getDisplayName() + " is already owned.",
                    NamedTextColor.YELLOW);
            case MAX_TIER -> M4Runtime.message(player, "Extra Health is already at tier "
                    + PerkType.MAX_EXTRA_HEALTH_TIER + ".", NamedTextColor.YELLOW);
            case INSUFFICIENT_GOLD -> {
                // 2026-12-20 screenshot ④: generic insufficient-gold line.
                M4Runtime.message(player, GameFeedbackText.NOT_ENOUGH_GOLD, NamedTextColor.RED);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, "You cannot buy that perk now.", NamedTextColor.RED);
        }
    }

    /**
     * [remake] Perk purchase-success line from the 2026-12-20 in-game chat
     * screen: {@code You activated <Perk> Perk!} — "You activated " and "!" in
     * yellow, the perk name + " Perk" in bold blue. Shared by the single-perk
     * machine and the Perk Vending Machine menu.
     */
    static Component activatedMessage(final PerkType perk) {
        return Component.text("You activated ", NamedTextColor.YELLOW)
                .append(Component.text(perk.getDisplayName() + " Perk", NamedTextColor.BLUE,
                        TextDecoration.BOLD))
                .append(Component.text("!", NamedTextColor.YELLOW));
    }

    /**
     * Sends the success line to the buyer. Extra Health keeps its tier number
     * on a second gray line ("Extra Health is now tier N/10.") so the main
     * sentence stays exactly the original "You activated <Perk> Perk!" format.
     */
    static void sendActivated(final Player player, final PerkType perk, final int tier) {
        if (player == null) {
            return;
        }
        player.sendMessage(activatedMessage(perk));
        if (perk == PerkType.EXTRA_HEALTH && tier > 0) {
            player.sendMessage(Component.text("Extra Health is now tier " + tier + "/"
                    + PerkType.MAX_EXTRA_HEALTH_TIER + ".", NamedTextColor.GRAY));
        }
    }
}
