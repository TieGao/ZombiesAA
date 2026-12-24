package io.github.zombiesaa.core.content;

import java.util.List;

/**
 * The ten Alien Arcadium weapon families represented by the 27 forms in
 * {@link WeaponType}.
 *
 * <p>Families group the base weapon with its upgrade chain. They are pure
 * catalog metadata (no Bukkit/Paper types, no mutable state) and are ordered
 * as Knife, the three base guns, then the other AA families from
 * {@code 02_数值表/武器资料与机制全解.md} and
 * {@code 09_AA复刻/docs/插件缺口-武器与组件.md}.</p>
 *
 * <p>{@link #getBaseType()} and {@link #getForms()} delegate to
 * {@link WeaponType}, so there is no static initialization cycle between the
 * two enums.</p>
 */
public enum WeaponFamily {
    /** Starting knife family (one form). */
    KNIFE("knife", "Knife"),
    /** Pistol family: base plus Ultimate. */
    PISTOL("pistol", "Pistol"),
    /** Rifle family: base plus Ultimate. */
    RIFLE("rifle", "Rifle"),
    /** Shotgun family: base plus Ultimate. */
    SHOTGUN("shotgun", "Shotgun"),
    /** Flamethrower family: base plus Ultimate. */
    FLAMETHROWER("flamethrower", "Flamethrower"),
    /** Gold Digger family: base plus tiers I-V (six forms). */
    GOLD_DIGGER("gold_digger", "Gold Digger"),
    /** The Puncher family: base plus Upgraded. */
    PUNCHER("puncher", "The Puncher"),
    /** Zombie Zapper family: base plus Ultimate. */
    ZAPPER("zapper", "Zombie Zapper"),
    /** Rainbow Rifle family: base plus tiers I-III (four forms). */
    RAINBOW_RIFLE("rainbow_rifle", "Rainbow Rifle"),
    /** Double Barrel Shotgun family: base plus tiers I-III (four forms). */
    DOUBLE_BARREL_SHOTGUN("double_barrel_shotgun", "Double Barrel Shotgun"),
    /**
     * Sniper family (base + Ultimate) — a <b>map-only</b> Standard30 family
     * (Dead End / Bad Blood / Prison weapon shop). It is appended after the
     * ten AA families so every AA ordinal is unchanged; the AA catalog
     * characterisation snapshot filters it out via {@link #isAlienArcadium()}.
     */
    SNIPER("sniper", "Sniper"),
    /**
     * Rocket Launcher family (base + Ultimate) — a <b>map-only</b> Standard30
     * family sold by Dead End and Prison. Appended after the AA families so
     * every AA ordinal is unchanged; {@link #isAlienArcadium()} filters it.
     */
    ROCKET_LAUNCHER("rocket_launcher", "Rocket Launcher"),
    /**
     * Elder Gun family (base + Ultimate) — <b>map-only</b> Standard30 Lucky
     * Chest weapon (Dead End / Bad Blood). Appended after the AA families so
     * AA ordinals stay unchanged.
     */
    ELDER_GUN("elder_gun", "Elder Gun"),
    /**
     * Zombie Soaker family (base + Ultimate) — <b>map-only</b> Standard30
     * Lucky Chest weapon (Dead End / Bad Blood). Deals bonus damage to
     * fire-type enemies (3x base, 4x Ultimate).
     */
    ZOMBIE_SOAKER("zombie_soaker", "Zombie Soaker"),
    /**
     * Blow Dart family (base + Ultimate) — <b>map-only</b> Standard30 Lucky
     * Chest weapon (Dead End / Bad Blood): poison every 0.5 s + Slowness on
     * hit; Pig Zombie is immune to the poison.
     */
    BLOW_DART("blow_dart", "Blow Dart"),
    /**
     * Nail Gun family (Base + I/II/III) — <b>map-only</b> Prison weapon sold
     * for 820 G: very short range, low damage, 1200 ammo (highest reserve).
     */
    NAIL_GUN("nail_gun", "Nail Gun"),
    /**
     * Rail Gun family (Base + I/II/III) — <b>map-only</b> Prison weapon sold
     * for 820 G: ten bullets per shot, full penetration along the ray.
     */
    RAIL_GUN("rail_gun", "Rail Gun"),
    /**
     * Black Hole Gun — <b>map-only</b> Prison secret weapon (2150 G): one
     * form only, 20 damage, 8 shots, pulls/roots nearby enemies for 7 s even
     * bosses.
     */
    BLACK_HOLE_GUN("black_hole_gun", "Black Hole Gun"),
    /**
     * Bowler / Baller — <b>map-only</b> Prison melee control weapon (slot 1,
     * 1200 G): base Bowler 4 damage / 1.0 s stun, upgraded Baller 6 damage /
     * 1.5 s stun.
     */
    BOWLER("bowler", "Bowler");

    private final String id;
    private final String displayName;

    WeaponFamily(final String id, final String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    /**
     * Stable lowercase family id, e.g. {@code "gold_digger"}.
     *
     * @return the stable lowercase id
     */
    public String getId() {
        return id;
    }

    /**
     * Human-readable family name, e.g. {@code "Gold Digger"}.
     *
     * @return the display name
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * Returns the tier-0 form of this family (for example
     * {@link WeaponType#GOLD_DIGGER}). Never {@code null} for a family
     * constant.
     *
     * @return the base weapon form
     */
    public WeaponType getBaseType() {
        return WeaponType.baseOf(this);
    }

    /**
     * Returns every form of this family in upgrade order, starting with the
     * base form and ending with the highest tier. The returned list is
     * unmodifiable.
     *
     * @return unmodifiable forms in upgrade order
     */
    public List<WeaponType> getForms() {
        return WeaponType.formsOf(this);
    }

    /**
     * Whether this family belongs to the original Alien Arcadium 27-form
     * catalog. Families appended after the ten AA families (currently
     * {@link #SNIPER}, {@link #ROCKET_LAUNCHER}, {@link #ELDER_GUN},
     * {@link #ZOMBIE_SOAKER}, {@link #BLOW_DART}, {@link #NAIL_GUN},
     * {@link #RAIL_GUN}, {@link #BLACK_HOLE_GUN} and {@link #BOWLER}) return
     * false; every AA ordinal and behaviour is unchanged.
     */
    public boolean isAlienArcadium() {
        return ordinal() < SNIPER.ordinal();
    }

    /** The ten AA families in enum order (map-only families filtered out). */
    public static List<WeaponFamily> aaFamilies() {
        final List<WeaponFamily> result = new java.util.ArrayList<>(10);
        for (final WeaponFamily family : values()) {
            if (family.isAlienArcadium()) {
                result.add(family);
            }
        }
        return java.util.Collections.unmodifiableList(result);
    }

    /**
     * Looks up a family by its stable id. Matching is exact and
     * case-sensitive.
     *
     * @param id id such as {@code "rainbow_rifle"}; may be null
     * @return the matching family, or {@code null} for null/unknown ids
     */
    public static WeaponFamily byId(final String id) {
        if (id == null) {
            return null;
        }
        for (final WeaponFamily family : values()) {
            if (family.id.equals(id)) {
                return family;
            }
        }
        return null;
    }
}
