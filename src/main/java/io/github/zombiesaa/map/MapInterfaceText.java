package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.zombie.EndgameRules;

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

    // task-49: Simplified-Chinese counterparts of the interaction/repair lines.
    // MapRuntime is wired to the language-aware accessors in 阶段 B-2; the
    // historical constants above stay byte-identical for existing assertions.
    public static final String RIGHT_CLICK_PURCHASE_ZH = "右键点击购买。";
    public static final String RIGHT_CLICK_VENDING_OPEN_ZH = "右键点击打开！";
    public static final String RIGHT_CLICK_DOOR_OPEN_ZH = "右键点击打开。";
    public static final String SNEAK_TO_REPAIR_ZH = "潜行以修复窗户。";
    public static final String REPAIRING_ZH = "正在修复窗户。请按住潜行键继续修复。";
    public static final String REPAIR_STOPPED_OUT_OF_RANGE_ZH =
            "修复已停止。请留在窗户附近才能继续修复！";
    public static final String REPAIR_STOPPED_SNEAK_ZH = "修复已停止。按住潜行键以继续修复！";
    public static final String WINDOW_FULLY_REPAIRED_ZH = "你已经完整修复了这扇窗户！";
    public static final String REPAIR_BLOCKED_BY_ENEMIES_ZH = "附近有敌人时无法修复窗户！";

    private MapInterfaceText() {
    }

    /** Actionbar prompt while looking at / standing next to a component. */
    public static String componentHint(final ComponentType type) {
        return componentHint(type, TextLang.EN);
    }

    /** task-49: localised interaction prompt for a component. */
    public static String componentHint(final ComponentType type, final String language) {
        final boolean zh = TextLang.isChinese(language);
        if (type == ComponentType.PERK_VENDING) {
            return zh ? RIGHT_CLICK_VENDING_OPEN_ZH : RIGHT_CLICK_VENDING_OPEN;
        }
        return zh ? RIGHT_CLICK_PURCHASE_ZH : RIGHT_CLICK_PURCHASE;
    }

    /** Prompt under an unopened door: {@code Right-click to open.} / {@code 右键点击打开。}. */
    public static String doorPrompt(final String language) {
        return TextLang.pick(language, RIGHT_CLICK_DOOR_OPEN, RIGHT_CLICK_DOOR_OPEN_ZH);
    }

    /** Prompt at a damaged window: {@code Sneak to repair windows.} / {@code 潜行以修复窗户。}. */
    public static String windowPrompt(final String language) {
        return TextLang.pick(language, SNEAK_TO_REPAIR, SNEAK_TO_REPAIR_ZH);
    }

    /** Repair started line. */
    public static String repairing(final String language) {
        return TextLang.pick(language, REPAIRING, REPAIRING_ZH);
    }

    /** Repair interrupted because the player left range. */
    public static String repairStoppedOutOfRange(final String language) {
        return TextLang.pick(language, REPAIR_STOPPED_OUT_OF_RANGE, REPAIR_STOPPED_OUT_OF_RANGE_ZH);
    }

    /** Repair interrupted because sneak was released. */
    public static String repairStoppedSneak(final String language) {
        return TextLang.pick(language, REPAIR_STOPPED_SNEAK, REPAIR_STOPPED_SNEAK_ZH);
    }

    /** Window fully repaired line. */
    public static String windowFullyRepaired(final String language) {
        return TextLang.pick(language, WINDOW_FULLY_REPAIRED, WINDOW_FULLY_REPAIRED_ZH);
    }

    /** Repair blocked by live zombies line. */
    public static String repairBlockedByEnemies(final String language) {
        return TextLang.pick(language, REPAIR_BLOCKED_BY_ENEMIES, REPAIR_BLOCKED_BY_ENEMIES_ZH);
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
     * {@code 你坚持到了第6回合！}). Shared with the victory settlement since
     * 2026-12-23; callers pass the reached round (current - 1 on defeat).
     */
    public static String gameOverSubtitle(final int round, final String language) {
        return EndgameRules.settlementSubtitle(round, language);
    }

    /** Whether an already-normalised language code is Simplified Chinese. */
    public static boolean isChinese(final String language) {
        // task-49: delegate to the shared tolerant rule (zh, ZH, zh_CN, ...).
        return TextLang.isChinese(language);
    }
}
