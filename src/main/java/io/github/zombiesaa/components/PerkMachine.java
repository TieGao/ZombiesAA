package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameFeedbackText;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.i18n.TextNames;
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
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "This Perk machine is misconfigured.",
                    "这台增益机器配置有误。"), NamedTextColor.RED));
            return;
        }
        if (definition.requiresPower() && !session.isPowerOn()) {
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "Power is off — activate the Power Switch first.",
                    "电源未开启——请先激活电源开关。"), NamedTextColor.RED));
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
            case ALREADY_OWNED -> M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                    "{0} is already owned.", "你已拥有{0}。", TextNames.perk(perk, lang)),
                    NamedTextColor.YELLOW));
            case MAX_TIER -> M4Runtime.message(player, lang -> Component.text(TextLang.isChinese(lang)
                    ? "额外生命已达到第 " + PerkType.MAX_EXTRA_HEALTH_TIER + " 阶。"
                    : "Extra Health is already at tier " + PerkType.MAX_EXTRA_HEALTH_TIER + ".",
                    NamedTextColor.YELLOW));
            case INSUFFICIENT_GOLD -> {
                // 2026-12-20 screenshot ④: generic insufficient-gold line.
                M4Runtime.message(player, lang -> Component.text(GameFeedbackText.notEnoughGold(lang),
                        NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "You cannot buy that perk now.",
                    "你现在无法购买该增益。"), NamedTextColor.RED));
        }
    }

    /**
     * [remake] Perk purchase-success line from the 2026-12-20 in-game chat
     * screen: {@code You activated <Perk> Perk!} — "You activated " and "!" in
     * yellow, the perk name + " Perk" in bold blue. Shared by the single-perk
     * machine and the Perk Vending Machine menu.
     */
    static Component activatedMessage(final PerkType perk) {
        return activatedMessage(perk, TextLang.EN);
    }

    /** task-49: localised success line; colours/structure mirror the EN original. */
    static Component activatedMessage(final PerkType perk, final String lang) {
        if (TextLang.isChinese(lang)) {
            return Component.text("你激活了", NamedTextColor.YELLOW)
                    .append(Component.text(TextNames.perk(perk, lang) + "增益", NamedTextColor.BLUE,
                            TextDecoration.BOLD))
                    .append(Component.text("！", NamedTextColor.YELLOW));
        }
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
        final String lang = LocalizedText.lang(player);
        player.sendMessage(activatedMessage(perk, lang));
        if (perk == PerkType.EXTRA_HEALTH && tier > 0) {
            player.sendMessage(Component.text(TextLang.isChinese(lang)
                    ? "额外生命现在为第 " + tier + "/" + PerkType.MAX_EXTRA_HEALTH_TIER + " 阶。"
                    : "Extra Health is now tier " + tier + "/"
                            + PerkType.MAX_EXTRA_HEALTH_TIER + ".", NamedTextColor.GRAY));
        }
    }
}
