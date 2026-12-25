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
 * Scoreboard collision groups (2026-12-25 {@code tofix (1)} ruling supersedes
 * Giant-vs-player / Giant-vs-other-mob collision from 2026-12-23).
 *
 * <p>Slimes and Magma Cubes (all four cube kinds, including split children
 * and the Mega kings) share the {@code aa_slime} team. Its collision rule is
 * {@link Team.OptionStatus#FOR_OTHER_TEAMS} ({@code pushOtherTeams}), which maps
 * to NMS {@code CollisionRule.PUSH_OTHER_TEAMS}. Verified in Paper 26.3 bytecode
 * ({@code EntitySelector.pushableBy} / MC-87984 semantics): {@code PUSH_OTHER_TEAMS}
 * returns true <b>only when the two teams are allied/same</b> and false against
 * non-allied teams. So cubes <b>do natively collide with each other</b> (the
 * user's explicit requirement "史莱姆怪物类型之间必须有碰撞"), while refusing
 * native collision with players, Giants and ordinary mobs.</p>
 *
 * <p>Every Giant kind is alone in {@code aa_giant}, whose collision rule is
 * {@link Team.OptionStatus#NEVER} (changed from {@code ALWAYS}). In Paper's
 * {@code LivingEntity.pushEntities} an entity whose team rule is {@code NEVER}
 * never initiates pushing, and {@code EntitySelector.pushableBy} also rejects
 * any other entity whose rule is {@code NEVER} — so no entity's push pass ever
 * pushes a Giant either. Giants therefore never collide with <b>any other
 * monster</b> (slimes, zombies, golems, other giants, ...) and never collide
 * with <b>players</b>, and Giants do not collide with each other. Only block,
 * wall, floor and step-height physics remain ({@code noPhysics} and gravity
 * are untouched). A belt-and-braces {@code EntityCollideWithEntityEvent}
 * cancellation in {@code ZombieAiService} also blocks ad-hoc pushes outside
 * {@code pushEntities}.</p>
 *
 * <p>Players are deliberately not put in either team. The slime-to-player
 * collision lost to the rule is restored by the separate per-tick player-push
 * compensation in {@code ZombieCubeService.pushPlayersAwayFromCubes()} (invoked
 * from slime walking / cube tick); native collision for every non-Giant,
 * non-slime mob pair and between players is untouched.</p>
 *
 * <p>Each player has a private HUD scoreboard, so both teams and their entries
 * are mirrored to the main board and every player's board (the same reason
 * {@link HiddenNameTagTeams} mirrors the Ghast name-tag team).</p>
 */
public final class ZombieCollisionTeams {
    /** Slime/Magma Cube family team; kept inside the 16-character scoreboard limit. */
    public static final String SLIME_TEAM_NAME = "aa_slime";
    /** Giant-only team; collision rule is NEVER so Giants never collide with mobs or players. */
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
        // Giant team refuses all entity-entity collision (NEVER); slime team keeps
        // FOR_OTHER_TEAMS so slimes still collide with each other only.
        final Team giant = getOrCreate(board, GIANT_TEAM_NAME);
        if (giant.getOption(Team.Option.COLLISION_RULE) != Team.OptionStatus.NEVER) {
            giant.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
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
