package io.github.zombiesaa.hud;

/**
 * Pure sidebar status text rules for participants who are not alive
 * (task-41). Kept free of Bukkit so the {@code GameCoreSelfTest} suite can
 * pin both client languages without loading the Paper API.
 *
 * <ul>
 *   <li>quit / disconnected: gray {@code 已退出} / {@code QUIT};</li>
 *   <li>downed &amp; still revivable: yellow {@code 等待救援} / {@code Waiting for revive};</li>
 *   <li>DEAD (25 s revive window expired): red {@code 已死亡} / {@code DEAD};</li>
 *   <li>alive: {@code null} (the caller prints the gold row instead).</li>
 * </ul>
 */
public final class SidebarPlayerStatus {
    /** Legacy section-sign yellow ({@code §e}) — Minecraft calls this colour "yellow". */
    public static final String COLOR_YELLOW = "\u00a7e";
    /** Legacy section-sign red ({@code §c}). */
    public static final String COLOR_RED = "\u00a7c";
    /** Legacy section-sign gray ({@code §7}) for a quit participant. */
    public static final String COLOR_GRAY = "\u00a77";

    public static final String WAITING_ZH = COLOR_YELLOW + "等待救援";
    public static final String WAITING_EN = COLOR_YELLOW + "Waiting for revive";
    public static final String DEAD_ZH = COLOR_RED + "已死亡";
    public static final String DEAD_EN = COLOR_RED + "DEAD";
    public static final String QUIT_ZH = COLOR_GRAY + "已退出";
    public static final String QUIT_EN = COLOR_GRAY + "QUIT";

    private SidebarPlayerStatus() {
    }

    /**
     * Sidebar status label for one participant row.
     *
     * @param chinese true for the Simplified-Chinese client sidebar
     * @param dead    whether the participant's revive window has expired (DEAD)
     * @param downed  whether the participant is downed (waiting for a revive)
     * @return the coloured label, or {@code null} for an alive participant
     */
    public static String label(final boolean chinese, final boolean dead, final boolean downed) {
        return label(chinese, dead, downed, false);
    }

    /**
     * Sidebar status label including the 2026-12-22 quit state.
     *
     * @param quit whether the participant disconnected from the active session
     */
    public static String label(final boolean chinese, final boolean dead, final boolean downed,
                               final boolean quit) {
        if (quit) {
            return chinese ? QUIT_ZH : QUIT_EN;
        }
        if (dead) {
            return chinese ? DEAD_ZH : DEAD_EN;
        }
        if (downed) {
            return chinese ? WAITING_ZH : WAITING_EN;
        }
        return null;
    }
}
