package io.github.zombiesaa.zombie;

/**
 * Pure routing rule for the M5 UFO airdrop (user feedback 2026-12-19 16:0x:
 * "from round 12 onward monsters fall from the sky (UFO airdrop), they carry
 * Slow Falling and the buff is cleared on landing").
 *
 * <p>17:3x final rule (after tofix3 + the zombiesutils-core wave data): from
 * round {@link #FROM_ROUND} (12) on, <b>Sentinel only</b> is delivered by the
 * central UFO airdrop (it never spawns at the windows). Other kinds spawn
 * normally (Giants at the three street points).</p>
 *
 * <p>Note: the archived NamuWiki-derived table said "Round 10 起 UFO 开始降落
 * 怪物"; the player's live observation (followed here) is R12 onward.</p>
 */
public final class UfoDropRules {
    /** First round with a UFO airdrop. */
    public static final int FROM_ROUND = 12;

    private UfoDropRules() {
    }

    /** True for rounds that have a UFO airdrop wave. */
    public static boolean isDropRound(final int roundNumber) {
        return roundNumber >= FROM_ROUND;
    }

    /**
     * Kinds delivered by the UFO airdrop: only Sentinel (tofix3: "不会在窗户里
     * 生成，只会在 UFO 里生成"). The zombiesutils wave data has no UFO spawn
     * class; the sky-drop is therefore a Sentinel-only delivery from R12 on
     * (the earlier "whole first wave is airdropped" rule was too broad — it
     * would also have dropped e.g. R30 wave-0's diamond giant and non-airdrop
     * kinds that the mod data shows as WINDOW/SLIME/GHAST/GIANT/GOLEM spawns).
     */
    public static boolean isAirdropKind(final ZombieKind kind) {
        return kind == ZombieKind.SENTINEL;
    }
}
