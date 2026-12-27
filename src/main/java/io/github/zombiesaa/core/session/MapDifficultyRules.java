package io.github.zombiesaa.core.session;

import java.util.Locale;
import java.util.UUID;

/**
 * Map-specific difficulty allocation for EZ / Normal / RIP:
 * <ul>
 *   <li>Alien Arcadium / Dead End / Bad Blood / Prison all expose the three
 *   difficulty tiers (2026-12-23 combined feedback; AA's previous hide rule is
 *   superseded because its Eye Hunter / Creeper / Old One mechanics depend on
 *   RIP).</li>
 *   <li>Normal is the default tier. EZ remains unrestricted when switching.
 *   Normal and RIP still need a party of at least three players at game start;
 *   only the party leader/host can change the difficulty.</li>
 *   <li>Once Normal or RIP was chosen and the party falls below three, the
 *   difficulty is kept but can no longer be changed.</li>
 * </ul>
 *
 * <p>Pure JDK; shared by the preparation menu, the sidebar and tests (so
 * unsupported maps never accidentally expose a selector).</p>
 */
public final class MapDifficultyRules {
    public enum MapKind {
        ALIEN_ARCARDIUM,
        DEAD_END,
        BAD_BLOOD,
        PRISON,
        UNKNOWN
    }

    private MapDifficultyRules() {
    }

    public static MapKind kindOf(final String rawMapId) {
        final String id = normalize(rawMapId);
        return switch (id) {
            case "aa", "alienarcadium", "alienarcade" -> MapKind.ALIEN_ARCARDIUM;
            case "de", "deadend" -> MapKind.DEAD_END;
            case "bb", "badblood" -> MapKind.BAD_BLOOD;
            case "pr", "prison" -> MapKind.PRISON;
            default -> MapKind.UNKNOWN;
        };
    }

    /** Every known playable map exposes EZ / Normal / RIP; unknown maps fail closed. */
    public static boolean supportsDifficultySelection(final String rawMapId) {
        return switch (kindOf(rawMapId)) {
            case ALIEN_ARCARDIUM, DEAD_END, BAD_BLOOD, PRISON -> true;
            case UNKNOWN -> false;
        };
    }

    /** Normal/RIP require 3+ players at start (EZ is always unrestricted). */
    public static boolean requiresThreePlayerParty(final String rawMapId,
                                                  final GameDifficulty difficulty) {
        return supportsDifficultySelection(rawMapId) && difficulty != null
                && difficulty != GameDifficulty.EZ;
    }

    /**
     * Whether {@code actor} may change the current session to {@code target}.
     *
     * @param mapId          session map id
     * @param target         desired difficulty
     * @param actor          UUID of the player clicking
     * @param leaderId       host/party-leader UUID recorded at game start (nullable)
     * @param initialPartySize players in the starting group
     * @param currentPartySize non-quit/current participants
     * @param current        currently selected difficulty
     * @param selectionLocked true after a Normal/RIP party shrank below three
     * @return true only when the target is allowed and not already active
     */
    public static boolean canSelect(final String mapId, final GameDifficulty target,
                                    final UUID actor, final UUID leaderId,
                                    final int initialPartySize, final int currentPartySize,
                                    final GameDifficulty current, final boolean selectionLocked) {
        if (target == null || actor == null) {
            return false;
        }
        // A console/RCON-started game has no recorded host; in that case any
        // participant may use the preparation selector. A player-hosted game
        // keeps the official leader-only rule.
        if (leaderId != null && !actor.equals(leaderId)) {
            return false;
        }
        if (!supportsDifficultySelection(mapId) || target == current) {
            return false;
        }
        // EZ is ALWAYS unrestricted (never locked by party-size < 3!)
        if (target == GameDifficulty.EZ) {
            return true;
        }
        if (selectionLocked) {
            return false;
        }
        return initialPartySize >= 3 && currentPartySize >= 3;
    }

    private static String normalize(final String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replace("_", "").replace("-", "")
                .replace(" ", "");
    }
}
