package io.github.zombiesaa.platform;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared styling for item tooltip lore lines.
 *
 * <p>Minecraft renders item lore in italic by default. Every lore line built by
 * this plugin must explicitly disable {@link TextDecoration#ITALIC} so the
 * tooltip is shown in normal (upright) text. Only lore goes through this
 * helper: item display names, titles, chat messages and holograms are not
 * affected by the vanilla italic lore default and stay untouched.</p>
 */
public final class ItemLore {
    private ItemLore() {
    }

    /**
     * Returns {@code line} with italic explicitly turned off. Using
     * {@code decoration} (not {@code decorationIfAbsent}) also overrides any
     * inherited italic state, matching the request that all lore is upright.
     */
    public static Component plain(final Component line) {
        return line.decoration(TextDecoration.ITALIC, false);
    }

    /**
     * Returns a copy of {@code lines} with italic explicitly turned off on
     * every line, preserving order and line count (blank lines included).
     */
    public static List<Component> plain(final List<Component> lines) {
        final List<Component> out = new ArrayList<>(lines.size());
        for (final Component line : lines) {
            out.add(plain(line));
        }
        return List.copyOf(out);
    }
}
