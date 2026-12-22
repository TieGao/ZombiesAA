package io.github.zombiesaa.zombie;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Keeps the Ghast's Dinnerbone custom name (which the vanilla client renderer
 * requires for its upside-down model) from ever being drawn as a name tag.
 *
 * <p>Why a team: in Minecraft 26.2, {@code MobRenderer.shouldShowName} first
 * calls {@code LivingEntityRenderer.shouldShowName}; a team whose
 * {@code NAME_TAG_VISIBILITY} is {@code NEVER} makes that method return false
 * before the {@code hasCustomName && crosshairPickEntity == entity} aimed-at
 * path can show the name. {@code CustomNameVisible=false} alone is not enough.</p>
 *
 * <p>Why every scoreboard: the game gives each player a private per-player HUD
 * scoreboard ({@code PlayerHud}), so a team on only the main scoreboard would
 * never reach those clients. {@link #hide(Entity)} therefore updates the main
 * board and every online player's currently active board, and
 * {@code PlayerHud}'s constructor calls {@link #applyTo(Scoreboard)} so a
 * player who joins/rejoins while a Ghast is alive still gets the team. All
 * methods run on the server thread.</p>
 */
public final class HiddenNameTagTeams {
    /** Team name on the main board and on every per-player HUD board. */
    public static final String TEAM_NAME = "aa_no_names";

    /** Scoreboard entries of live entities whose name tag must stay hidden. */
    private static final Set<String> HIDDEN_ENTRIES = new LinkedHashSet<>();

    private HiddenNameTagTeams() {
    }

    /** Registers {@code entity} as hidden and applies the team to every active board. */
    public static void hide(final Entity entity) {
        if (entity == null) {
            return;
        }
        final String entry = entity.getScoreboardEntryName();
        if (entry == null || entry.isEmpty()) {
            return;
        }
        HIDDEN_ENTRIES.add(entry);
        final ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager != null) {
            applyTo(manager.getMainScoreboard());
        }
        for (final Player player : Bukkit.getOnlinePlayers()) {
            applyTo(player.getScoreboard());
        }
    }

    /** Removes {@code entity}'s entry from the hidden set and every active board. */
    public static void release(final Entity entity) {
        if (entity == null) {
            return;
        }
        final String entry = entity.getScoreboardEntryName();
        if (entry == null || entry.isEmpty()) {
            return;
        }
        HIDDEN_ENTRIES.remove(entry);
        final ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager != null) {
            removeEntry(manager.getMainScoreboard(), entry);
        }
        for (final Player player : Bukkit.getOnlinePlayers()) {
            removeEntry(player.getScoreboard(), entry);
        }
    }

    /**
     * Ensures {@code board} has the NEVER-name-tag-visibility team and contains
     * every currently hidden entity entry. Call for a newly created scoreboard
     * before (or right after) assigning it to a player.
     */
    public static void applyTo(final Scoreboard board) {
        if (board == null) {
            return;
        }
        Team team = board.getTeam(TEAM_NAME);
        if (team == null) {
            team = board.registerNewTeam(TEAM_NAME);
        }
        if (team.getOption(Team.Option.NAME_TAG_VISIBILITY) != Team.OptionStatus.NEVER) {
            team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        }
        for (final String entry : HIDDEN_ENTRIES) {
            team.addEntry(entry);
        }
    }

    private static void removeEntry(final Scoreboard board, final String entry) {
        if (board == null) {
            return;
        }
        final Team team = board.getTeam(TEAM_NAME);
        if (team != null) {
            team.removeEntry(entry);
        }
    }
}
