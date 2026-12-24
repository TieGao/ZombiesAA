package io.github.zombiesaa.game;
import io.github.zombiesaa.core.session.GamePlayer;

import io.github.zombiesaa.core.content.ArmorTier;

/** Test-only bridge for package-private {@link GamePlayer} state used by split suites. */
public final class GamePlayerTestSupport {
    private GamePlayerTestSupport() {
    }

    public static void setArmorTier(final GamePlayer player, final ArmorTier tier) {
        player.setArmorTier(tier);
    }
}
