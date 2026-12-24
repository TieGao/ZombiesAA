package io.github.zombiesaa.core.session;

/**
 * Difficulty axis: EZ / Normal / RIP. 2026-12-23 combined feedback renamed
 * the old Normal tier to EZ (world difficulty EASY), the old Hard tier to
 * Normal (world difficulty NORMAL) and kept RIP as the hardest official tier
 * (world difficulty HARD). Each tier carries its own encounter rules; EZ has
 * the lighter permanent buffs, while Normal and RIP share the same buffs.
 *
 * <p>Difficulty is deliberately separate from {@link GameplayOptions}: a
 * difficulty changes the encounter itself, while an {@link GameplayPreset}
 * changes local-remake conveniences. {@link #NORMAL} is the default. All maps
 * use the difficulty selector;
 * map-specific gates live in {@link MapDifficultyRules}.</p>
 */
public enum GameDifficulty {
    EZ("ez"),
    NORMAL("normal"),
    RIP("rip");

    private final String id;

    GameDifficulty(final String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public static GameDifficulty byId(final String raw) {
        if (raw == null) {
            return null;
        }
        final String normalized = raw.trim().toLowerCase(java.util.Locale.ROOT);
        // Legacy ids from before the 2026-12-23 rename stay accepted by
        // commands/config: old Normal is now EZ, old Hard is now Normal.
        if ("easy".equals(normalized)) {
            return EZ;
        }
        if ("hard".equals(normalized)) {
            return NORMAL;
        }
        for (final GameDifficulty difficulty : values()) {
            if (difficulty.id.equals(normalized)) {
                return difficulty;
            }
        }
        return null;
    }
}
