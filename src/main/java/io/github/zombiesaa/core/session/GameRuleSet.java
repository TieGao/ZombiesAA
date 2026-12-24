package io.github.zombiesaa.core.session;

import java.util.Objects;

/**
 * Frozen rules view shared by every subsystem of one game session. Difficulty
 * and gameplay switches are orthogonal axes, so the EZ / Normal / RIP modes
 * never multiply {@link GameplayPreset}s.
 */
public record GameRuleSet(GameDifficulty difficulty, GameplayOptions options) {
    public GameRuleSet {
        Objects.requireNonNull(difficulty, "difficulty");
        Objects.requireNonNull(options, "options");
    }

    public static GameRuleSet defaults() {
        return new GameRuleSet(GameDifficulty.NORMAL, GameplayOptions.OFFICIAL);
    }

    public GameRuleSet withDifficulty(final GameDifficulty next) {
        return next == null || next == difficulty
                ? this : new GameRuleSet(next, options);
    }

    public GameRuleSet withOptions(final GameplayOptions next) {
        return next == null || next.equals(options)
                ? this : new GameRuleSet(difficulty, next);
    }

    public GameplayPreset preset() {
        return options.matchingPreset();
    }
}
