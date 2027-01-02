package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.core.content.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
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
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "Hold the weapon you want to upgrade, then right-click again.",
                    "请手持要升级的武器，然后再次右键点击。"), NamedTextColor.RED));
            return;
        }
        final GameSession.UpgradeResult result = session.tryUpgradeWeapon(gp.getUuid(), held);
        switch (result.outcome()) {
            case UPGRADED -> {
                player.getInventory().setItem(player.getInventory().getHeldItemSlot(),
                        host.weaponItems.create(result.upgraded(), LocalizedText.lang(player)));
                // 2026-12-20 in-game chat screenshot:
                // "You have upgraded your Pistol to Ultimate!"
                player.sendMessage(upgradeMessage(held, result.upgraded(), LocalizedText.lang(player)));
                // 2026-12-20 user feedback: the original Ultimate upgrade plays
                // only the player level-up jingle, not the note-block purchase
                // ding, so the success branch replaces playPurchaseSound here.
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                host.game.refreshHud();
            }
            case MAX_TIER -> {
                if (session.isOverclockUnlocked()) {
                    handleOverclock(host, player, gp, session, held);
                    return;
                }
                M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                        "{0} is already at its maximum tier. (Overclock unlocks at RIP R106+)",
                        "{0}已达到最高阶。（RIP 第 106 回合后可在此进行超限强化）",
                        TextNames.weapon(held, lang)), NamedTextColor.YELLOW));
            }
            case NOT_UPGRADABLE -> M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                    "{0} cannot be upgraded.", "{0}无法升级。",
                    TextNames.weapon(held, lang)), NamedTextColor.YELLOW));
            case INSUFFICIENT_GOLD -> {
                // 2026-12-20 screenshot ④: every purchase machine now uses the
                // same generic insufficient-gold line in red.
                M4Runtime.message(player, lang -> Component.text(GameFeedbackText.notEnoughGold(lang),
                        NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "You cannot use the Ultimate Machine now.",
                    "你现在无法使用终极机器。"), NamedTextColor.RED));
        }
    }

    private void handleOverclock(final M4Runtime host, final Player player, final GamePlayer gp,
                                 final GameSession session, final WeaponType held) {
        final int heldSlot = player.getInventory().getHeldItemSlot();
        final GameSession.OverclockResult res = session.tryOverclockWeapon(gp.getUuid(), heldSlot, held, false);
        switch (res.outcome()) {
            case OVERCLOCKED -> {
                final String lang = LocalizedText.lang(player);
                player.getInventory().setItem(player.getInventory().getHeldItemSlot(),
                        host.weaponItems.create(held, lang, res.newLevel()));
                final int dmgPct = res.newLevel() * 15;
                final int ammoPct = res.newLevel() * 20;
                player.sendMessage(Component.text(TextLang.fmt(lang,
                        "Overclocked {0} to Tier {1}/3! (+{2}% DMG, +{3}% Mag & Reserve)",
                        "已将 {0} 超限强化至 {1}/3 阶！（伤害 +{2}%，弹匣与备弹上限 +{3}%）",
                        TextNames.weapon(held, lang), res.newLevel(), dmgPct, ammoPct),
                        NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
                player.playSound(player.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.9f, 1.25f);
                host.game.refreshHud();
            }
            case MAX_OVERCLOCK -> M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                    "{0} is already at maximum Overclock (III/III).",
                    "{0} 已达到最高超限强化（III/III）。",
                    TextNames.weapon(held, lang)), NamedTextColor.YELLOW));
            case INSUFFICIENT_GOLD -> {
                M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                        "Not enough Gold for Overclock! Required: {0} G",
                        "金币不足，超限强化需要 {0} 金币！",
                        res.cost()), NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "This weapon cannot be Overclocked.",
                    "该武器无法进行超限强化。"), NamedTextColor.YELLOW));
        }
    }

    /**
     * [remake] Ultimate Machine success line from the 2026-12-20 in-game chat
     * screenshot: {@code You have upgraded your <Weapon> to <Target>!}
     * (e.g. {@code You have upgraded your Pistol to Ultimate!}).
     * "You have upgraded your ", " to " and "!" are yellow; the held weapon
     * name and the reached tier are blue-purple ({@link NamedTextColor#LIGHT_PURPLE}),
     * the tier in bold. Target text comes from
     * {@link GameFeedbackText#ultimateUpgradeTarget(WeaponType)}: single-form
     * Ultimate families (Pistol/Rifle/Shotgun/Flamethrower/Zapper) read plain
     * {@code Ultimate}; the multi-tier Double Barrel Shotgun reads
     * {@code Ultimate I} / {@code Ultimate II} / {@code Ultimate III}; and the
     * Gold Digger / Rainbow Rifle / Puncher upgrades keep the upgraded form's
     * own display name so intermediate steps never claim to be Ultimate. The
     * old cost / remaining-gold sentence is replaced; the cost charged and
     * the returned UpgradeResult are unchanged.
     */
    static Component upgradeMessage(final WeaponType current, final WeaponType upgraded) {
        return upgradeMessage(current, upgraded, TextLang.EN);
    }

    /** task-49: localised Ultimate Machine success line (same colours/segments as EN). */
    static Component upgradeMessage(final WeaponType current, final WeaponType upgraded, final String lang) {
        final String target = GameFeedbackText.ultimateUpgradeTarget(upgraded, lang);
        if (TextLang.isChinese(lang)) {
            return Component.text("你已将你的", NamedTextColor.YELLOW)
                    .append(Component.text(TextNames.weapon(current, lang), NamedTextColor.LIGHT_PURPLE))
                    .append(Component.text("升级为", NamedTextColor.YELLOW))
                    .append(Component.text(target, NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD))
                    .append(Component.text("！", NamedTextColor.YELLOW));
        }
        return Component.text("You have upgraded your ", NamedTextColor.YELLOW)
                .append(Component.text(current.getDisplayName(), NamedTextColor.LIGHT_PURPLE))
                .append(Component.text(" to ", NamedTextColor.YELLOW))
                .append(Component.text(target, NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD))
                .append(Component.text("!", NamedTextColor.YELLOW));
    }
}
