package io.github.zombiesaa.runtime.hud;

import io.github.zombiesaa.core.session.GameIntroText;
import io.github.zombiesaa.core.map.MapIntroProfile;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.zombie.HiddenNameTagTeams;
import io.github.zombiesaa.zombie.ZombieCollisionTeams;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.List;

/** Per-player sidebar; each player gets their own board so ammo can differ. */
public final class PlayerHud {
    private final Scoreboard board;
    private final Objective objective;
    private final Objective healthObjective;
    private final List<String> lines = new ArrayList<>();

    public PlayerHud(final Player player) {
        // Legacy signature (tests/tools): AA profile, identical to the old
        // hard-coded GameIntroText.lobbyHeader initial objective name.
        this(player, MapIntroProfile.alienArcadium());
    }

    /**
     * Rules-aware constructor (R2-04): the initial sidebar objective name
     * comes from the active map's intro profile ({@code profile.lobbyHeader}).
     * HudManager passes {@code currentMapRules().intro()}; AA yields the same
     * {@code ZOMBIES}/{@code 僵尸末日} as before, Standard30 uses the same
     * generic header words (only its map display name differs, in the body).
     */
    public PlayerHud(final Player player, final MapIntroProfile intro) {
        final MapIntroProfile profile = intro == null ? MapIntroProfile.alienArcadium() : intro;
        this.board = Bukkit.getScoreboardManager().getNewScoreboard();
        // 2026-12-22: the Ghast's Dinnerbone name is hidden with a team; each
        // player uses this private HUD board, so the team must be installed on
        // it too (and contain any Ghast already alive when this player joins).
        HiddenNameTagTeams.applyTo(this.board);
        // Giant/cube team collision rule is also a scoreboard team; mirror it
        // onto every new per-player HUD board too.
        ZombieCollisionTeams.applyTo(this.board);
        // task-49: no hard-coded English "ALIEN ARCARIUM" flash before the
        // first HUD tick; the objective starts in the player's own language,
        // matching what HudManager.updateHud() then keeps in sync.
        final String language = player == null ? TextLang.EN
                : GameIntroText.languageFor(player.locale());
        this.objective = board.registerNewObjective("zombiesaa",
                Criteria.DUMMY, Component.text(profile.lobbyHeader(language), NamedTextColor.GOLD));
        this.objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        this.objective.numberFormat(NumberFormat.blank());
        this.healthObjective = board.registerNewObjective("zombiesaa_hp",
                Criteria.DUMMY, Component.text("\u2764", NamedTextColor.RED));
        this.healthObjective.setDisplaySlot(DisplaySlot.BELOW_NAME);
        player.setScoreboard(board);
    }

    /** Updates BELOW_NAME health scores ({@code 20 ❤}) for every online session participant (including AI companions). */
    public void updateBelowNameHealth(final List<io.github.zombiesaa.core.session.GamePlayer> players) {
        if (players == null) {
            return;
        }
        for (final io.github.zombiesaa.core.session.GamePlayer gp : players) {
            if (gp == null) {
                continue;
            }
            final Player p = Bukkit.getPlayer(gp.getUuid());
            if (p != null && p.isOnline()) {
                final int hp = gp.isDowned() || gp.isDead() ? 0 : Math.max(0, (int) Math.ceil(p.getHealth()));
                healthObjective.getScore(p.getName()).setScore(hp);
            }
        }
    }

    public void update(final List<String> newLines) {
        for (final String old : lines) {
            if (!newLines.contains(old)) {
                board.resetScores(old);
            }
        }
        lines.clear();
        int score = newLines.size();
        for (final String line : newLines) {
            // Each caller-provided line is unique (it starts with a different label).
            objective.getScore(line).setScore(score--);
        }
        lines.addAll(newLines);
    }

    public Scoreboard board() {
        return board;
    }
}
