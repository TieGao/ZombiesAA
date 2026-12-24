package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.ComponentDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Power Switch: activates this session's power once; Perk machines check
 * {@code session.isPowerOn()} before selling.
 */
public final class PowerSwitchMachine implements MachineHandler {
    @Override
    public void handle(final M4Runtime host, final Player player, final GamePlayer gp,
                       final GameSession session, final ComponentDefinition definition) {
        final GameSession.PowerSwitchOutcome outcome = session.activatePower();
        switch (outcome) {
            case ACTIVATED -> {
                M4Runtime.broadcast(session, lang -> Component.text(TextLang.pick(lang,
                        "Power activated — Perk machines are now online!",
                        "电源已开启——增益机器现已上线！"), NamedTextColor.GREEN));
                player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.2f);
                host.game.refreshHud();
            }
            case ALREADY_ON -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "The Power Switch is already on.",
                    "电源开关已经开启。"), NamedTextColor.YELLOW));
            case NOT_RUNNING -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "The game is not running.", "游戏未在进行中。"), NamedTextColor.RED));
        }
    }
}
