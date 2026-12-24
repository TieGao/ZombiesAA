package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Scoreboard collision groups for the 2026-12-23 user ruling.
 *
 * <p>Slimes and Magma Cubes (all four cube kinds, including split children
 * and the Mega kings) share the {@code aa_slime} team. Its collision rule is
 * {@link Team.OptionStatus#FOR_OTHER_TEAMS} ({@code pushOtherTeams}). With the
 * known MC-87984 inversion this actually means "collide only with own team
 * members": the cubes push each other but do not collide with players or
 * Giants.</p>
 *
 * <p>Every Giant kind is alone in {@code aa_giant}, whose collision rule stays
 * at the vanilla default {@code ALWAYS}. Collision needs both sides to accept
 * it, so the slime team's refusal makes Giants pass through the cubes while
 * Giant-versus-player and Giant-versus-block physics stay normal.</p>
 *
 * <p>Players are deliberately not put in either team. The slime-to-player
 * collision lost to the rule is restored by the separate per-tick player-push
 * compensation in {@link ZombieManager#tickSlimeWalking()}; native collision
 * for every other mob and between players is untouched.</p>
 *
 * <p>Each player has a private HUD scoreboard, so both teams and their entries
 * are mirrored to the main board and every player's board (the same reason
 * {@link HiddenNameTagTeams} mirrors the Ghast name-tag team).</p>
 */
public final class ZombieCollisionTeams {
    /** Slime/Magma Cube family team; kept inside the 16-character scoreboard limit. */
    public static final String SLIME_TEAM_NAME = "aa_slime";
    /** Giant-only team; collision rule intentionally stays the default ALWAYS. */
    public static final String GIANT_TEAM_NAME = "aa_giant";
    /** Former shared soft-collision team retained only for cleanup after a hot reload. */
    public static final String LEGACY_TEAM_NAME = "aa_soft_mobs";

    private static final Set<String> SLIME_ENTRIES = new LinkedHashSet<>();
    private static final Set<String> GIANT_ENTRIES = new LinkedHashSet<>();

    private ZombieCollisionTeams() {
    }

    /** True for Slime Blob, Magma Blob (including fixed cubes) and both Mega kinds. */
    public static boolean usesSlimeTeam(final ZombieKind kind) {
        return CubeGroundRules.isCubeKind(kind);
    }

    /** True for the four Giant kinds (gold / iron / diamond / rainbow). */
    public static boolean usesGiantTeam(final ZombieKind kind) {
        return ZombieRoundStats.isGiantKind(kind);
    }

    /** Adds one tracked spawn to the appropriate family team and mirrors it everywhere. */
    public static void join(final Entity entity, final ZombieKind kind) {
        if (entity == null) {
            return;
        }
        final boolean slime = usesSlimeTeam(kind);
        final boolean giant = usesGiantTeam(kind);
        if (!slime && !giant) {
            return;
        }
        final String entry = entity.getScoreboardEntryName();
        if (entry == null || entry.isEmpty()) {
            return;
        }
        if (slime) {
            GIANT_ENTRIES.remove(entry);
            SLIME_ENTRIES.add(entry);
        } else {
            SLIME_ENTRIES.remove(entry);
            GIANT_ENTRIES.add(entry);
        }
        applyEverywhere();
    }

    /** Removes an entity's entry from both family teams on every live board. */
    public static void leave(final Entity entity) {
        if (entity == null) {
            return;
        }
        final String entry = entity.getScoreboardEntryName();
        if (entry == null || entry.isEmpty()) {
            return;
        }
        final boolean wasTracked = SLIME_ENTRIES.remove(entry) | GIANT_ENTRIES.remove(entry);
        if (!wasTracked) {
            return;
        }
        final ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager != null) {
            removeEntry(manager.getMainScoreboard(), entry);
        }
        for (final Player player : Bukkit.getOnlinePlayers()) {
            removeEntry(player.getScoreboard(), entry);
        }
    }

    /** Removes both current teams and the legacy shared team from every live board. */
    public static void clearAll() {
        SLIME_ENTRIES.clear();
        GIANT_ENTRIES.clear();
        final ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager != null) {
            unregister(manager.getMainScoreboard());
        }
        for (final Player player : Bukkit.getOnlinePlayers()) {
            unregister(player.getScoreboard());
        }
    }

    /** Ensures a board (main or a new private HUD board) has both teams and current entries. */
    public static void applyTo(final Scoreboard board) {
        if (board == null) {
            return;
        }
        unregisterLegacy(board);
        final Team slime = getOrCreate(board, SLIME_TEAM_NAME);
        if (slime.getOption(Team.Option.COLLISION_RULE) != Team.OptionStatus.FOR_OTHER_TEAMS) {
            slime.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.FOR_OTHER_TEAMS);
        }
        // Giant team is separate and keeps the default ALWAYS collision rule. Only
        // repair a value tampered with by something else; never set NEVER here.
        final Team giant = getOrCreate(board, GIANT_TEAM_NAME);
        if (giant.getOption(Team.Option.COLLISION_RULE) != Team.OptionStatus.ALWAYS) {
            giant.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.ALWAYS);
        }
        for (final String entry : SLIME_ENTRIES) {
            slime.addEntry(entry);
        }
        for (final String entry : GIANT_ENTRIES) {
            giant.addEntry(entry);
        }
    }

    private static Team getOrCreate(final Scoreboard board, final String name) {
        Team team = board.getTeam(name);
        if (team == null) {
            team = board.registerNewTeam(name);
        }
        return team;
    }

    private static void applyEverywhere() {
        final ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager != null) {
            applyTo(manager.getMainScoreboard());
        }
        for (final Player player : Bukkit.getOnlinePlayers()) {
            applyTo(player.getScoreboard());
        }
    }

    private static void removeEntry(final Scoreboard board, final String entry) {
        if (board == null) {
            return;
        }
        for (final String name : new String[] {SLIME_TEAM_NAME, GIANT_TEAM_NAME}) {
            final Team team = board.getTeam(name);
            if (team != null) {
                team.removeEntry(entry);
            }
        }
    }

    private static void unregisterLegacy(final Scoreboard board) {
        if (board == null) {
            return;
        }
        final Team legacy = board.getTeam(LEGACY_TEAM_NAME);
        if (legacy != null) {
            legacy.unregister();
        }
    }

    private static void unregister(final Scoreboard board) {
        if (board == null) {
            return;
        }
        for (final String name : new String[] {SLIME_TEAM_NAME, GIANT_TEAM_NAME, LEGACY_TEAM_NAME}) {
            final Team team = board.getTeam(name);
            if (team != null) {
                team.unregister();
            }
        }
    }
}
