package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import org.bukkit.entity.Player;

/**
 * Records one fired projectile / trigger shot for the end-of-game summary rows
 * ({@code Shot Accuracy - N%} / {@code Headshot Rate - N%}).
 *
 * <p>Static by design: every weapon behavior already receives its
 * {@link WeaponContext}, so no extra port method is needed and lightweight
 * behaviour-test contexts (which may return a null session) stay valid.</p>
 */
final class ShotStats {
    private ShotStats() {
    }

    /**
     * @param hit      true when the shot connected with at least one zombie
     * @param headshot the landed shot's critical/headshot flag
     */
    static void record(final WeaponContext ctx, final Player player,
                       final boolean hit, final boolean headshot) {
        if (ctx == null || player == null) {
            return;
        }
        final GameSession session = ctx.session();
        if (session == null) {
            return;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp != null) {
            gp.recordShot(hit, headshot);
        }
    }
}
