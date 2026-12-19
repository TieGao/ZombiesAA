package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.map.ComponentDefinition;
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
                M4Runtime.broadcast(session, "Power activated — Perk machines are now online!", NamedTextColor.GREEN);
                player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.2f);
                host.game.refreshHud();
            }
            case ALREADY_ON -> M4Runtime.message(player, "The Power Switch is already on.", NamedTextColor.YELLOW);
            case NOT_RUNNING -> M4Runtime.message(player, "The game is not running.", NamedTextColor.RED);
        }
    }
}
