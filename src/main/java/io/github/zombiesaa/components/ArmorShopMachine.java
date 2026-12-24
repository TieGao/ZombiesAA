package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.map.ComponentDefinition;
import net.kyori.adventure.text.Component;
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
                M4Runtime.message(player, lang -> Component.text(GameFeedbackText.armorPurchaseLine(
                        TextNames.armorPurchase(result.tier(), lang), lang), NamedTextColor.GREEN));
                M4Runtime.playPurchaseSound(player);
                host.game.refreshHud();
            }
            case MAX_TIER -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "Diamond armor is already complete.",
                    "钻石护甲已经集齐。"), NamedTextColor.YELLOW));
            case INSUFFICIENT_GOLD -> {
                // 2026-12-20 screenshot ④: all purchase machines share the same
                // generic red insufficient-gold line.
                M4Runtime.message(player, lang -> Component.text(GameFeedbackText.notEnoughGold(lang),
                        NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "You cannot use the armor shop now.",
                    "你现在无法使用护甲商店。"), NamedTextColor.RED));
        }
    }
}
