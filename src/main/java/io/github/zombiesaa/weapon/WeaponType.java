package io.github.zombiesaa.weapon;

/**
 * Static data for the starting Knife and the three base guns implemented for
 * the AA original-mechanics slice. Pure enum; no Bukkit/Paper types.
 *
 * <p>Gun numbers come from {@code 02_数值表/武器数值表.md} (Hypixel Wiki main
 * table; NamuWiki agrees for these three weapons):</p>
 * <ul>
 *   <li>Pistol: 6 damage, 1 projectile, 300 reserve / 10 clip, 0.5 s fire
 *       interval, 1.5 s reload, 10 gold per hit.</li>
 *   <li>Rifle: 6 damage, 1 projectile, 288 reserve / 32 clip, 0.2 s fire
 *       interval, 1.5 s reload, 7 gold per hit.</li>
 *   <li>Shotgun: 4.5 damage x 10 projectiles, 65 reserve / 5 shells, 1.4 s
 *       fire interval, 1.5 s reload, 8 gold per projectile hit.</li>
 *   <li>Knife: 6 damage, unlimited ammo, 0.5 s swing interval, 10 gold per
 *       hit (kept here so the hit-gold economy has one source of truth).</li>
 * </ul>
 *
 * <p>"Ammo" in the Wiki table is interpreted as reserve ammo in addition to
 * the clip, matching the M2 Pistol choice and the reference plugin's
 * {@code AmmoData(ammo, clip)}. This remains a documented interpretation,
 * not a captured in-game value for every gun.</p>
 *
 * <p>For the melee/infinite weapon {@link #KNIFE}, magazine size, reserve and
 * reload time are all 0 and {@link #isInfiniteAmmo()} is {@code true}; do not
 * print "0/0" for it in a HUD -- check {@link #isInfiniteAmmo()} and show an
 * infinite symbol instead.</p>
 */
public enum WeaponType {
    KNIFE("knife", "Knife", 6.0, 1, 10L, 0, 0, 500L, 0L, true, true, 0.0),
    PISTOL("pistol", "Pistol", 6.0, 1, 10L, 10, 300, 500L, 1500L, false, false, 0.0),
    RIFLE("rifle", "Rifle", 6.0, 1, 7L, 32, 288, 200L, 1500L, false, false, 0.0),
    SHOTGUN("shotgun", "Shotgun", 4.5, 10, 8L, 5, 65, 1400L, 1500L, false, false, 18.0);

    private final String id;
    private final String displayName;
    private final double damage;
    private final int pellets;
    private final long hitGold;
    private final int magazineSize;
    private final int reserveAmmo;
    private final long fireIntervalMillis;
    private final long reloadMillis;
    private final boolean melee;
    private final boolean infiniteAmmo;
    private final double spreadDegrees;

    WeaponType(final String id, final String displayName, final double damage,
               final int pellets, final long hitGold, final int magazineSize,
               final int reserveAmmo, final long fireIntervalMillis, final long reloadMillis,
               final boolean melee, final boolean infiniteAmmo, final double spreadDegrees) {
        this.id = id;
        this.displayName = displayName;
        this.damage = damage;
        this.pellets = pellets;
        this.hitGold = hitGold;
        this.magazineSize = magazineSize;
        this.reserveAmmo = reserveAmmo;
        this.fireIntervalMillis = fireIntervalMillis;
        this.reloadMillis = reloadMillis;
        this.melee = melee;
        this.infiniteAmmo = infiniteAmmo;
        this.spreadDegrees = spreadDegrees;
    }

    /** Stable lowercase id used in item PDC data, e.g. {@code "rifle"} / {@code "shotgun"}. */
    public String getId() {
        return id;
    }

    /** Human-readable name, e.g. {@code "Rifle"} / {@code "Shotgun"}. */
    public String getDisplayName() {
        return displayName;
    }

    /** Damage per projectile hit from the weapon table (Shotgun: per pellet). */
    public double getDamage() {
        return damage;
    }

    /** Projectiles fired per trigger pull; 10 pellets for the Shotgun, 1 otherwise. */
    public int getPellets() {
        return pellets;
    }

    /**
     * Base gold for one projectile hit at 100% multiplier, before critical
     * bonuses. Shotgun's 8 G is per pellet. This is the "每发金币" column of
     * the weapon table: gold is earned on hits, not as a separate kill bonus.
     */
    public long getHitGold() {
        return hitGold;
    }

    /** Rounds/shells per full magazine; 0 for unlimited-ammo weapons. */
    public int getMagazineSize() {
        return magazineSize;
    }

    /** Initial (and refill) reserve ammo; 0 for unlimited-ammo weapons. */
    public int getReserveAmmo() {
        return reserveAmmo;
    }

    /** Minimum delay between two trigger pulls, in milliseconds. */
    public long getFireIntervalMillis() {
        return fireIntervalMillis;
    }

    /** Time a reload takes, in milliseconds; 0 when the weapon cannot reload. */
    public long getReloadMillis() {
        return reloadMillis;
    }

    /** Whether this is a melee weapon (Knife). */
    public boolean isMelee() {
        return melee;
    }

    /** Whether this weapon is a gun (Pistol/Rifle/Shotgun). */
    public boolean isFirearm() {
        return !melee;
    }

    /**
     * Whether ammo is unlimited (Knife). When true the weapon never consumes
     * ammo, never returns EMPTY and cannot reload.
     */
    public boolean isInfiniteAmmo() {
        return infiniteAmmo;
    }

    /**
     * Half-angle of the Shotgun blast cone in degrees. 0 for single-projectile
     * weapons (exact crosshair aim). The original calls it "10 pellets, very
     * strong at close range" but does not publish the cone angle; 18 degrees
     * is a {@code [remake]} approximation, confined to this one constant. The
     * runtime uses this cone for an AOE blast: every zombie in the cone takes
     * at least one of the 10 pellets, instead of throwing 10 tiny random rays.
     */
    public double getSpreadDegrees() {
        return spreadDegrees;
    }

    /**
     * Looks up a weapon by its PDC id. Matching is exact (case-sensitive).
     *
     * @param id id such as {@code "knife"} or {@code "pistol"}; may be null
     * @return the matching type, or {@code null} for null/unknown ids
     */
    public static WeaponType byId(final String id) {
        if (id == null) {
            return null;
        }
        for (final WeaponType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return null;
    }
}
