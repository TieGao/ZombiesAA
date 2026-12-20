package io.github.zombiesaa.game;

import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.zombie.ZombieKind;

/**
 * Pure (JDK-only) text data for the player-facing feedback lines fixed from
 * the 2026-12-20 in-game screenshots: Lightning Rod strike chat + cast gold,
 * the empty-ammo chat hint and the purchase-machine lines (weapon / ammo
 * refill / armor purchase success, the Ultimate Machine success target and
 * the generic insufficient-gold text).
 *
 * <p>No Bukkit or Adventure types live here, so the dependency-free
 * self-tests can load this class without the Paper API on the classpath. The
 * runtime layers ({@code GameRuntimeBase}, {@code WeaponCombat},
 * {@code WeaponSkills}, the component machines) use these strings/segments as
 * the single source of truth and only add the colour spans around them.</p>
 */
public final class GameFeedbackText {
    private GameFeedbackText() {
    }

    /** Generic insufficient-gold line now shared by every purchase machine. */
    public static final String NOT_ENOUGH_GOLD = "You don't have enough Gold!";

    // ---------------------------------------------------------- Lightning Rod

    /** Source label of the Lightning Rod cast gold line: {@code +50 Gold (Lightning Rod)}. */
    public static final String LIGHTNING_ROD_SOURCE = "Lightning Rod";

    /** Short name used for {@link ZombieKind#WORM_ZOMBIE} in the single-target line (screenshot shows "Worm"). */
    public static final String WORM_SHORT_NAME = "Worm";

    /** Fallback when a struck entity has no tracked kind and no entity name. */
    public static final String UNKNOWN_TARGET_NAME = "Zombie";

    /**
     * Name shown for a single Lightning Rod target: the tracked kind's display
     * name, except {@link ZombieKind#WORM_ZOMBIE} (display name "Worm Zombie")
     * which the screenshot shows as {@code Worm}. Unknown kinds fall back to
     * the entity's own name, then {@link #UNKNOWN_TARGET_NAME}.
     */
    public static String lightningRodTargetName(final ZombieKind kind, final String fallbackName) {
        if (kind == ZombieKind.WORM_ZOMBIE) {
            return WORM_SHORT_NAME;
        }
        if (kind != null) {
            return kind.displayName();
        }
        return fallbackName == null || fallbackName.isBlank() ? UNKNOWN_TARGET_NAME : fallbackName;
    }

    /**
     * Plain text of the Lightning Rod strike chat line:
     * {@code You struck <N> enemies with your Lightning Rod Skill!} for two or
     * more struck enemies, or {@code You struck <Name> with your Lightning Rod
     * Skill!} for exactly one.
     */
    public static String lightningRodStrikeLine(final int hit, final String singleTargetName) {
        if (hit >= 2) {
            return "You struck " + hit + " enemies with your " + LIGHTNING_ROD_SOURCE + " Skill!";
        }
        final String name = singleTargetName == null || singleTargetName.isBlank()
                ? UNKNOWN_TARGET_NAME : singleTargetName;
        return "You struck " + name + " with your " + LIGHTNING_ROD_SOURCE + " Skill!";
    }

    // ------------------------------------------------------------- empty ammo

    /** Empty-ammo hint, red lead-in up to the first blue keyword. */
    public static final String OUT_OF_AMMO_PREFIX =
            "This weapon is out of ammo! You can refill ammo at the place that you purchased the weapon, with the ";

    /** Blue keyword "Max Ammo". */
    public static final String MAX_AMMO_LABEL = "Max Ammo";

    /** Blue keyword "Power Up". */
    public static final String POWER_UP_LABEL = "Power Up";

    /** Red continuation between the blue keywords and the wall-shop name. */
    public static final String OUT_OF_AMMO_MIDDLE = ", or at the ";

    /** "Refill Ammo wall shop" phrase (kept red per the task's colour breakdown). */
    public static final String REFILL_AMMO_WALL_SHOP_LABEL = "Refill Ammo wall shop";

    /** Full empty-ammo chat line (screenshot ③), plain text. */
    public static final String OUT_OF_AMMO_FULL = OUT_OF_AMMO_PREFIX + MAX_AMMO_LABEL + " " + POWER_UP_LABEL
            + OUT_OF_AMMO_MIDDLE + REFILL_AMMO_WALL_SHOP_LABEL + ".";

    // -------------------------------------------------------- gold gain lines

    /**
     * Plain text of a gold-gain chat line: {@code +<gold> Gold}, then
     * {@code " (Critical Hit)"} for a critical hit, then {@code " (<sourceTag>)"}
     * when a source tag is given (e.g. {@code +50 Gold (Lightning Rod)}).
     * Never contains a running balance (powerup-dev's 2026-12-20 removal is
     * preserved).
     */
    public static String goldLine(final long gold, final boolean critical, final String sourceTag) {
        final StringBuilder line = new StringBuilder();
        line.append('+').append(Math.max(0L, gold)).append(" Gold");
        if (critical) {
            line.append(" (Critical Hit)");
        }
        if (sourceTag != null && !sourceTag.isBlank()) {
            line.append(" (").append(sourceTag).append(')');
        }
        return line.toString();
    }

    /** Convenience: plain gold-gain line without a source tag. */
    public static String goldLine(final long gold, final boolean critical) {
        return goldLine(gold, critical, null);
    }

    // ------------------------------------------------------- purchase machine lines

    /** Plain text of a weapon-shop purchase success line: {@code You purchased <Weapon>!}. */
    public static String weaponPurchaseLine(final String weaponName) {
        return "You purchased " + weaponName + "!";
    }

    /** Plain text of an ammo-refill success line: {@code You refilled your <Weapon>!}. */
    public static String ammoRefillLine(final String weaponName) {
        return "You refilled your " + weaponName + "!";
    }

    /** Plain text of an armor-shop purchase success line: {@code You purchased <Armor>!}. */
    public static String armorPurchaseLine(final String armorName) {
        return "You purchased " + armorName + "!";
    }

    // --------------------------------------------------------- Ultimate Machine

    /**
     * Target-tier text of the Ultimate Machine success line for the upgraded
     * weapon.
     *
     * <p>2026-12-20 final rule (C6): the Double Barrel Shotgun is a genuine
     * multi-tier chain, so its I/II/III forms read {@code Ultimate I} /
     * {@code Ultimate II} / {@code Ultimate III}. The single-form families
     * (Pistol/Rifle/Shotgun/Flamethrower/Zapper), whose own tier label is
     * already {@code Ultimate}, read plain {@code Ultimate}. Genuine
     * multi-tier chains keep the reached form's own display name so an
     * intermediate step never claims to be Ultimate: Gold Digger {@code I..V},
     * Rainbow Rifle {@code I..III}, and {@code Upgraded Puncher}.
     */
    public static String ultimateUpgradeTarget(final WeaponType upgraded) {
        if (upgraded == null) {
            return "Ultimate";
        }
        // Single-form Ultimate families advertise their own tier label.
        if ("Ultimate".equals(upgraded.getUpgradeTierLabel())) {
            return "Ultimate";
        }
        // DBSG is multi-tier: "Ultimate I" / "Ultimate II" / "Ultimate III".
        if (upgraded.getFamily() == WeaponFamily.DOUBLE_BARREL_SHOTGUN) {
            final String tier = upgraded.getUpgradeTierLabel();
            return tier == null || tier.isBlank() || "Base".equals(tier) ? "Ultimate" : "Ultimate " + tier;
        }
        return upgraded.getDisplayName();
    }

    /**
     * Plain text of the Ultimate Machine success line:
     * {@code You have upgraded your <current> to <target>!}
     */
    public static String ultimateUpgradeLine(final WeaponType current, final WeaponType upgraded) {
        final String held = current == null ? "" : current.getDisplayName();
        return "You have upgraded your " + held + " to " + ultimateUpgradeTarget(upgraded) + "!";
    }
}
