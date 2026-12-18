package io.github.zombiesaa.game;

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
final class PlayerHud {
    private final Scoreboard board;
    private final Objective objective;
    private final List<String> lines = new ArrayList<>();

    PlayerHud(final Player player) {
        this.board = Bukkit.getScoreboardManager().getNewScoreboard();
        this.objective = board.registerNewObjective("zombiesaa",
                Criteria.DUMMY, Component.text("ALIEN ARCARIUM", NamedTextColor.GOLD));
        this.objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        this.objective.numberFormat(NumberFormat.blank());
        player.setScoreboard(board);
    }

    void update(final List<String> newLines) {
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

    Scoreboard board() {
        return board;
    }
}
