package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.map.ComponentDefinition;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Armor Shop: buys the next AA armor ladder tier (sequential, no skipping)
 * and equips the matching set on the player.
 */
public final class ArmorShopMachine implements MachineHandler {
    @Override
    public void handle(final M4Runtime host, final Player player, final GamePlayer gp,
                       final GameSession session, final ComponentDefinition definition) {
        final GameSession.ArmorPurchaseResult result = session.tryBuyNextArmor(gp.getUuid());
        switch (result.outcome()) {
            case PURCHASED -> {
                host.applyArmor(player, gp);
                M4Runtime.message(player, "Bought " + result.tier().getDisplayName() + " for " + result.cost()
                        + " G (" + result.remainingGold() + " G left).", NamedTextColor.GREEN);
                M4Runtime.playPurchaseSound(player);
                host.game.refreshHud();
            }
            case MAX_TIER -> M4Runtime.message(player, "Diamond armor is already complete.", NamedTextColor.YELLOW);
            case INSUFFICIENT_GOLD -> {
                final ArmorTier next = result.tier();
                M4Runtime.message(player, "Next armor: " + (next == null ? "?" : next.getDisplayName())
                        + " — need " + result.cost() + " G (you have " + result.remainingGold() + " G).",
                        NamedTextColor.RED);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, "You cannot use the armor shop now.", NamedTextColor.RED);
        }
    }
}
