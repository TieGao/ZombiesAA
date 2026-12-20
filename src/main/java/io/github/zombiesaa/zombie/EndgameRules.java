package io.github.zombiesaa.zombie;

import java.util.Locale;

/**
 * Pure rules for the Alien Arcadium R101-R105 endgame (gap review G-01,
 * 2026-12-20). No Bukkit types: the self-tests load this class without the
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

    /** Archived: World Ender HP 500 (also {@link ZombieKind#WORLD_ENDER} max health). */
    public static final double WORLD_ENDER_HEALTH = 500.0;
    /** Archived NamuWiki cross-check: 20 armour. Applied as the vanilla ARMOR attribute [remake: plain attribute]. */
    public static final double WORLD_ENDER_ARMOR = 20.0;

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
    public static final double PAPER_OLD_ONE_ATTACK = 1.0;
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

    private EndgameRules() {
    }

    /** True for R102-R105 (inclusive): the Old One is the paper-holding 900 HP variant. */
    public static boolean isPaperOldOneRound(final int round) {
        return round >= PAPER_OLD_ONE_FIRST_ROUND && round <= FINAL_ROUND;
    }

    /** True for R102 only: the reward round that refills the whole team's ammo. */
    public static boolean isAmmoRefillRound(final int round) {
        return round == AMMO_REFILL_ROUND;
    }

    /** True for the final round R105 (victory "You Win!"). */
    public static boolean isFinalRound(final int round) {
        return round >= FINAL_ROUND;
    }

    /**
     * Victory subtitle kept from the previous title: {@code "All <rounds>
     * rounds cleared"} (e.g. "All 105 rounds cleared").
     */
    public static String victorySubtitle(final int rounds) {
        return "All " + rounds + " rounds cleared";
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
