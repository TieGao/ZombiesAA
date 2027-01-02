package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.core.session.GameRuleSet;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.core.session.GameplayPreset;

import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;

import java.util.Locale;

/**
 * Pure rules for the Alien Arcadium R101-R105 endgame (gap review G-01,
 * 2026-12-20). No Bukkit types: pure callers load this class without the
 * Paper API jar.
 *
 * <p><b>Data anchors</b> ({@code 02_数值表/AA全回合刷怪表.json} rounds
 * 101-105 + {@code tools/moddata/wavedata_aa.json}; already reflected in
 * {@code maps/aa.yml}):</p>
 * <ul>
 *   <li><b>R101</b>: one World Ender ({@code BOSS} x1 at 5 s). Archive note:
 *       "最终 Boss：灭世者 (World Ender) — 生成于中场红毯。出现 5 秒后释放全屏
 *       秒杀闪电，全队必须提前集合中场用闪电棒与最高爆发武器在 5 秒内将其击杀。"
 *       HP 500 and 20 armour are the archived NamuWiki cross-check figures.</li>
 *   <li><b>R102-R105</b>: one {@code OLD_ONE} x1 at 5 s each, described as
 *       "持有纸张的 o1" (paper-holding Old One): R102 "福利回合，900 血但几乎
 *       无攻击力，刷新弹药补给。"; R103/R104 "福利回合，无威胁。"; R105
 *       "击杀后正式显示 You Win! 并通关外星游乐园。"</li>
 * </ul>
 *
 * <p><b>[remake] decisions marked below</b> (the archive gives the outcomes,
 * not every coordinate/number): the exact midfield spawn point, the wipe
 * title/messages/actionbar wording, the paper Old One's attack value 1.0
 * ("almost no attack"), the R102 refill trigger (on the kill, not on round
 * start) + chat line, and the "You Win!" title decoration/colour.</p>
 */
public final class EndgameRules {
    // ---------------------------------------------------------------
    // R101 World Ender
    // ---------------------------------------------------------------

    /** Archived: the World Ender wipes the whole team 5.0 s after it appears. */
    public static final long WORLD_ENDER_WIPE_DELAY_MILLIS = 5_000L;
    /** Same delay in server ticks (50 ms per tick): 100 ticks. */
    public static final long WORLD_ENDER_WIPE_DELAY_TICKS = WORLD_ENDER_WIPE_DELAY_MILLIS / 50L;

    /** Original Vanilla Normal/EZ World Ender HP (fixed 500 HP + 20 armor, no player-count scaling). */
    public static final double WORLD_ENDER_VANILLA_HEALTH = 500.0;
    /** Base World Ender HP for Vanilla RIP (fixed 1000 HP) and Enhanced+ scaling base (1000 HP). */
    public static final double WORLD_ENDER_HEALTH = 1000.0;

    /** Legacy helper: scales base 1000 HP by active session player count. */
    public static double worldEnderMaxHealth(final int playerCount) {
        return WORLD_ENDER_HEALTH * Math.max(1, playerCount);
    }

    /**
     * Mode- and difficulty-aware World Ender max HP (always paired with 20 armor):
     * <ul>
     *   <li><b>Vanilla (Official) EZ / Normal</b>: fixed {@code 500} HP</li>
     *   <li><b>Vanilla (Official) RIP</b>: fixed {@code 1000} HP</li>
     *   <li><b>Enhanced / Enhanced+ EZ / Normal</b>: {@code 1000 * 0.5 * playerCount}</li>
     *   <li><b>Enhanced / Enhanced+ RIP</b>: {@code 1000 * 1.0 * playerCount}</li>
     * </ul>
     */
    public static double worldEnderMaxHealth(final GameRuleSet ruleSet, final int playerCount) {
        final int n = Math.max(1, playerCount);
        final GameDifficulty difficulty = ruleSet == null ? GameDifficulty.NORMAL : ruleSet.difficulty();
        final GameplayOptions options = ruleSet == null ? GameplayOptions.OFFICIAL : ruleSet.options();
        final GameplayPreset preset = options.matchingPreset();
        final boolean enhancedOrAbove = preset == GameplayPreset.ENHANCED
                || preset == GameplayPreset.ENHANCED_PLUS
                || options.enhancedCritDamage()
                || options.ultimatePerk();
        if (!enhancedOrAbove) {
            return difficulty == GameDifficulty.RIP ? WORLD_ENDER_HEALTH : WORLD_ENDER_VANILLA_HEALTH;
        }
        return difficulty == GameDifficulty.RIP
                ? WORLD_ENDER_HEALTH * n
                : WORLD_ENDER_HEALTH * 0.5 * n;
    }
    /** Archived NamuWiki cross-check: 20 armour. Applied as the vanilla ARMOR attribute [remake: plain attribute]. */
    public static final double WORLD_ENDER_ARMOR = 20.0;

    // ---------------------------------------------------------------
    // R135 RIP Final Boss: Herobrine (Bad Blood reimagined, Omega tier)
    // ---------------------------------------------------------------

    /** Base Herobrine HP per effective player (4 players = 7200 HP). */
    public static final double HEROBRINE_BASE_HEALTH = 1800.0;
    /** Herobrine boss armor attribute (matching World Ender's 20 armor). */
    public static final double HEROBRINE_ARMOR = 20.0;
    /** Initial Herobrine movement speed (escalates over time like Bad Blood). */
    public static final double HEROBRINE_BASE_SPEED = 0.30;
    /** Maximum escalated Herobrine movement speed. */
    public static final double HEROBRINE_MAX_SPEED = 0.46;
    /** Speed added every 15 seconds Herobrine stays alive. */
    public static final double HEROBRINE_SPEED_STEP = 0.025;
    /** Last round of RIP Extended Alien Arcadium (R135 Herobrine). */
    public static final int RIP_EXTENDED_FINAL_ROUND = 135;

    /** Scales Herobrine HP by effective player count (min 1800, 4p = 7200). */
    public static double herobrineMaxHealth(final int playerCount) {
        return HEROBRINE_BASE_HEALTH * Math.max(1, playerCount);
    }

    /**
     * Fixed R101 World Ender spawn point [remake]: midfield plaza centre at
     * {@code (0.5, 72.0, 12.5)} — the existing "Mid" landmark
     * ({@code giant-spawn-points} has {@code (0, 72, 12)}).
     *
     * <p>The archive's {@code minecraft:red_carpet} blocks were checked
     * (2026-12-20, {@code out/aa_block_coords.json.gz}, 27 red_carpet blocks
     * in total): none is in the midfield — they sit at the Park Entrance
     * stalls — e.g. {@code (-16,71,0)}, {@code (-16,71,3)}, {@code (-14,71,0)}
     * on glowstone, {@code (-8,71,-11..-9)} by the north booths, plus far-east
     * scenery at {@code (73-77,75,32-36)}. The task's documented fallback is
     * therefore used: the midfield plaza centre. At that spot the archive has
     * floor {@code (0,71,12)=sea_lantern}, a passable {@code (0,72,12)=
     * light_gray_carpet} and air above (y73+), so a 2.4-block Wither Skeleton
     * (World Ender's appearance) fits.</p>
     */
    public static final double WORLD_ENDER_SPAWN_X = 0.5;
    /** Feet Y: on top of the y=71 sea_lantern / inside the y=72 carpet cell. */
    public static final double WORLD_ENDER_SPAWN_Y = 72.0;
    /** Z of the plaza centre. */
    public static final double WORLD_ENDER_SPAWN_Z = 12.5;
    /** Facing north toward the Park Entrance player spawn (yaw 180). */
    public static final float WORLD_ENDER_SPAWN_YAW = 180.0f;

    /** Display / killer name used in the wipe knock-down lines and titles. */
    public static final String WORLD_ENDER_NAME = "World Ender";
    /** [remake] spawn banner subtitle (title "World Ender"). */
    public static final String WORLD_ENDER_SPAWN_SUBTITLE = "Kill it within 5 seconds or be wiped!";
    /** [remake] wipe banner subtitle (title "World Ender"). */
    public static final String WORLD_ENDER_WIPE_SUBTITLE = "The lightning wipes out your team!";
    /** [remake] wipe chat broadcast line. */
    public static final String WORLD_ENDER_WIPE_BROADCAST = "World Ender's lightning wipes out the team!";

    // ---------------------------------------------------------------
    // R102-R105 paper Old One
    // ---------------------------------------------------------------

    /** First round whose Old One is the paper-holding 900 HP variant. */
    public static final int PAPER_OLD_ONE_FIRST_ROUND = 102;
    /** Last round of the game (R105, "You Win!"). */
    public static final int FINAL_ROUND = 105;
    /** Archived: the R102-R105 paper Old One has 900 HP. */
    public static final double PAPER_OLD_ONE_HEALTH = 900.0;
    /** [remake] "几乎无攻击力 / 无威胁": attack 1.0 (≈0..1) instead of the normal Old One's 8.0. */
    /** Paper Old One attack after the 2026-12-22 user x3 balance (old 1.0 -> 3.0). */
    public static final double PAPER_OLD_ONE_ATTACK = 3.0;
    /** [remake] main-hand item id of the paper variant (runtime uses Material.PAPER). */
    public static final String PAPER_OLD_ONE_HELD_ITEM = "paper";

    /** R102 only: the paper Old One's defeat refills the whole team's ammo. */
    public static final int AMMO_REFILL_ROUND = 102;
    /** [remake] chat broadcast when the R102 ammo refill fires. */
    public static final String AMMO_REFILL_MESSAGE = "Ammo refilled!";

    // ---------------------------------------------------------------
    // R105 victory
    // ---------------------------------------------------------------

    /** [remake] R105 victory title replacing the old "VICTORY" title (archive: "You Win!"). */
    public static final String VICTORY_TITLE = "You Win!";
    /** [remake] victory chat broadcast stays "VICTORY: all N rounds cleared! Returning to the lobby." (unchanged). */

    /**
     * 2026-12-21 20:1x user: settlement title (game over AND victory) now stays
     * on screen for 4 s ("所有结算的标题持续时长拉长至4s").
     */
    public static final long SETTLEMENT_TITLE_STAY_MILLIS = 4_000L;

    /**
     * 2026-12-21 20:1x user: the game-over / victory phase must last until the
     * ender-dragon death sound finishes ("游戏结束应持续到末影龙死亡音效播放完").
     * {@code entity.ender_dragon.death} is ~7.5 s in vanilla; kept as a
     * [remake] approximation with a small buffer in the runtime.
     */
    public static final int ENDER_DRAGON_DEATH_SOUND_TICKS = 150;

    private EndgameRules() {
    }

    /** True for R102-R105 (inclusive) in Normal/EZ; in RIP Extended only R102's wave-1 Old One is the paper refill variant. */
    public static boolean isPaperOldOneRound(final int round) {
        return round >= PAPER_OLD_ONE_FIRST_ROUND && round <= FINAL_ROUND;
    }

    /** Difficulty-aware paper Old One check: RIP Extended turns R103-R105 into real escalating combat rounds. */
    public static boolean isPaperOldOneRound(final int round, final GameDifficulty difficulty) {
        return isPaperOldOneRound(round, difficulty, false);
    }

    /** Difficulty & RIP-Extended aware paper Old One check. */
    public static boolean isPaperOldOneRound(final int round, final GameDifficulty difficulty,
                                             final boolean ripExtended) {
        if (difficulty == GameDifficulty.RIP && ripExtended) {
            return round == PAPER_OLD_ONE_FIRST_ROUND;
        }
        return isPaperOldOneRound(round);
    }

    /** True for R102 only: the reward round that refills the whole team's ammo. */
    public static boolean isAmmoRefillRound(final int round) {
        return round == AMMO_REFILL_ROUND;
    }

    /** True for the final round R105 (victory "You Win!"). */
    public static boolean isFinalRound(final int round) {
        return round >= FINAL_ROUND;
    }

    // ------------------------------------------------------------------
    // task-49: localised endgame text. Every historical constant/method above
    // stays the exact English contract; these helpers select EN/ZH (and are
    // wired into ZombieManager in 阶段 B-2).
    // ------------------------------------------------------------------

    /** Display / killer name: {@code World Ender} / {@code 灭世者}. */
    public static String worldEnderName(final String lang) {
        return TextNames.zombie(ZombieKind.WORLD_ENDER, lang);
    }

    /** R101 spawn banner subtitle. */
    public static String worldEnderSpawnSubtitle(final String lang) {
        return TextLang.pick(lang, WORLD_ENDER_SPAWN_SUBTITLE,
                "在 5 秒内击杀它，否则全队将被团灭！");
    }

    /** R101 wipe banner subtitle. */
    public static String worldEnderWipeSubtitle(final String lang) {
        return TextLang.pick(lang, WORLD_ENDER_WIPE_SUBTITLE,
                "闪电消灭了你的队伍！");
    }

    /** R101 wipe chat broadcast. */
    public static String worldEnderWipeBroadcast(final String lang) {
        return TextLang.pick(lang, WORLD_ENDER_WIPE_BROADCAST,
                "灭世者的闪电消灭了全队！");
    }

    /** R102 paper Old One defeat ammo-refill broadcast. */
    public static String ammoRefillMessage(final String lang) {
        return TextLang.pick(lang, AMMO_REFILL_MESSAGE, "弹药已补满！");
    }

    /** R105 victory banner title: {@code You Win!} / {@code 你赢了！} (green, user 2026-12-21). */
    public static String victoryTitle(final String lang) {
        return TextLang.pick(lang, VICTORY_TITLE, "你赢了！");
    }

    /**
     * R105 victory banner subtitle (user 2026-12-21 20:1x: "&amp;7You made it to
     * Round 105!"): {@code You made it to Round N!} / {@code 你打到了第 N 回合！}.
     *
     * <p>2026-12-23 user: settlement wording is unified to "坚持到了" for both
     * victory and defeat, so this now returns {@link #settlementSubtitle(int, String)}.</p>
     */
    public static String victorySubtitle(final int rounds, final String lang) {
        return settlementSubtitle(rounds, lang);
    }

    /** R105 victory chat broadcast in {@code lang}. */
    public static String victoryBroadcast(final int rounds, final String lang) {
        return TextLang.fmt(lang,
                "VICTORY: all {0} rounds cleared! Returning to the lobby.",
                "胜利：全部 {0} 回合已清除！即将返回大厅。", rounds);
    }

    /** Non-victory game-over chat broadcast in {@code lang}. */
    public static String gameOverBroadcast(final int round, final String lang) {
        final int reached = Math.max(0, round);
        return TextLang.fmt(lang,
                "GAME OVER! You survived to round {0}!",
                "游戏结束！你坚持到了第 {0} 回合！", reached);
    }

    /**
     * 2026-12-23 user: both victory and defeat settlements say "坚持到了第 N 回合"
     * ({@code You survived to round N!} in English). On defeat N is the current
     * round minus one (only completed rounds count); on victory N is the final
     * displayed round. Clamped at 0.
     */
    public static int settlementRounds(final int currentRound, final boolean victory) {
        return Math.max(0, currentRound - (victory ? 0 : 1));
    }

    /** Shared settlement banner subtitle for victory and defeat. */
    public static String settlementSubtitle(final int rounds, final String lang) {
        final int reached = Math.max(0, rounds);
        return TextLang.pick(lang,
                "You survived to round " + reached + "!",
                "你坚持到了第" + reached + "回合！");
    }

    /** Round self-revive chat line at round start in {@code lang}. */
    public static String roundAutoRevivedBroadcast(final int round, final int revivedCount,
                                                   final String lang) {
        return TextLang.fmt(lang,
                "Round {0}: {1} downed teammate(s) auto-revived at the spawn.",
                "第 {0} 回合：{1} 名倒地队友已在出生点自动复活。",
                round, revivedCount);
    }

    /** R101 wipe countdown actionbar line: {@code World Ender — 4.2s} / {@code 灭世者 — 4.2秒}. */
    public static String worldEnderCountdownLine(final long remainingMillis, final String lang) {
        return worldEnderName(lang) + " — " + wipeCountdownLabel(remainingMillis, lang);
    }

    /**
     * Legacy English-only settlement subtitle (kept as the English contract);
     * matches {@link #settlementSubtitle(int, String)} for {@code "en"}.
     */
    public static String victorySubtitle(final int rounds) {
        return settlementSubtitle(rounds, "en");
    }

    /**
     * [remake] actionbar countdown label for the remaining World Ender wipe
     * time, one decimal second: {@code "4.2s"}. Values <= 0 (and NaN) give
     * {@code "0.0s"}.
     */
    public static String wipeCountdownLabel(final long remainingMillis) {
        final long clamped = Math.max(0L, remainingMillis);
        return String.format(Locale.ROOT, "%.1fs", clamped / 1000.0);
    }

    /** task-49: localised wipe countdown label ({@code 4.2s} / {@code 4.2秒}). */
    public static String wipeCountdownLabel(final long remainingMillis, final String lang) {
        final long clamped = Math.max(0L, remainingMillis);
        return String.format(Locale.ROOT, TextLang.isChinese(lang) ? "%.1f秒" : "%.1fs",
                clamped / 1000.0);
    }

    /** Remaining wipe time clamped at 0; NaN-safe (non-positive -> 0). */
    public static long remainingWipeMillis(final long deadlineAtMillis, final long nowMillis) {
        if (deadlineAtMillis <= 0L) {
            return 0L;
        }
        return Math.max(0L, deadlineAtMillis - nowMillis);
    }

    /** True when a positive wipe deadline has been reached. */
    public static boolean isWipeDue(final long deadlineAtMillis, final long nowMillis) {
        return deadlineAtMillis > 0L && nowMillis >= deadlineAtMillis;
    }
}
