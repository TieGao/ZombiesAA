package io.github.zombiesaa.core.content;

import java.util.Locale;

/**
 * Pure rules for the map-only Blow Dart family.
 *
 * <p>Published by {@code 02_数值表/武器资料与机制全解.md}: a hit poisons for
 * 1 HP every 0.5 s and slows the target; Pig Zombie is immune to the poison.
 * Poison duration and Slowness strength are not published, so the constants
 * below are documented {@code [remake]} tuning values. The Pig Zombie profile
 * ({@code de_pig_zombie}) is checked before its reused AA slot so other
 * pig-named profiles are not misclassified.</p>
 */
public final class BlowDartRules {
    /** [remake] total poison duration after a hit. */
    public static final long POISON_DURATION_MILLIS = 4_000L;

    /** Published poison cadence: one 1-HP tick every 0.5 s. */
    public static final long POISON_TICK_INTERVAL_MILLIS = 500L;

    /** Published poison damage per cadence tick. */
    public static final double POISON_TICK_DAMAGE = 1.0;

    /** [remake] Slowness duration applied to every hit target (including poison-immune Pig Zombies). */
    public static final long SLOW_DURATION_MILLIS = 4_000L;

    /** [remake] Slowness amplifier (0 = Slowness I, a modest slow). */
    public static final int SLOW_AMPLIFIER = 0;

    /** DE Pig Zombie profile id. */
    public static final String DE_PIG_ZOMBIE_PROFILE = "de_pig_zombie";

    private BlowDartRules() {
    }

    /** Whether {@code type} is a Blow Dart form. */
    public static boolean isBlowDart(final WeaponType type) {
        return type != null && type.getFamily() == WeaponFamily.BLOW_DART;
    }

    /** Number of 1-HP poison ticks in one full duration (8 ticks at 4 s). */
    public static int poisonTickCount() {
        return (int) (POISON_DURATION_MILLIS / POISON_TICK_INTERVAL_MILLIS);
    }

    /**
     * Whether the poison portion is refused for this target. A non-blank
     * map-profile id wins over the reused base kind; null profile falls back
     * to the base {@link ZombieKind#PIG_ZOMBIE}. Slowing is separate and
     * still applies (the source only says Pig Zombie is immune to poison).
     */
    public static boolean isPoisonImmune(final ZombieKind kind, final String profileId) {
        if (profileId != null && !profileId.isBlank()) {
            return DE_PIG_ZOMBIE_PROFILE.equals(profileId.trim().toLowerCase(Locale.ROOT));
        }
        return kind == ZombieKind.PIG_ZOMBIE;
    }
}
