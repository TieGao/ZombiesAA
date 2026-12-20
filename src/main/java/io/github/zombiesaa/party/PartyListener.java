package io.github.zombiesaa.party;

import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

public final class PartyListener implements Listener {
    private final PartyManager partyManager;

    public PartyListener(final PartyManager partyManager) {
        this.partyManager = partyManager;
    }

    @EventHandler
    public void onPlayerQuit(final PlayerQuitEvent event) {
        final String name = event.getPlayer().getName();
        final PartyManager.QuitOutcome outcome = partyManager.onQuit(event.getPlayer().getUniqueId());
        if (!outcome.wasInParty()) return;
        for (final UUID member : outcome.remaining()) {
            final Player online = Bukkit.getPlayer(member);
            if (online == null) continue;
            online.sendMessage(Component.text(TextLang.fmt(LocalizedText.lang(online),
                    "{0} left the party.", "{0} 离开了队伍。", name), NamedTextColor.YELLOW));
            if (outcome.dissolved()) {
                online.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(online),
                        "Your party has been disbanded.", "你的队伍已解散。"), NamedTextColor.YELLOW));
            } else if (member.equals(outcome.newLeader())) {
                online.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(online),
                        "You are now the party leader.", "你现在是队长。"), NamedTextColor.GREEN));
            }
        }
    }
}
