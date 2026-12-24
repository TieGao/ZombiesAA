package io.github.zombiesaa.core.session;

/**
 * Pure EZ/Alien-Arcadium round-table compression.
 *
 * <p>The 2026-12-23 combined feedback removes rounds 71-100 from EZ and moves
 * the original 101-105 endgame to displayed rounds 71-75. Internally the
 * source round stays 101-105 so every ZOMBIE / power-up / endgame lookup keeps
 * using the archived round table; only the displayed/requested round changes.
 * The EZ victory round is therefore displayed as 75 (never 105).</p>
 */
public final class DifficultyRoundRules {
    /** Last displayed EZ round on Alien Arcadium. */
    public static final int EZ_AA_LAST_ROUND = 75;
    /** First removed EZ round (source 71). */
    public static final int EZ_AA_CUT_FROM = 71;
    /** First moved endgame round (displayed 71, source 101). */
    public static final int EZ_AA_TAIL_FROM = 101;
    /** Last configured Alien Arcadium round. */
    public static final int AA_LAST_ROUND = 105;
    /** Difference between the endgame source rounds and their EZ display. */
    public static final int EZ_AA_TAIL_OFFSET = 30;

    private DifficultyRoundRules() {
    }

    /** Only EZ on Alien Arcadium compresses its round table. */
    public static boolean compressesRounds(final String mapId, final GameDifficulty difficulty) {
        return difficulty == GameDifficulty.EZ
                && MapDifficultyRules.kindOf(mapId) == MapDifficultyRules.MapKind.ALIEN_ARCARDIUM;
    }

    /** Largest round shown in the HUD / accepted by the skip UI. */
    public static int maxDisplayRound(final String mapId, final GameDifficulty difficulty,
                                      final int mapMaxRound) {
        if (!compressesRounds(mapId, difficulty) || mapMaxRound < AA_LAST_ROUND) {
            return mapMaxRound;
        }
        return EZ_AA_LAST_ROUND;
    }

    /**
     * Converts a displayed/requested round to the configured source round.
     * Returns {@code -1} for a round outside {@code 1..maxDisplayRound}.
     */
    public static int sourceRoundForDisplay(final String mapId, final GameDifficulty difficulty,
                                            final int displayRound, final int mapMaxRound) {
        final int maxDisplay = maxDisplayRound(mapId, difficulty, mapMaxRound);
        if (displayRound < 1 || displayRound > maxDisplay) {
            return -1;
        }
        if (!compressesRounds(mapId, difficulty)) {
            return displayRound;
        }
        if (displayRound < EZ_AA_CUT_FROM) {
            return displayRound;
        }
        return displayRound + EZ_AA_TAIL_OFFSET;
    }

    /**
     * Converts a configured source round to the displayed round. Cut rounds
     * 71-100 are unreachable in EZ and are returned unchanged only as a
     * defensive fallback for diagnostics.
     */
    public static int displayRound(final String mapId, final GameDifficulty difficulty,
                                   final int sourceRound) {
        if (!compressesRounds(mapId, difficulty)) {
            return sourceRound;
        }
        if (sourceRound >= EZ_AA_TAIL_FROM && sourceRound <= AA_LAST_ROUND) {
            return sourceRound - EZ_AA_TAIL_OFFSET;
        }
        return sourceRound;
    }

    /**
     * Next configured source round, or {@code -1} after the final round.
     * EZ jumps from source 70 to source 101 (display 71), skipping 71-100.
     */
    public static int nextSourceRound(final String mapId, final GameDifficulty difficulty,
                                      final int sourceRound, final int mapMaxRound) {
        if (sourceRound < 1 || sourceRound >= mapMaxRound) {
            return -1;
        }
        if (!compressesRounds(mapId, difficulty) || mapMaxRound < AA_LAST_ROUND) {
            return sourceRound + 1;
        }
        if (sourceRound < EZ_AA_CUT_FROM - 1) {
            return sourceRound + 1;
        }
        if (sourceRound < EZ_AA_TAIL_FROM) {
            // From source 70 (last pre-cut round) and from any defensive
            // source 71-100 state, the next reachable round is source 101.
            return EZ_AA_TAIL_FROM;
        }
        return sourceRound + 1;
    }
}
