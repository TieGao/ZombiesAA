package io.github.zombiesaa.map;

import io.github.zombiesaa.components.ComponentType;

/**
 * Pure, player-visible text used by the map layer (windows, doors, round and
 * game-over banners). No Bukkit types and no clock, so every wording rule can
 * be asserted without a running server.
 *
 * <p>2026-12-20 screenshot fidelity (original Hypixel Zombies client captures):
 * the original shows these lines verbatim, in English clients and in the
 * Chinese client. The repair five-liner comes from
 * {@code verify/2026-12-20_text_fidelity.md} §1⑤; the round / game-over
 * banners come from the {@code 06_回合与道具效果} and {@code 01_开局与结算}
 * screenshots.</p>
 */
public final class MapInterfaceText {
    /** "Right-click to purchase." under a purchasable machine (yellow actionbar). */
    public static final String RIGHT_CLICK_PURCHASE = "Right-click to purchase.";
    /** Vending machines open a menu, so their prompt keeps the original exclamation. */
    public static final String RIGHT_CLICK_VENDING_OPEN = "Right-click to open!";
    /** "Right-click to open." under an unopened door (yellow actionbar). */
    public static final String RIGHT_CLICK_DOOR_OPEN = "Right-click to open.";
    /** Near a broken window: "Sneak to repair windows." (yellow actionbar). */
    public static final String SNEAK_TO_REPAIR = "Sneak to repair windows.";

    /** First repair tick after the player starts holding sneak within range. */
    public static final String REPAIRING = "Repairing windows. Keep holding SNEAK to continue repairing.";
    /** Repair interrupted because the player walked out of the ~1 m trigger range. */
    public static final String REPAIR_STOPPED_OUT_OF_RANGE =
            "Stopped repairing. Stay within range of the window to repair it!";
    /** Repair interrupted because the player released sneak. */
    public static final String REPAIR_STOPPED_SNEAK = "Stopped repairing. Hold SNEAK to continue repairing!";
    /** Last board of a window was repaired. */
    public static final String WINDOW_FULLY_REPAIRED = "You have fully repaired this window!";
    /** A live zombie that can break this window blocks the repair. */
    public static final String REPAIR_BLOCKED_BY_ENEMIES =
            "You can't repair windows while enemies are nearby!";

    /** English game-over banner title. */
    public static final String GAME_OVER_TITLE_EN = "GAME OVER!";
    /** Simplified-Chinese game-over banner title (screenshot 2026-12-20_11.49.16). */
    public static final String GAME_OVER_TITLE_ZH = "游戏结束！";

    private MapInterfaceText() {
    }

    /** Actionbar prompt while looking at / standing next to a component. */
    public static String componentHint(final ComponentType type) {
        return type == ComponentType.PERK_VENDING ? RIGHT_CLICK_VENDING_OPEN : RIGHT_CLICK_PURCHASE;
    }

    /**
     * Round-start banner: {@code ROUND <N>} in English clients,
     * {@code 第<N>回合} in Chinese clients (screenshot 2026-12-20_11.47.57,
     * {@code 第5回合} in red at the centre of the screen).
     */
    public static String roundTitle(final int round, final String language) {
        return isChinese(language) ? "第" + Math.max(0, round) + "回合" : "ROUND " + Math.max(0, round);
    }

    /** Game-over title: {@code GAME OVER!} / {@code 游戏结束！}. */
    public static String gameOverTitle(final String language) {
        return isChinese(language) ? GAME_OVER_TITLE_ZH : GAME_OVER_TITLE_EN;
    }

    /**
     * Game-over subtitle: {@code You survived to round <N>!} /
     * {@code 你坚持到了第<N>回合！} (screenshot 2026-12-20_11.49.16 shows
     * {@code 你坚持到了第6回合！}).
     */
    public static String gameOverSubtitle(final int round, final String language) {
        final int reached = Math.max(0, round);
        return isChinese(language)
                ? "你坚持到了第" + reached + "回合！"
                : "You survived to round " + reached + "!";
    }

    /** Whether an already-normalised language code is Simplified Chinese. */
    public static boolean isChinese(final String language) {
        return language != null && "zh".equalsIgnoreCase(language);
    }
}
