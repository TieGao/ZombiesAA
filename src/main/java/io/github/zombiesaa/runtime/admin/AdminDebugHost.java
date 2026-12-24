package io.github.zombiesaa.runtime.admin;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime;
import io.github.zombiesaa.runtime.GameContext;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;

/**
 * Narrow operations host for {@link AdminDebugService} (R4-05).
 *
 * <p>Everything that is plain live state is read through the P3 read-only
 * {@link GameContext} port. The extra methods below are the protected
 * operations the old {@code DebugCommands} inherited from the runtime chain
 * ({@code refreshHud}, {@code syncPerkEffects}, window/round/down/feedback
 * helpers). They are implemented once by {@code GameManager} as thin
 * delegates to the existing runtime methods: no state is copied, cached or
 * re-created, and no protected field is made public.</p>
 */
public interface AdminDebugHost extends GameContext {

    /** Re-renders the HUD through the existing {@code HudManager.updateHud()} path. */
    void refreshHud();

    /** Applies perk effects through the existing {@code HudManager.syncPerkEffects} path. */
    void syncPerkEffects(Player player, GamePlayer gp);

    /** Transient action-bar feedback ({@code RuntimeSupport.feedback(Player, String, NamedTextColor)}). */
    void feedback(Player player, String message, NamedTextColor color);

    /** Online participants of the current session ({@code RuntimeSupport.onlineParticipants()}). */
    List<Player> onlineParticipants();

    /** Jumps to a round through the normal wave-scheduler path ({@code ZombieManager.jumpToRound(int)}). */
    boolean jumpToRound(int roundNumber);

    /** Downs a player through the normal down path ({@code ZombieManager.downPlayer(Player)}). */
    void downPlayer(Player player);

    /** Breaks one board through the normal window path ({@code MapRuntime.breakWindowBoardAt}). */
    boolean breakWindowBoardAt(WindowRuntime runtime, int index);

    /**
     * Live read-only view of the window runtimes, keyed by window id. Never a
     * copy; callers must not mutate it.
     */
    Map<String, WindowRuntime> windowRuntimes();

    /** Session-credited damage delivery ({@code RuntimeSupport.damageZombieFromSession}). */
    void damageZombieFromSession(LivingEntity target, Player attacker, double amount);
}
