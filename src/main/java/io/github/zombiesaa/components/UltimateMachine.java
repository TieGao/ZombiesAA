package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameFeedbackText;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.weapon.WeaponType;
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
            M4Runtime.message(player, "Hold the weapon you want to upgrade, then right-click again.", NamedTextColor.RED);
            return;
        }
        final GameSession.UpgradeResult result = session.tryUpgradeWeapon(gp.getUuid(), held);
        switch (result.outcome()) {
            case UPGRADED -> {
                player.getInventory().setItem(player.getInventory().getHeldItemSlot(),
                        host.weaponItems.create(result.upgraded()));
                // 2026-12-20 in-game chat screenshot:
                // "You have upgraded your Pistol to Ultimate!"
                player.sendMessage(upgradeMessage(held, result.upgraded()));
                // 2026-12-20 user feedback: the original Ultimate upgrade plays
                // only the player level-up jingle, not the note-block purchase
                // ding, so the success branch replaces playPurchaseSound here.
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                host.game.refreshHud();
            }
            case MAX_TIER -> M4Runtime.message(player, held.getDisplayName() + " is already at its maximum tier.",
                    NamedTextColor.YELLOW);
            case NOT_UPGRADABLE -> M4Runtime.message(player, held.getDisplayName() + " cannot be upgraded.",
                    NamedTextColor.YELLOW);
            case INSUFFICIENT_GOLD -> {
                // 2026-12-20 screenshot ④: every purchase machine now uses the
                // same generic insufficient-gold line in red.
                M4Runtime.message(player, GameFeedbackText.NOT_ENOUGH_GOLD, NamedTextColor.RED);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, "You cannot use the Ultimate Machine now.", NamedTextColor.RED);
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
        final String target = GameFeedbackText.ultimateUpgradeTarget(upgraded);
        return Component.text("You have upgraded your ", NamedTextColor.YELLOW)
                .append(Component.text(current.getDisplayName(), NamedTextColor.LIGHT_PURPLE))
                .append(Component.text(" to ", NamedTextColor.YELLOW))
                .append(Component.text(target, NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD))
                .append(Component.text("!", NamedTextColor.YELLOW));
    }
}
