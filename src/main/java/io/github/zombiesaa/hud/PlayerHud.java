package io.github.zombiesaa.hud;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GameIntroText;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.game.PlayerSnapshot;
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
    private final List<String> lines = new ArrayList<>();

    public PlayerHud(final Player player) {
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
                Criteria.DUMMY, Component.text(GameIntroText.lobbyHeader(language), NamedTextColor.GOLD));
        this.objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        this.objective.numberFormat(NumberFormat.blank());
        player.setScoreboard(board);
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
