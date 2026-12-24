package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.core.content.PerkType;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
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
                    ? TextNames.perk(perk, lang) + "已达到第 " + perk.maxTier() + " 阶。"
                    : TextNames.perk(perk, lang) + " is already at tier " + perk.maxTier() + ".",
                    NamedTextColor.YELLOW));
            case LOCKED -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "ULTIMATE PERK is locked — complete the 4/4 diamond armour set first.",
                    "终极增益尚未解锁——请先集齐 4/4 钻石套。"), NamedTextColor.RED));
            case DISABLED -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "The Ultimate Perk is disabled in the current game settings.",
                    "当前游戏设置未启用终极增益。"), NamedTextColor.RED));
            case INSUFFICIENT_GOLD -> {
                // 2026-12-20 screenshot ④: generic insufficient-gold line.
                M4Runtime.message(player, lang -> Component.text(GameFeedbackText.notEnoughGold(lang),
                        NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            case SLOTS_FULL -> {
                // Single-perk machines have no persistent menu to reopen: the
                // picker closes back to the game after replacement/cancel
                // (handle() would otherwise try to buy the same perk again).
                host.openPaidPerkReplacementMenu(player, gp, session, perk, null, null);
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
        if (perk.isTiered() && tier > 0) {
            player.sendMessage(Component.text(TextLang.isChinese(lang)
                    ? TextNames.perk(perk, lang) + "现在为第 " + tier + "/" + perk.maxTier() + " 阶。"
                    : TextNames.perk(perk, lang) + " is now tier " + tier + "/"
                            + perk.maxTier() + ".", NamedTextColor.GRAY));
        }
    }
}
