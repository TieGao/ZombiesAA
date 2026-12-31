package io.github.zombiesaa.core.content;

/**
 * Pure rule constants for the three Enhanced+ remake-only skills. The user
 * supplied the cooldowns, durations, radius and damage; values needed only for
 * a Minecraft implementation (target range, armor-area shape, particle timing)
 * are marked {@code [remake]} below.
 */
public final class SkillRules {
    // ---------------------------------------------------------- Ice Bind
    /** Supplied: freeze lasts 5 seconds (100 ticks). */
    public static final int ICE_BIND_FREEZE_TICKS = 100;
    /** Supplied: the post-freeze 50% slow lasts another 5 seconds. */
    public static final int ICE_BIND_SLOW_TICKS = 100;
    /** Ice Bind frozen-phase particle count per visual pulse. */
    public static final int ICE_FROZEN_PARTICLE_COUNT = 8;
    /** Slow-phase / Frozen Bullets particle count: exactly 25% of the frozen pulse. */
    public static final int ICE_SLOW_PARTICLE_COUNT = ICE_FROZEN_PARTICLE_COUNT / 4;
    /** Continuous ice-aura particle cadence (every 2 server ticks). */
    public static final int ICE_VISUAL_INTERVAL_TICKS = 2;
    /** [remake] high Slowness amplifier used as the root while frozen. */
    public static final int ICE_BIND_ROOT_AMPLIFIER = 250;
    /** Supplied: 75% of the target's maximum health as instant fire-type damage. */
    public static final double ICE_BIND_FIRE_MAX_HEALTH_FRACTION = 0.75;

    // ------------------------------------------- Magic Armor / Undying Form
    /**
     * Supplied: the armor transformation and sword attachment last 12 seconds
     * (2026-12-31 user: 不灭魔躯 is Magic Armor — upgraded in place from 8 s to
     * the 12 s demonic form).
     */
    public static final int MAGIC_ARMOR_DURATION_TICKS = 240;
    /** Supplied (不灭魔躯): incoming damage −30% while the form is active. */
    public static final double MAGIC_ARMOR_INCOMING_MULTIPLIER = 0.7;
    /** Supplied (不灭魔躯): outgoing damage +30% while the form is active. */
    public static final double MAGIC_ARMOR_OUTGOING_MULTIPLIER = 1.3;
    /** [remake] dark-red demonic aura particle cadence (every 2 ticks). */
    public static final int MAGIC_ARMOR_AURA_INTERVAL_TICKS = 2;
    /** [remake] dark-red demonic ring radius for the form burst. */
    public static final double MAGIC_ARMOR_RING_RADIUS = 1.4;
    /** Supplied: Protection IV on the granted Netherite armor. */
    public static final int MAGIC_ARMOR_PROTECTION_LEVEL = 4;
    /** Supplied: the giant sword deals 100 damage ignoring armor. */
    public static final double MAGIC_ARMOR_SWORD_DAMAGE = 100.0;
    /** [remake] horizontal-ish 3D radius around the struck target for the sword AOE. */
    public static final double MAGIC_ARMOR_SWORD_RADIUS = 4.0;
    /** Supplied: the Magic Armor special (right-click thrown sword) has a 2s cooldown. */
    public static final long MAGIC_ARMOR_SWORD_COOLDOWN_MILLIS = 2_000L;
    /** [remake] max aim distance for the right-click thrown-sword target. */
    public static final double MAGIC_ARMOR_SWORD_THROW_RANGE = 30.0;
    /** [remake] minimum fallback distance for the thrown-sword aim point. */
    public static final double MAGIC_ARMOR_SWORD_MIN_TARGET_DISTANCE = 2.0;
    /** [remake] flight time of the thrown sword before its AOE impact. */
    public static final int MAGIC_ARMOR_SWORD_THROW_TICKS = 6;
    /** [remake] height of the thrown-sword visual arc above the straight line. */
    public static final double MAGIC_ARMOR_SWORD_ARC_HEIGHT = 1.25;

    // -------------------------------------------------------- Meteor Strike
    /** Supplied: the aimed circular area has radius 5 blocks. */
    public static final double METEOR_RADIUS = 5.0;
    /** Supplied: the meteor field lasts 10 seconds. */
    public static final int METEOR_DURATION_TICKS = 200;
    /** Supplied: 40 damage per second while inside the circle. */
    public static final double METEOR_DAMAGE_PER_SECOND = 40.0;
    /** One supplied-damage pulse per second (20 ticks). */
    public static final int METEOR_PULSE_TICKS = 20;
    /** The task checks entry/exit, slow state and falling visuals every tick. */
    public static final int METEOR_CHECK_TICKS = 1;
    /** [remake] maximum aim/placement distance for the targeted circle. */
    public static final double METEOR_TARGET_RANGE = 30.0;
    /** [remake] clamp when the ray misses every block (e.g. looking at the sky). */
    public static final double METEOR_MIN_TARGET_DISTANCE = 2.0;
    /** [remake] top cloud / falling-star height above the circle's centre (5 blocks). */
    public static final double METEOR_FALL_HEIGHT = 5.0;
    /** [remake] vertical tolerance for targets above/below the aimed circle. */
    public static final double METEOR_VERTICAL_TOLERANCE = 6.0;

    // --------------------------------------------------------- cooldown data
    /** Supplied: Ice Bind cooldown, 40 seconds. */
    public static final long ICE_BIND_COOLDOWN_MILLIS = 40_000L;
    /** Supplied: Meteor Strike cooldown, 45 seconds. */
    public static final long METEOR_COOLDOWN_MILLIS = 45_000L;
    /**
     * Protection for every skill cast: even in /zgui skill-no-cooldown mode a
     * skill cannot be recast sooner than one second after its previous cast.
     */
    public static final long SKILL_CAST_INTERVAL_GUARD_MILLIS = 1_000L;
    /** Supplied: Magic Armor's no-armor / Leather cooldown, 100 seconds. */
    public static final long MAGIC_ARMOR_DEFAULT_COOLDOWN_MILLIS = 100_000L;
    /** [remake / later tier] Full Protection IV armor option cooldown, 30 seconds. */
    public static final long MAGIC_ARMOR_PROTECTION_IV_COOLDOWN_MILLIS = 30_000L;

    private SkillRules() {
    }

    /**
     * Supplied Magic Armor cooldown ladder. The 30-second Protection IV tier
     * requires both the later-tier option and a full Protection IV armor set;
     * without it, the highest ordinary tier is 40 seconds (full diamond).
     */
    public static long magicArmorCooldownMillis(final ArmorTier tier,
                                                final boolean fullProtectionFourSet,
                                                final boolean protectionTierEnabled) {
        if (protectionTierEnabled && fullProtectionFourSet) {
            return MAGIC_ARMOR_PROTECTION_IV_COOLDOWN_MILLIS;
        }
        if (tier == null || tier == ArmorTier.LEATHER_SET) {
            return MAGIC_ARMOR_DEFAULT_COOLDOWN_MILLIS;
        }
        return switch (tier) {
            case LEATHER_SET -> MAGIC_ARMOR_DEFAULT_COOLDOWN_MILLIS;
            case GOLD_SET -> 90_000L;
            case IRON_SET -> 80_000L;
            case DIAMOND_BOOTS -> 70_000L;
            case DIAMOND_HELMET -> 60_000L;
            case DIAMOND_LEGGINGS -> 50_000L;
            case DIAMOND_CHESTPLATE -> 40_000L;
        };
    }
}
