package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Park Entrance generic Ammo Refill point ({@code ammo_refill}).
 *
 * <p>2026-12-19 latest feedback ("Individual Weapon Refill" / "Flat Rate
 * Across Weapons"): the player must <b>hold the firearm they want refilled</b>
 * and only that one weapon state is refilled (magazine + reserve). Any
 * firearm family and upgrade tier is accepted — the old Rifle/Shotgun
 * exclusion is gone — and the price depends only on the round:
 * {@link AmmoRefillRules#costForRound(int)} (R1–20 = 400 G, R21–40 = 500 G,
 * R41+ = 600 G).</p>
 *
 * <p>Empty hand, melee or a placeholder item → {@code "Hold the weapon you
 * want to refill."} and nothing is charged; an already-full held weapon costs
 * nothing; insufficient gold is refused without changing the weapon or the
 * gold.</p>
 */
public final class AmmoRefillMachine implements MachineHandler {
    @Override
    public void handle(final M4Runtime host, final Player player, final GamePlayer gp,
                       final GameSession session, final ComponentDefinition definition) {
        // Only the tagged firearm in the main hand is refilled; empty hand,
        // melee (Knife/Puncher) and untagged placeholder items have no target.
        final WeaponType heldType = host.weaponItems.weaponOf(
                player.getInventory().getItemInMainHand());
        final WeaponState held = AmmoRefillRules.heldRefillTarget(heldType, gp);
        if (held == null) {
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "Hold the weapon you want to refill.",
                    "请手持你要补充弹药的武器。"), NamedTextColor.YELLOW));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        if (!AmmoRefillRules.needsRefill(held)) {
            M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                    "{0} is already fully loaded.", "{0}已经装满弹药了。",
                    TextNames.weapon(heldType, lang)), NamedTextColor.YELLOW));
            return;
        }
        final int round = session.getRound();
        final long cost = AmmoRefillRules.costForRound(round);
        if (!gp.spendGold(cost)) {
            // 2026-12-20 screenshot ④: generic insufficient-gold line.
            M4Runtime.message(player, lang -> Component.text(GameFeedbackText.notEnoughGold(lang),
                    NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        held.refill();
        M4Runtime.message(player, lang -> Component.text(GameFeedbackText.ammoRefillLine(
                TextNames.weapon(heldType, lang), lang), NamedTextColor.GREEN));
        M4Runtime.playPurchaseSound(player);
        host.game.refreshHud();
    }
}
