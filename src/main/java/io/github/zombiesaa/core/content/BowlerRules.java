package io.github.zombiesaa.core.content;

/**
 * Pure rules for the Prison-only Bowler / Baller melee weapon.
 *
 * <p>Published by {@code 02_数值表/DE_BB_PR_三图机制数值机器与特色武器探查.md}:
 * a low-damage melee control weapon costing 1200 G, damage 4 (upgraded 6),
 * and a hit slow/stun of 1.0 s -> 1.5 s after upgrading. It occupies the melee
 * slot (slot 1, like Knife/The Puncher). The Slowness amplifier and the exact
 * "stun" implementation are {@code [remake]} choices: a high-level Slowness
 * root without touching AI.</p>
 */
public final class BowlerRules {
    /** Published base stun/slow duration. */
    public static final long BASE_STUN_MILLIS = 1_000L;

    /** Published upgraded stun/slow duration. */
    public static final long UPGRADED_STUN_MILLIS = 1_500L;

    /** [remake] heavy Slowness root, same scheme as the Elder Gun stun. */
    public static final int STUN_SLOWNESS_AMPLIFIER = 250;

    private BowlerRules() {
    }

    /** Whether {@code type} belongs to the Bowler/Baller melee chain. */
    public static boolean isBowler(final WeaponType type) {
        return type != null && type.getFamily() == WeaponFamily.BOWLER;
    }

    /** Stun duration in server ticks: 20 base / 30 upgraded; 0 for non-Bowlers. */
    public static int stunDurationTicks(final WeaponType type) {
        if (!isBowler(type)) {
            return 0;
        }
        return type == WeaponType.BALLER
                ? (int) (UPGRADED_STUN_MILLIS / 50L)
                : (int) (BASE_STUN_MILLIS / 50L);
    }
}
