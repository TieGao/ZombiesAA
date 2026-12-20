package io.github.zombiesaa.hud;

/**
 * Pure Tab-list display-name rules (task-42). Kept free of Bukkit so the
 * {@code GameCoreSelfTest} suite can pin them without loading the Paper API.
 *
 * <p>Every online participant of the current session is listed as
 * {@code <player name> <kills>} (e.g. {@code Ice_Axe 12}) while the session is
 * in COUNTDOWN or RUNNING; zero kills are shown too. The kill count is rendered
 * gray ({@code NamedTextColor.GRAY}) by the HUD, right after the white name.
 * Outside that window — GAME_OVER, session cleanup, a failed start, an admin
 * stop — the plain player name is restored. Non-participants are never
 * touched.</p>
 */
public final class TabDisplayName {
    private TabDisplayName() {
    }

    /** Kill counts are never displayed negative. */
    public static int clampedKills(final int kills) {
        return Math.max(0, kills);
    }

    /**
     * Plain-text form of the Tab row: {@code "<name> <kills>"}, e.g.
     * {@code "Ice_Axe 12"}. A zero kill count is shown as {@code " 0"}; a null
     * name is treated as an empty name.
     */
    public static String tabDisplayName(final String name, final int kills) {
        final String safeName = name == null ? "" : name;
        return safeName + " " + clampedKills(kills);
    }

    /** Plain player name used when the Tab row carries no kill count. */
    public static String plainName(final String name) {
        return name == null ? "" : name;
    }
}
