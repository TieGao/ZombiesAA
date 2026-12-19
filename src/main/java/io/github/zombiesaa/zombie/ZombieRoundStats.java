package io.github.zombiesaa.zombie;

/**
 * Per-round stat adjustments for the R1–30 spawn table (M5, from the user's
 * tofix3 NamuWiki notes, 2026-12-19 16:59).
 *
 * <p>Alien (普通僵尸) health anchors given in the notes: Round 8 = 22,
 * Round 11 = 25, Round 15 = 30, Round 17 = 34, Round 50 = 80 HP. We use those
 * anchors and the previous value (20, the M2 placeholder) as the base,
 * stepping at each anchor round. Other kinds keep their {@link ZombieKind}
 * placeholder health (Space Grunt's "初始生命值为25" is reflected directly in
 * {@link ZombieKind#SPACE_GRUNT}; Pig Zombie R4 = 20 in
 * {@link ZombieKind#PIG_ZOMBIE}).</p>
 *
 * <p>Round-dependent hand weapons (also from tofix3) are in
 * {@link #mainHandForRound(ZombieKind, int)}: Alien switches wood axe → stone
 * axe at R8 → iron axe at R9; Space Grunt switches stone sword → iron sword at
 * R18 → diamond sword at R29.</p>
 *
 * <p>R31-R60 added kinds ({@code the_old_one}, {@code mega_magma},
 * {@code mini_space_blaster}, {@code charged_creeper})
 * have no archived per-round growth data, so they keep the constant
 * {@link ZombieKind} HP and their appearance's hand item (the default branches
 * below) — documented as a known gap in {@code docs/M5_31-60回合刷怪.md}.</p>
 */
public final class ZombieRoundStats {
    private ZombieRoundStats() {
    }

    /** Max health a regular (non-overridden) spawn of {@code kind} has at {@code roundNumber}. */
    public static double maxHealth(final ZombieKind kind, final int roundNumber) {
        if (kind == ZombieKind.ALIEN) {
            if (roundNumber >= 50) {
                return 80.0;
            }
            if (roundNumber >= 17) {
                return 34.0;
            }
            if (roundNumber >= 15) {
                return 30.0;
            }
            if (roundNumber >= 11) {
                return 25.0;
            }
            if (roundNumber >= 8) {
                return 22.0;
            }
            return 20.0;
        }
        return kind.maxHealth();
    }

    /**
     * The round-dependent melee weapon material for Alien / Space Grunt, or
     * {@code null} to keep the appearance's own main-hand item.
     * (tofix3: Alien wood axe below R8, stone axe at R8, iron axe from R9;
     * Space Grunt stone sword below R18, iron sword R18–28, diamond sword from R29.)
     */
    public static String mainHandForRound(final ZombieKind kind, final int roundNumber) {
        if (kind == ZombieKind.ALIEN) {
            if (roundNumber >= 9) {
                return "IRON_AXE";
            }
            if (roundNumber >= 8) {
                return "STONE_AXE";
            }
            return "WOODEN_AXE";
        }
        if (kind == ZombieKind.SPACE_GRUNT) {
            if (roundNumber >= 29) {
                return "DIAMOND_SWORD";
            }
            if (roundNumber >= 18) {
                return "IRON_SWORD";
            }
            return "STONE_SWORD";
        }
        return null;
    }
}
