package io.github.zombiesaa.zombie;

import java.util.Locale;

/**
 * Every enemy kind spawned across rounds 1-60 of Alien Arcadium (18 kinds from
 * R1-R30 plus 4 added for R31-R60), plus {@link #EARTHWORM}, the small variant
 * a Worm Zombie turns into on death (summoned, not listed in the round tables).
 *
 * <p>The kind names (and which rounds use them) come from the archived wave
 * table {@code 02_数值表/AA全回合刷怪表.json} and the zombiesutils-core 2.7.1
 * wave data ({@code tools/moddata/wavedata_aa.json}). The local archive has
 * <strong>no official HP/damage/speed numbers</strong> for most AA monsters:
 * {@link #ALIEN} and {@link #EYE_HUNTER} keep their original round-1 M2
 * placeholder values, and most of the later kinds are explicit "M5 playable
 * placeholders" that must be replaced when real data is found. A few R31-R60
 * additions do have an archived anchor (see the per-constant javadoc).</p>
 *
 * <p>{@link #ranged()} marks a ranged / special-threat kind; not all of those
 * are wired to a custom ranged attack yet. Keep this enum free of Bukkit
 * types so pure-JDK tests and {@code MapLoader} can use it.</p>
 */
public enum ZombieKind {
    ALIEN("alien", "Alien", 20.0, 3.0, 0.23, false),
    EYE_HUNTER("eye_hunter", "Eye Hunter", 20.0, 2.0, 0.25, true),
    PIG_ZOMBIE("pig_zombie", "Pig Zombie", 20.0, 3.0, 0.23, false),
    SPACE_GRUNT("space_grunt", "Space Grunt", 25.0, 4.0, 0.25, false),
    WORM_ZOMBIE("worm_zombie", "Worm Zombie", 20.0, 3.0, 0.25, false),
    SPACE_BLASTER("space_blaster", "Space Blaster", 28.0, 4.0, 0.22, true),
    RAINBOW_ZOMBIE("rainbow_zombie", "Rainbow Zombie", 30.0, 4.0, 0.25, true),
    BLOB("blob", "Slime Blob", 16.0, 2.0, 0.23, false),
    SENTINEL("sentinel", "Sentinel", 28.0, 5.0, 0.28, false),
    CLOWN("clown", "Clown", 28.0, 4.0, 0.23, true),
    GHAST("ghast", "Ghast", 24.0, 3.0, 0.10, true),
    CHAGLUGLU("chagluglu", "Chagluglu", 16.0, 2.0, 0.23, false),
    IRON_GOLEM("iron_golem", "Iron Golem", 100.0, 8.0, 0.25, false),
    GIANT("giant", "Giant", 150.0, 10.0, 0.26, false),
    GIANT_IRON("giant_iron", "Giant (Iron)", 180.0, 10.0, 0.26, false),
    GIANT_DIAMOND("giant_diamond", "Giant (Diamond)", 220.0, 12.0, 0.26, false),
    MAGMA_BLOB("magma_blob", "Magma Blob", 16.0, 3.0, 0.23, false),
    /**
     * Mega Blob (BOSS, R25/R56). Stage 1 of the user's 7-stage split chain
     * ({@code docs/AA_MegaBlob分裂7阶段.md}): NBT Size 23 / 12.24 blocks /
     * 900 HP. Splits 23→15→11→7→3→1→0 (see {@link CubeSplitRules}). Attack
     * damage 8.0 and speed 0.20 are [remake] placeholders carried over from the
     * old size-8 boss (no archived figure for the size-23 king).
     */
    MEGA_BLOB("mega_blob", "Mega Blob", 900.0, 8.0, 0.20, false),
    /**
     * The Old One ("o1", OLD_ONE spawn class, R40+). HP 250 is the archived
     * tofix3 figure ("Old One 250HP"); attack/speed are [remake] placeholders
     * (Fandom: "second most dangerous zombie with high speed, attack and
     * health", no exact numbers). Baby zombie + Plankton head + diamond sword.
     */
    THE_OLD_ONE("the_old_one", "The Old One", 250.0, 8.0, 0.32, false),
    /**
     * Mega Magma (BOSS of R35/R57, magma-cube king). Stage 1 of the archived
     * 7-stage split table ({@code docs/AA_MegaBlob分裂7阶段.md}): NBT Size 23 /
     * 900 HP / 90 armour. Splits 23→15→11→7→3→1→0 with the documented
     * {@code (Size+1)×3} armour on the smaller stages. Attack/speed [remake]
     * (same as Mega Blob).
     */
    MEGA_MAGMA("mega_magma", "Mega Magma", 900.0, 8.0, 0.20, false),
    /**
     * Mini Space Blaster (baby Space Blaster, WINDOW spawn class, R60+). HP
     * 250 is the archived Fandom figure ("in round 60 and after, baby variants
     * spawn with 250 HP and increased attack damage"); attack/speed [remake].
     */
    MINI_SPACE_BLASTER("mini_space_blaster", "Mini Space Blaster", 250.0, 6.0, 0.30, true),
    /**
     * Charged Creeper (WINDOW spawn class, R48). Vanilla creeper HP 20; no
     * melee attack (its explosion is not modelled yet, so 0.0 damage). Speed
     * [remake]. The charged/powered visual comes from the appearance entry.
     */
    CHARGED_CREEPER("charged_creeper", "Charged Creeper", 20.0, 0.0, 0.25, false),
    /**
     * Summoned small variant of Worm Zombie (not in the round tables): when a
     * {@link #WORM_ZOMBIE} dies it turns into this baby zombie with the
     * Sandworm head (appearance id "earthworm"). HP/attack/speed are M5
     * playable placeholders like the other new kinds.
     */
    EARTHWORM("earthworm", "Earthworm", 8.0, 2.0, 0.30, false);

    private final String id;
    private final String displayName;
    private final double maxHealth;
    private final double attackDamage;
    private final double movementSpeed;
    private final boolean ranged;

    ZombieKind(final String id, final String displayName, final double maxHealth,
               final double attackDamage, final double movementSpeed, final boolean ranged) {
        this.id = id;
        this.displayName = displayName;
        this.maxHealth = maxHealth;
        this.attackDamage = attackDamage;
        this.movementSpeed = movementSpeed;
        this.ranged = ranged;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public double maxHealth() {
        return maxHealth;
    }

    public double attackDamage() {
        return attackDamage;
    }

    public double movementSpeed() {
        return movementSpeed;
    }

    public boolean ranged() {
        return ranged;
    }

    /** Accepts {@code alien}, {@code eye_hunter}, {@code eye-hunter}, {@code Eye Hunter}, {@code giant-iron}. */
    public static ZombieKind byId(final String raw) {
        if (raw == null) {
            return null;
        }
        final String normalized = raw.trim().toLowerCase(Locale.ROOT)
                .replace(' ', '_').replace('-', '_');
        for (final ZombieKind kind : values()) {
            if (kind.id.equals(normalized)) {
                return kind;
            }
        }
        return null;
    }
}
