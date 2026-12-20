package io.github.zombiesaa.mark;

import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

/**
 * Door-marking tool: while a player has an active {@code /zm doormark} session,
 * every block they break is recorded (exact BlockData) as a body block of that
 * door, and the break is cancelled so the map is not damaged during capture.
 */
public final class MarkListener implements Listener {

    private final MarkManager marks;

    public MarkListener(final MarkManager marks) {
        this.marks = marks;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onBlockBreak(final BlockBreakEvent event) {
        final Player player = event.getPlayer();
        if (!marks.isCapturing(player)) {
            return;
        }
        final Block block = event.getBlock();
        final int count = marks.captureBlock(player, block);
        // Protect the map while marking: cancel the actual break.
        event.setCancelled(true);
        final String material = block.getType().name().toLowerCase(java.util.Locale.ROOT);
        player.sendActionBar(Component.text(TextLang.fmt(LocalizedText.lang(player),
                "Door [{0}] block #{1} = {2}",
                "门 [{0}] 方块 #{1} = {2}",
                marks.capturingDoor(player), count, material), NamedTextColor.AQUA));
    }
}
